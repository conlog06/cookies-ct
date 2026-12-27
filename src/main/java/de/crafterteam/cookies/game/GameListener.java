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
        // Zahlentasten dürfen den Netherstern auch nicht verschieben
        if (e.getHotbarButton() >= 0 && "menu".equals(Items.id(p.getInventory().getItem(e.getHotbarButton())))) e.setCancelled(true);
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
        if (g == null) return;
        if (!running(g, p)) e.setCancelled(true);
        else g.pickedUp(p, e.getItem());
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
        if (!e.toWeatherState() || !e.getWorld().getName().startsWith(Game.WORLD_PREFIX)) return;
        Game g = game(e.getWorld());
        if (g == null || !g.features.thunder) e.setCancelled(true);   // nur das Gewitter-Event darf es regnen lassen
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
        // Keks-Kiste (Event)
        if (e.getAction() == Action.RIGHT_CLICK_BLOCK && e.getClickedBlock() != null && e.getClickedBlock().getType() == Material.CHEST && running(g, p))
            g.features.supplyOpened(p, e.getClickedBlock());
        // Spion-Fernrohr: Infos zu allen Teams
        if (item != null && item.getType() == Material.SPYGLASS && running(g, p)) {
            Long l0 = lastUse.get(p.getUniqueId());
            if (l0 == null || System.currentTimeMillis() - l0 > 1500) {
                lastUse.put(p.getUniqueId(), System.currentTimeMillis());
                Msg.send(p, "<info><bold>Spion-Bericht</bold>");
                for (TeamState t : g.teams.values())
                    p.sendMessage(Msg.mm("  " + t.color.colored() + " <txt>" + t.percent() + "% <dim>| <mut>Konto <ok>" + t.account
                            + " <dim>| <mut>Maschinen <txt>" + t.machines.size() + " <dim>| <mut>Fallen <txt>" + t.traps.size()
                            + (g.features.shielded(t) ? " <info>(Schild!)" : "")));
            }
            return;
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
            case "vote" -> {
                e.setCancelled(true);
                if (!debounce) Menus.vote(g, p);
            }
            case "cosmetics" -> {
                e.setCancelled(true);
                if (!debounce) Menus.cosmetics(plugin, p, Cosmetic.Category.KILL);
            }
            case "bridge_egg" -> {
                e.setCancelled(true);
                if (debounce || !running(g, p)) break;
                item.setAmount(item.getAmount() - 1);
                bridgeEgg(g, p);
            }
            case "rescue" -> {
                e.setCancelled(true);
                if (debounce || !running(g, p)) break;
                if (rescuePlatform(g, p)) item.setAmount(item.getAmount() - 1);
            }
            case "mystats" -> {
                e.setCancelled(true);
                if (!debounce) Menus.ranked(plugin, p);
            }
            case "hub" -> {
                e.setCancelled(true);
                if (!debounce) Menus.hub(g, p);
            }
            case "quests" -> {
                e.setCancelled(true);
                if (!debounce) Menus.quests(plugin, p);
            }
            case "tutorial" -> {
                e.setCancelled(true);
                if (!debounce) plugin.games().tutorial(p);
            }
            case "duel" -> {
                e.setCancelled(true);
                if (!debounce) plugin.games().duelQueue(p);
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
            case "class" -> {
                e.setCancelled(true);
                if (!debounce) Menus.classes(g, p);
            }
            case "guard_turm", "guard_golem" -> {
                e.setCancelled(true);
                if (debounce || !running(g, p)) break;
                if (e.getClickedBlock() == null || e.getAction() != Action.RIGHT_CLICK_BLOCK) {
                    Msg.send(p, "<mut>Rechtsklick auf den Boden in eurer Basis.");
                    break;
                }
                Location at = e.getClickedBlock().getRelative(e.getBlockFace()).getLocation().add(0.5, 0, 0.5);
                if (g.placeGuard(p, id.equals("guard_turm") ? Guard.Type.TURM : Guard.Type.GOLEM, at)) item.setAmount(item.getAmount() - 1);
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
        g.quest(p, de.crafterteam.cookies.stats.Quests.Type.MACHINE, 1);
        plugin.stats().add(p.getUniqueId(), p.getName(), "machines_built", 1);
        if (g.tutorial != null) g.tutorial.event(p, Tutorial.Step.MACHINE);
        g.teamMessage(t, "<acc>" + Msg.esc(p.getName()) + " <mut>stellt eine <txt>" + type.displayName() + " <mut>auf.");
        p.playSound(c, Sound.BLOCK_BEACON_ACTIVATE, 0.6f, 1.6f);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onEntityClick(PlayerInteractEntityEvent e) {
        Entity en = e.getRightClicked();
        Game g = game(en.getWorld());
        if (g == null) return;
        Role r = g.npcs.get(en.getUniqueId());
        if (en instanceof Villager || en instanceof org.bukkit.entity.Mannequin) e.setCancelled(true);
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
            Bot bot = g.bot(e.getEntity());
            if (bot != null) {
                botDamage(g, bot, e);
                return;
            }
            Guard gd = g.guard(e.getEntity());
            if (gd != null) {
                Player by = e instanceof EntityDamageByEntityEvent ee2 ? attacker(ee2.getDamager()) : null;
                if (g.state != Game.State.RUNNING || by == null || !running(g, by) || g.team(by) == gd.team) {
                    e.setCancelled(true);
                    return;
                }
                if (e.getFinalDamage() >= gd.body.getHealth()) {
                    e.setCancelled(true);
                    gd.died(by);
                }
                return;
            }
            if (plugin.pets().isPet(e.getEntity())) {
                e.setCancelled(true);
                return;
            }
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
                if (ee.getDamager() instanceof Player) plugin.reports().hit(by, p.getName(), p.getUniqueId(), reach(by, p));
            }
        }
        if (e.getFinalDamage() >= p.getHealth()) {
            e.setCancelled(true);
            g.kill(p, e.getCause() == EntityDamageEvent.DamageCause.VOID);
        }
    }

    /** Schaden an einem Bot: Teamschutz, Rückstoß, eigener Tod. */
    private void botDamage(Game g, Bot bot, EntityDamageEvent e) {
        if (g.state != Game.State.RUNNING) {
            e.setCancelled(true);
            return;
        }
        Player by = e instanceof EntityDamageByEntityEvent ee ? attacker(ee.getDamager()) : null;
        if (by != null && (!running(g, by) || g.team(by) == bot.team)) {
            e.setCancelled(true);
            return;
        }
        if (by != null && e instanceof EntityDamageByEntityEvent ee && ee.getDamager() instanceof Player)
            plugin.reports().hit(by, "[Bot] " + bot.name, null, reach(by, bot.body));
        bot.knocked();
        if (e.getFinalDamage() >= bot.body.getHealth()) {
            e.setCancelled(true);
            bot.die(by);
        }
    }

    private static double reach(Player from, org.bukkit.entity.LivingEntity to) {
        return from.getEyeLocation().toVector().distance(to.getBoundingBox().getCenter().setY(
                Math.max(to.getBoundingBox().getMinY(), Math.min(to.getBoundingBox().getMaxY(), from.getEyeLocation().getY()))));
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
        } else if (g.state != Game.State.ENDING && y < g.lobbyLocation().getY() - 6 && p.getGameMode() != GameMode.SPECTATOR) {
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
        // Golderz in den Hügeln (wächst nicht nach)
        if (b.getType() == Material.GOLD_ORE && !g.placed.contains(k)) {
            e.setDropItems(false);
            e.setExpToDrop(0);
            int amount = g.features.goldRush ? 2 : 1;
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
            int cellIndex = -1;
            for (int i = 0; i < cubeOwner.base.cubeCells.size(); i++) {
                int[] c = cubeOwner.base.cubeCells.get(i);
                if (c[0] == b.getX() && c[1] == b.getY() && c[2] == b.getZ()) cellIndex = i;
            }
            if (cellIndex >= 0) cubeOwner.history.add(new int[]{g.secondsPlayed(), cellIndex, -1});
            g.cubeChanged(cubeOwner);
            g.achieve(p, Achievement.SABOTEUR, 1);
            g.quest(p, de.crafterteam.cookies.stats.Quests.Type.SABOTAGE, 1);
            plugin.stats().add(p.getUniqueId(), p.getName(), "sabotaged", 1);
            plugin.reports().broke(p);
            if (g.tutorial != null) g.tutorial.event(p, Tutorial.Step.RAID);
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
        if (g != null && !(e.getEntity() instanceof Player)) {
            Guard gd = g.guard(e.getEntity());
            if (gd != null) {
                e.getDrops().clear();
                e.setDroppedExp(0);
                gd.died(null);
                return;
            }
            Bot bot = g.bot(e.getEntity());
            if (bot != null) {
                e.getDrops().clear();
                e.setDroppedExp(0);
                bot.die(null);
                return;
            }
        }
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
        String level = plugin.levels().chatPrefix(p);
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

    // ── Spezial-Items ────────────────────────────────────────────────

    /** Brücken-Ei: legt hinter dem fliegenden Ei eine Brücke aus Teamwolle (max. 32 Blöcke). */
    private void bridgeEgg(Game g, Player p) {
        TeamState t = g.team(p);
        org.bukkit.entity.Egg egg = p.launchProjectile(org.bukkit.entity.Egg.class, p.getLocation().getDirection().multiply(1.3));
        p.playSound(p.getLocation(), Sound.ENTITY_EGG_THROW, 1f, 1f);
        int[] placedCount = {0};
        org.bukkit.Bukkit.getScheduler().runTaskTimer(plugin, task -> {
            if (!egg.isValid() || placedCount[0] >= 32 || g.state != Game.State.RUNNING || !p.isOnline() || !p.getWorld().equals(egg.getWorld())) {
                egg.remove();
                task.cancel();
                return;
            }
            Location l = egg.getLocation().subtract(0, 2, 0);
            if (l.distanceSquared(p.getLocation()) < 4) return;   // nicht direkt unter dem Werfer
            for (int dx = -1; dx <= 1; dx++) {
                Block b = l.getBlock().getRelative(dx, 0, 0);
                if (Math.abs(egg.getVelocity().getX()) > Math.abs(egg.getVelocity().getZ())) b = l.getBlock().getRelative(0, 0, dx);
                if (!b.getType().isAir() || g.isCube(b) || g.nearProtected(b.getLocation().add(0.5, 0, 0.5), 1.8)) continue;
                if (b.getY() > de.crafterteam.cookies.map.MapGenerator.Y + 35) continue;
                b.setType(t.color.wool(), false);
                g.placed.add(Game.key(b));
                placedCount[0]++;
            }
            b0Sound(l);
        }, 2L, 1L);
    }

    private static void b0Sound(Location l) {
        l.getWorld().playSound(l, Sound.BLOCK_WOOL_PLACE, 0.4f, 1.2f);
    }

    /** Rettungsplattform: 3×3 Schleim unter dem Spieler, verschwindet nach 10 s. */
    private boolean rescuePlatform(Game g, Player p) {
        Block center = p.getLocation().getBlock().getRelative(BlockFace.DOWN);
        java.util.List<Block> placed = new java.util.ArrayList<>();
        for (int dx = -1; dx <= 1; dx++)
            for (int dz = -1; dz <= 1; dz++) {
                Block b = center.getRelative(dx, 0, dz);
                if (b.getType().isAir() && !g.isCube(b)) {
                    b.setType(Material.SLIME_BLOCK, false);
                    placed.add(b);
                }
            }
        if (placed.isEmpty()) {
            Msg.send(p, "<mut>Unter dir ist schon Boden.");
            return false;
        }
        p.setFallDistance(0f);
        p.playSound(p.getLocation(), Sound.BLOCK_SLIME_BLOCK_PLACE, 1f, 1f);
        org.bukkit.Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (g.destroyed) return;   // Welt ist schon weg
            for (Block b : placed) if (b.getType() == Material.SLIME_BLOCK) b.setType(Material.AIR, false);
        }, 200L);
        return true;
    }

    @EventHandler
    public void onCreatureSpawn(org.bukkit.event.entity.CreatureSpawnEvent e) {
        if (game(e.getLocation().getWorld()) == null) return;
        var r = e.getSpawnReason();
        if (r == org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason.EGG || r == org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason.NATURAL)
            e.setCancelled(true);
    }

    // ── Ping-Rad (Taste F) & Turm-Schneebälle ────────────────────────

    @EventHandler
    public void onSwap(org.bukkit.event.player.PlayerSwapHandItemsEvent e) {
        Player p = e.getPlayer();
        Game g = game(p);
        if (g == null || !plugin.getConfig().getBoolean("ping-wheel.enabled", true)) return;
        e.setCancelled(true);
        if (running(g, p)) Menus.pingWheel(g, p);
    }

    @EventHandler
    public void onSnowball(org.bukkit.event.entity.ProjectileHitEvent e) {
        if (!(e.getEntity() instanceof org.bukkit.entity.Snowball sb) || Guard.KEY == null) return;
        String team = sb.getPersistentDataContainer().get(Guard.KEY, org.bukkit.persistence.PersistentDataType.STRING);
        if (team == null || !(e.getHitEntity() instanceof Player p)) return;
        Game g = game(p);
        if (g == null || !running(g, p)) return;
        TeamState t = g.team(p);
        if (t == null || t.color.name().equals(team)) return;
        p.damage(plugin.getConfig().getDouble("guards.turret-damage", 1.5));
        p.addPotionEffect(new org.bukkit.potion.PotionEffect(org.bukkit.potion.PotionEffectType.SLOWNESS, 40, 0, false, true, true));
        p.setVelocity(p.getVelocity().add(sb.getVelocity().normalize().multiply(0.25).setY(0.15)));
    }
}
