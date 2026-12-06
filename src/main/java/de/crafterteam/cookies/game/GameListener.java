package de.crafterteam.cookies.game;

import de.crafterteam.cookies.CookiesPlugin;
import de.crafterteam.cookies.gui.Gui;
import de.crafterteam.cookies.map.MapGenerator;
import de.crafterteam.cookies.util.Msg;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Fireball;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.weather.WeatherChangeEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class GameListener implements Listener {

    private final CookiesPlugin plugin;
    private final Map<UUID, Long> lastUse = new HashMap<>();

    public GameListener(CookiesPlugin plugin) {
        this.plugin = plugin;
    }

    private Game game(Player p) {
        return plugin.games().get(p);
    }

    private Game game(org.bukkit.World w) {
        return plugin.games().get(w);
    }

    private static boolean running(Game g, Player p) {
        return g != null && g.state == Game.State.RUNNING && g.team(p) != null && !g.respawning.contains(p.getUniqueId())
                && p.getGameMode() == GameMode.SURVIVAL;
    }

    // ── GUIs & Inventar ──────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(InventoryClickEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Gui gui) {
            gui.handle(e);
            return;
        }
        if (!(e.getWhoClicked() instanceof Player p)) return;
        Game g = game(p);
        if (g == null) return;
        if (g.state != Game.State.RUNNING || g.team(p) == null) {
            e.setCancelled(true);
            return;
        }
        // Rüstung bleibt fest, Netherstern bleibt in Slot 9
        if (e.getSlotType() == InventoryType.SlotType.ARMOR || "menu".equals(Items.id(e.getCurrentItem())) || "menu".equals(Items.id(e.getCursor()))) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Gui) e.setCancelled(true);
        else if (e.getWhoClicked() instanceof Player p) {
            Game g = game(p);
            if (g != null && g.state != Game.State.RUNNING) e.setCancelled(true);
        }
    }

    @EventHandler
    public void onDrop(PlayerDropItemEvent e) {
        Game g = game(e.getPlayer());
        if (g == null) return;
        String id = Items.id(e.getItemDrop().getItemStack());
        if (!running(g, e.getPlayer()) || "kit".equals(id) || "menu".equals(id) || "tracker".equals(id)) e.setCancelled(true);
    }

    @EventHandler
    public void onPickup(EntityPickupItemEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        Game g = game(p);
        if (g != null && !running(g, p)) e.setCancelled(true);
    }

    @EventHandler
    public void onCraft(CraftItemEvent e) {
        if (e.getWhoClicked() instanceof Player p && game(p) != null) e.setCancelled(true);
    }

    @EventHandler
    public void onFood(FoodLevelChangeEvent e) {
        if (e.getEntity() instanceof Player p && game(p) != null) e.setCancelled(true);
    }

    @EventHandler
    public void onWeather(WeatherChangeEvent e) {
        if (e.toWeatherState() && e.getWorld().getName().startsWith(Game.WORLD_PREFIX)) e.setCancelled(true);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Game g = game(e.getPlayer());
        if (g != null) g.disconnect(e.getPlayer());   // laufende Runde: Platz für Rejoin freihalten
        lastUse.remove(e.getPlayer().getUniqueId());
    }

    // ── Rechtsklicks ─────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        Player p = e.getPlayer();
        Game g = game(p);
        if (g == null) return;
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        ItemStack item = e.getItem();
        String id = Items.id(item);
        // Rechtsklick auf eigene Maschine → Ausbau
        if (e.getAction() == Action.RIGHT_CLICK_BLOCK && e.getClickedBlock() != null && running(g, p)
                && (id == null || !id.startsWith("machine:"))) {
            Machine m = g.machineAt(e.getClickedBlock());
            if (m != null) {
                e.setCancelled(true);
                if (m.owner == g.team(p)) Menus.machine(g, p, m);
                else Msg.send(p, "<mut>Das ist eine Maschine von " + m.owner.color.colored() + "<mut>. Hinlaufen = Kekse klauen!");
                return;
            }
        }
        if (id == null) return;
        long now = System.currentTimeMillis();
        Long last = lastUse.get(p.getUniqueId());
        boolean debounce = last != null && now - last < 250;
        switch (id) {
            case "team" -> {
                e.setCancelled(true);
                if (!debounce) Menus.teams(g, p);
            }
            case "howto" -> {
                e.setCancelled(true);
                if (!debounce) Menus.howTo(p);
            }
            case "leave" -> {
                e.setCancelled(true);
                if (!debounce) plugin.games().leave(p);
            }
            case "menu" -> {
                e.setCancelled(true);
                if (!debounce) Menus.info(g, p);
            }
            case "kit" -> {
                e.setCancelled(true);
                if (!debounce) Menus.kits(g, p);
            }
            case "mystats" -> {
                e.setCancelled(true);
                if (!debounce) Menus.stats(plugin, p, p);
            }
            case "tracker" -> {
                e.setCancelled(true);
                if (!debounce && running(g, p)) g.features.ping(p);
            }
            case "spec_tp" -> {
                e.setCancelled(true);
                if (!debounce) Menus.spectatorTeleporter(g, p);
            }
            case "spec_teams" -> {
                e.setCancelled(true);
                if (!debounce) Menus.spectatorTeams(g, p);
            }
            case "spec_speed" -> {
                e.setCancelled(true);
                if (debounce) break;
                float sp = p.getFlySpeed() < 0.15f ? 0.2f : p.getFlySpeed() < 0.25f ? 0.3f : 0.1f;
                p.setFlySpeed(sp);
                Msg.send(p, "<mut>Flug-Tempo: <txt>" + Math.round(sp * 10) + "×");
            }
            case "spec_next" -> {
                e.setCancelled(true);
                if (!debounce) plugin.games().joinNext(p);
            }
            case "fireball" -> {
                e.setCancelled(true);
                if (debounce || !running(g, p)) break;
                Fireball fb = p.launchProjectile(Fireball.class, p.getLocation().getDirection().multiply(1.4));
                fb.setYield(plugin.getConfig().getInt("fireball.power", 2));
                fb.setIsIncendiary(false);
                item.setAmount(item.getAmount() - 1);
                p.playSound(p.getLocation(), Sound.ENTITY_GHAST_SHOOT, 0.7f, 1.2f);
            }
            default -> {
                if (id.startsWith("machine:")) {
                    e.setCancelled(true);
                    if (!debounce && running(g, p)) placeMachine(g, p, item, id.substring(8), e.getClickedBlock(), e.getBlockFace());
                }
            }
        }
        lastUse.put(p.getUniqueId(), now);
    }

    private void placeMachine(Game g, Player p, ItemStack item, String typeName, Block clicked, BlockFace face) {
        MachineType type;
        try {
            type = MachineType.valueOf(typeName);
        } catch (IllegalArgumentException ex) {
            return;
        }
        TeamState t = g.team(p);
        if (clicked == null || face != BlockFace.UP) {
            Msg.send(p, "<bad>Klick oben auf den Boden, wo die Maschine stehen soll.");
            return;
        }
        if (t.machines.size() >= plugin.getConfig().getInt("machines.max-per-team", 10)) {
            Msg.send(p, "<bad>Euer Team hat schon die maximale Zahl an Maschinen.");
            return;
        }
        Block origin = clicked.getRelative(BlockFace.UP);
        int radius = plugin.getConfig().getInt("machines.radius", 24);
        double dx = origin.getX() - t.base.cx, dz = origin.getZ() - t.base.cz;
        if (dx * dx + dz * dz > radius * radius) {
            Msg.send(p, "<bad>Maschinen nur nahe eurer Basis aufstellen (" + radius + " Blöcke).");
            return;
        }
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                Block ground = origin.getRelative(x, -1, z);
                if (ground.getType().isAir() || g.isCube(ground)) {
                    Msg.send(p, "<bad>Die Maschine braucht 3×3 festen Boden.");
                    return;
                }
                for (int y = 0; y < type.height(); y++) {
                    Block b = origin.getRelative(x, y, z);
                    if (!b.getType().isAir() || g.isCube(b) || g.machineAt(b) != null) {
                        Msg.send(p, "<bad>Nicht genug Platz (3×3×" + type.height() + ").");
                        return;
                    }
                }
            }
        }
        Location c = origin.getLocation().add(0.5, 0, 0.5);
        if (g.nearProtected(c, 2.6)) {
            Msg.send(p, "<bad>Zu nah an Spawn, NPCs oder Cube.");
            return;
        }
        Machine m = new Machine(type, t, origin);
        t.machines.add(m);
        item.setAmount(item.getAmount() - 1);
        g.achieve(p, Achievement.FIRST_MACHINE, 1);
        g.achieve(p, Achievement.TYCOON, 1);
        g.teamMessage(t, "<acc>" + Msg.esc(p.getName()) + " <mut>stellt eine <txt>" + type.displayName() + " <mut>auf.");
        p.playSound(c, Sound.BLOCK_BEACON_ACTIVATE, 0.6f, 1.6f);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onEntityClick(PlayerInteractEntityEvent e) {
        Entity en = e.getRightClicked();
        Game g = game(en.getWorld());
        if (g == null) return;
        Role r = g.npcs.get(en.getUniqueId());
        if (en instanceof Villager) e.setCancelled(true);
        if (r == null || e.getHand() != EquipmentSlot.HAND) return;
        Player p = e.getPlayer();
        TeamState t = g.team(p);
        if (!running(g, p)) return;
        if (t.color != g.npcTeam.get(en.getUniqueId())) {
            Msg.send(p, "<bad>Das ist nicht euer " + r.displayName() + ".");
            return;
        }
        Menus.open(g, p, r);
    }

    // ── Schaden & Tod ────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        Game g = game(e.getEntity().getWorld());
        if (g == null) return;
        if (!(e.getEntity() instanceof Player p)) {
            if (g.npcs.containsKey(e.getEntity().getUniqueId()) || e.getEntity() instanceof Villager) e.setCancelled(true);
            if (g.features.isBoss(e.getEntity()) && e instanceof EntityDamageByEntityEvent ee) {
                Player by = attacker(ee.getDamager());
                if (by == null || !running(g, by)) e.setCancelled(true);
                else g.features.bossDamaged(by, e.getFinalDamage());
            }
            return;
        }
        if (!running(g, p)) {
            e.setCancelled(true);
            if (e.getCause() == EntityDamageEvent.DamageCause.VOID && g.state != Game.State.RUNNING) p.teleport(g.lobbyLocation());
            return;
        }
        if (e instanceof EntityDamageByEntityEvent ee) {
            Player by = attacker(ee.getDamager());
            if (by != null && !by.equals(p) && !running(g, by)) {   // Zuschauer/Tote können nicht schlagen
                e.setCancelled(true);
                return;
            }
            if (by != null) {
                TeamState bt = g.team(by);
                if (bt == g.team(p) && !by.equals(p)) {
                    e.setCancelled(true);
                    return;
                }
                g.damaged(p, by);
            }
        }
        if (e.getFinalDamage() >= p.getHealth()) {
            e.setCancelled(true);
            g.kill(p, e.getCause() == EntityDamageEvent.DamageCause.VOID);
        }
    }

    private static Player attacker(Entity damager) {
        if (damager instanceof Player p) return p;
        if (damager instanceof Projectile pr && pr.getShooter() instanceof Player p) return p;
        if (damager instanceof TNTPrimed tnt && tnt.getSource() instanceof Player p) return p;
        return null;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDeath(PlayerDeathEvent e) {
        Player p = e.getPlayer();
        Game g = game(p);
        if (g == null) return;
        e.setCancelled(true);   // eigener Tod (Kekse fallen, 5 s Respawn)
        if (running(g, p)) g.kill(p, false);
    }

    @EventHandler
    public void onMove(PlayerMoveEvent e) {
        if (e.getTo().getBlockY() == e.getFrom().getBlockY()) return;
        Player p = e.getPlayer();
        Game g = game(p);
        if (g == null) return;
        double y = e.getTo().getY();
        if (g.state == Game.State.RUNNING) {
            if (y < MapGenerator.Y - 25 && running(g, p)) g.kill(p, true);
        } else if (g.state != Game.State.ENDING && y < MapGenerator.LOBBY_Y - 6 && p.getGameMode() != GameMode.SPECTATOR) {
            p.teleport(g.lobbyLocation());
        }
    }

    // ── Blöcke ───────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlace(BlockPlaceEvent e) {
        Player p = e.getPlayer();
        Game g = game(p);
        if (g == null) return;
        Block b = e.getBlock();
        if (!running(g, p)) {
            e.setCancelled(true);
            return;
        }
        int y = b.getY();
        if (y > MapGenerator.Y + 35 || y < MapGenerator.Y - 15 || g.isCube(b) || g.nearProtected(b.getLocation().add(0.5, 0, 0.5), 1.8)
                || g.machineAt(b) != null) {
            e.setCancelled(true);
            Msg.send(p, "<bad>Hier kannst du nichts bauen.");
            return;
        }
        if (b.getType() == Material.TNT) {
            // TNT zündet sofort
            b.setType(Material.AIR, false);
            b.getWorld().spawn(b.getLocation().add(0.5, 0, 0.5), TNTPrimed.class, tnt -> {
                tnt.setSource(p);
                tnt.setFuseTicks(50);
            });
            return;
        }
        g.placed.add(Game.key(b));
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onBreak(BlockBreakEvent e) {
        Player p = e.getPlayer();
        Game g = game(p);
        if (g == null) return;
        Block b = e.getBlock();
        if (!running(g, p)) {
            e.setCancelled(true);
            return;
        }
        long k = Game.key(b);
        // Goldblöcke in der Mitte → Kekse
        if (b.getType() == Material.GOLD_BLOCK && g.isGold(b)) {
            e.setDropItems(false);
            e.setExpToDrop(0);
            TeamState t = g.team(p);
            int amount = (plugin.getConfig().getInt("gold.cookies", 2) + t.level(Upgrade.GOLD_BONUS)) * (g.features.goldRush ? 2 : 1);
            b.getWorld().dropItemNaturally(b.getLocation().add(0.5, 0.5, 0.5), new ItemStack(Items.COOKIE, amount));
            g.goldRespawn.put(k, plugin.getConfig().getInt("gold.respawn-seconds", 20));
            g.earned(p, amount);
            g.achieve(p, Achievement.FIRST_GOLD, 1);
            g.achieve(p, Achievement.GOLD_DIGGER, 1);
            plugin.stats().add(p.getUniqueId(), p.getName(), "gold", 1);
            p.playSound(b.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_BREAK, 0.8f, 1.6f);
            return;
        }
        // Golderz in den Hügeln (wächst nicht nach)
        if (b.getType() == Material.GOLD_ORE && !g.placed.contains(k)) {
            e.setDropItems(false);
            e.setExpToDrop(0);
            int amount = (1 + g.team(p).level(Upgrade.GOLD_BONUS)) * (g.features.goldRush ? 2 : 1);
            b.getWorld().dropItemNaturally(b.getLocation().add(0.5, 0.5, 0.5), new ItemStack(Items.COOKIE, amount));
            g.earned(p, amount);
            g.achieve(p, Achievement.FIRST_GOLD, 1);
            return;
        }
        // Cube-Blöcke: eigene geschützt, fremde abbaubar
        TeamState cubeOwner = g.cubeOwner(b);
        if (cubeOwner != null) {
            if (b.getType() != Items.COOKIE_BLOCK || cubeOwner == g.team(p)) {
                e.setCancelled(true);
                if (cubeOwner == g.team(p)) Msg.send(p, "<bad>Das ist euer eigener Cube!");
                return;
            }
            if (g.features.shielded(cubeOwner)) {
                e.setCancelled(true);
                Msg.send(p, "<info>Dieser Cube ist durch Zuckerguss geschützt!");
                return;
            }
            e.setDropItems(false);
            b.getWorld().dropItemNaturally(b.getLocation().add(0.5, 0.5, 0.5), new ItemStack(Items.COOKIE, 1));
            cubeOwner.filled = Math.max(0, cubeOwner.filled - 1);
            g.cubeChanged(cubeOwner);
            g.achieve(p, Achievement.SABOTEUR, 1);
            long now = System.currentTimeMillis();
            if (now - cubeOwner.lastAttackWarn > 5000) {
                cubeOwner.lastAttackWarn = now;
                g.teamMessage(cubeOwner, "<bad><bold>⚠ Euer Cube wird abgebaut!</bold> <mut>(" + g.team(p).color.colored() + "<mut>)");
                for (Player o : g.members(cubeOwner)) o.playSound(o.getLocation(), Sound.BLOCK_BELL_USE, 1f, 0.7f);
            }
            return;
        }
        if (!g.placed.remove(k)) {
            e.setCancelled(true);
            return;
        }
        if (b.getType() == Items.COOKIE_BLOCK) {
            e.setDropItems(false);
            b.getWorld().dropItemNaturally(b.getLocation().add(0.5, 0.5, 0.5), new ItemStack(Items.COOKIE, 1));
        }
    }

    @EventHandler
    public void onEntityExplode(EntityExplodeEvent e) {
        Game g = game(e.getEntity().getWorld());
        if (g != null) filter(g, e.blockList());
    }

    @EventHandler
    public void onBlockExplode(BlockExplodeEvent e) {
        Game g = game(e.getBlock().getWorld());
        if (g != null) filter(g, e.blockList());
    }

    /** Explosionen zerstören nur von Spielern gesetzte Blöcke (kein Glas, keine Map, kein Cube). */
    private static void filter(Game g, List<Block> blocks) {
        blocks.removeIf(b -> {
            long k = Game.key(b);
            if (!g.placed.contains(k) || b.getType().name().contains("GLASS") || b.getType() == Material.OBSIDIAN) return true;
            g.placed.remove(k);
            return false;
        });
    }

    // ── Boss, Zuschauer, Chat ────────────────────────────────────────

    @EventHandler
    public void onEntityDeath(org.bukkit.event.entity.EntityDeathEvent e) {
        Game g = game(e.getEntity().getWorld());
        if (g == null || e.getEntity() instanceof Player || !g.features.isBoss(e.getEntity())) return;
        e.getDrops().clear();
        e.setDroppedExp(0);
        g.features.bossKilled(e.getEntity().getKiller());
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onProjectileHit(org.bukkit.event.entity.ProjectileHitEvent e) {
        if (!(e.getHitEntity() instanceof Player p)) return;
        Game g = game(p);
        if (g != null && (g.isSpectator(p) || g.respawning.contains(p.getUniqueId()))) e.setCancelled(true);
    }

    @EventHandler
    public void onTarget(org.bukkit.event.entity.EntityTargetLivingEntityEvent e) {
        if (!(e.getTarget() instanceof Player p)) return;
        Game g = game(p);
        if (g != null && !running(g, p)) e.setCancelled(true);   // Boss greift keine Zuschauer an
    }

    /** Chat: im Spiel nur fürs Team ("@" oder "!" vorne = an alle), Zuschauer unter sich. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onChat(io.papermc.paper.event.player.AsyncChatEvent e) {
        Player p = e.getPlayer();
        Game g = game(p);
        if (g == null) return;
        String plain = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(e.message());
        TeamState t = g.team(p);
        boolean spectator = g.isSpectator(p) || (g.state == Game.State.RUNNING && t == null);
        boolean global = plain.startsWith("@") || plain.startsWith("!");
        String text = global ? plain.substring(1).trim() : plain;
        if (text.isEmpty()) {
            e.setCancelled(true);
            return;
        }
        String level = plugin.levels().chatTag(p);
        String prefix;
        java.util.Set<UUID> audience = new java.util.HashSet<>();
        if (g.state == Game.State.RUNNING && spectator) {
            prefix = "<dim>[Zuschauer] ";
            for (Player o : g.players()) if (g.isSpectator(o) || g.team(o) == null) audience.add(o.getUniqueId());
        } else if (g.state == Game.State.RUNNING && t != null && !global) {
            prefix = t.color.tag() + "[Team] ";
            for (Player o : g.members(t)) audience.add(o.getUniqueId());
        } else {
            prefix = t != null ? t.color.tag() + "[" + t.color.displayName() + "] " : "";
            for (Player o : g.players()) audience.add(o.getUniqueId());
        }
        net.kyori.adventure.text.Component line = Msg.mm(level + " " + prefix + (t != null ? t.color.tag() : "<txt>")
                + Msg.esc(p.getName()) + "<dim>: <txt>" + Msg.esc(text));
        e.viewers().removeIf(v -> v instanceof Player vp && !audience.contains(vp.getUniqueId()));
        e.renderer((source, displayName, message, viewer) -> line);
    }
}
