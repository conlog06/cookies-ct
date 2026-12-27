package de.crafterteam.cookies.game;

import de.crafterteam.cookies.map.MapGenerator;
import de.crafterteam.cookies.util.Msg;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.entity.Ravager;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Extras einer Runde: Zufalls-Events, Krümelmonster-Boss, Basis-Fallen, Zuckerguss-Schild,
 * Kopfgeld aufs führende Team, Comeback-Hilfe und Pings.
 */
final class RoundFeatures {

    enum Event {
        GOLDRAUSCH("Keksregen", "<acc>Die Keks-Quellen in der Mitte sprudeln 60 s doppelt so schnell!"),
        METEOR("Keks-Meteor", "<pri>Ein Keks-Meteor schlägt gleich ein – wer ist zuerst da?"),
        ZUCKERRAUSCH("Zuckerrausch", "<info>Alle bekommen 60 s Schnelligkeit II & Eile!"),
        DOPPELSCHICHT("Doppelschicht", "<ok>Alle Maschinen produzieren 60 s doppelt so schnell!"),
        BACKSTUBE("Offene Backstube", "<pri>Cube-Blöcke kosten 60 s lang 1 Keks weniger!"),
        KEKSKISTE("Keks-Kiste", "<acc>Eine Keks-Kiste schwebt am Fallschirm herab – wer sie zuerst öffnet, räumt ab!"),
        GEWITTER("Gewitter", "<info>Blitze legen 60 s lang zufällige Maschinen lahm!");

        final String name, desc;

        Event(String name, String desc) {
            this.name = name;
            this.desc = desc;
        }
    }

    private final Game g;
    double machineBoost = 1;
    int cubeDiscount;
    boolean goldRush;
    int spawnerBoost = 1;   // Keks-Quellen schneller (Event Goldrausch)
    private Event active;
    boolean thunder;
    // Keks-Kiste
    private org.bukkit.block.Block supply;
    private int supplyLeft;
    private boolean supplyOpened;
    private int eventLeft;
    private int nextEvent;
    // Boss
    private Ravager boss;
    private BossBar bossBar;
    private boolean bossSpawned;
    private final Map<UUID, Double> bossDamage = new HashMap<>();
    private int tick;

    RoundFeatures(Game g) {
        this.g = g;
    }

    private org.bukkit.configuration.file.FileConfiguration cfg() {
        return g.plugin.getConfig();
    }

    void start() {
        nextEvent = cfg().getInt("events.first-seconds", 180) / (g.rush() ? 2 : 1);
    }

    void stop() {
        if (boss != null && !boss.isDead()) boss.remove();
        if (bossBar != null) for (Player p : g.players()) p.hideBossBar(bossBar);
        boss = null;
        endEvent();
    }

    void showBossBar(Player p) {
        if (bossBar != null && boss != null && !boss.isDead()) p.showBossBar(bossBar);
    }

    void hideBossBar(Player p) {
        if (bossBar != null) p.hideBossBar(bossBar);
    }

    /** Jede Sekunde in der laufenden Runde. */
    void second() {
        tick++;
        tickEvents();
        if (thunder && tick % 8 == 0) lightning();
        tickSupply();
        tickBoss();
        tickTraps();
        tickShields();
        if (tick % 10 == 0) tickBounty();
    }

    // ── Zufalls-Events ───────────────────────────────────────────────

    private void tickEvents() {
        if (!cfg().getBoolean("events.enabled", true)) return;
        if (active != null) {
            if (--eventLeft <= 0) {
                g.broadcast("<mut>Event <txt>" + active.name + " <mut>ist vorbei.");
                endEvent();
            }
            return;
        }
        if (g.secondsPlayed() < nextEvent) return;
        nextEvent = g.secondsPlayed() + cfg().getInt("events.interval-seconds", 240) / (g.rush() ? 2 : 1);
        Event[] all = Event.values();
        startEvent(all[ThreadLocalRandom.current().nextInt(all.length)]);
    }

    private void startEvent(Event e) {
        active = e;
        eventLeft = 60;
        for (Player p : g.players()) {
            p.showTitle(Title.title(Msg.mm("<acc><bold>" + e.name), Msg.mm(e.desc),
                    Title.Times.times(Duration.ofMillis(250), Duration.ofSeconds(3), Duration.ofMillis(500))));
            p.playSound(p.getLocation(), Sound.EVENT_RAID_HORN, 0.6f, 1.3f);
        }
        g.broadcast("<acc><bold>Event: " + e.name + "</bold> " + e.desc);
        switch (e) {
            case GOLDRAUSCH -> {
                goldRush = true;
                spawnerBoost = 2;
            }
            case METEOR -> meteor();
            case ZUCKERRAUSCH -> {
                for (Player p : g.players()) {
                    if (g.team(p) == null) continue;
                    p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 20 * 60, 1, false, false, true));
                    p.addPotionEffect(new PotionEffect(PotionEffectType.HASTE, 20 * 60, 0, false, false, true));
                }
            }
            case DOPPELSCHICHT -> machineBoost = 2;
            case BACKSTUBE -> cubeDiscount = 1;
            case KEKSKISTE -> supplyDrop();
            case GEWITTER -> {
                thunder = true;
                g.world.setStorm(true);
                g.world.setThundering(true);
            }
        }
    }

    private void endEvent() {
        if (thunder) {
            g.world.setStorm(false);
            g.world.setThundering(false);
        }
        thunder = false;
        active = null;
        machineBoost = 1;
        cubeDiscount = 0;
        goldRush = false;
        spawnerBoost = 1;
    }

    /** Meteor: zeigt 10 s vorher die Einschlagstelle, dann regnet es Kekse & Keksblöcke. */
    private void meteor() {
        Location target = randomSpot().add(0.5, 0, 0.5);   // passt auch auf eigenen Maps
        int x = target.getBlockX(), z = target.getBlockZ();
        g.broadcast("<pri>☄ Einschlag in 10 s bei <txt>X " + x + " Z " + z + " <mut>(roter Lichtstrahl)");
        for (int i = 0; i < 10; i++) {
            int step = i;
            Bukkit.getScheduler().runTaskLater(g.plugin, () -> {
                if (g.state != Game.State.RUNNING) return;
                for (int y = 0; y < 40; y += 2)
                    g.world.spawnParticle(Particle.DUST, target.clone().add(0, y, 0), 2, 0.1, 0.1, 0.1, 0,
                            new Particle.DustOptions(Color.fromRGB(0xE0A458), 2f));
                Location fall = target.clone().add(0, 40 - step * 4, 0);
                g.world.spawnParticle(Particle.FLAME, fall, 30, 0.6, 0.6, 0.6, 0.05);
                g.world.playSound(target, Sound.ENTITY_BLAZE_SHOOT, 0.6f, 0.5f);
            }, i * 20L);
        }
        Bukkit.getScheduler().runTaskLater(g.plugin, () -> {
            if (g.state != Game.State.RUNNING) return;
            g.world.spawnParticle(Particle.EXPLOSION_EMITTER, target, 2);
            g.world.playSound(target, Sound.ENTITY_GENERIC_EXPLODE, 1.5f, 0.8f);
            int cookies = cfg().getInt("events.meteor-cookies", 40);
            for (int left = cookies; left > 0; left -= 8) {
                Vector v = new Vector(ThreadLocalRandom.current().nextDouble() - 0.5, 0.6, ThreadLocalRandom.current().nextDouble() - 0.5).multiply(0.6);
                g.world.dropItem(target, new ItemStack(Items.COOKIE, Math.min(8, left))).setVelocity(v);
            }
            g.world.dropItem(target, Items.cookieBlock(4)).setVelocity(new Vector(0, 0.5, 0));
        }, 200L);
    }

    /** Zufällige Stelle auf dem Spielfeld (zwischen Mitte und Basen). */
    private Location randomSpot() {
        double dist = g.layout != null && g.layout.custom ? g.layout.radius * 0.6 : MapGenerator.dist(g.variant.teams());
        double a = ThreadLocalRandom.current().nextDouble() * Math.PI * 2;
        double rad = dist * (0.3 + ThreadLocalRandom.current().nextDouble() * 0.4);
        Location c = g.centerSource();
        int x = (int) Math.round(c.getX() + Math.cos(a) * rad), z = (int) Math.round(c.getZ() + Math.sin(a) * rad);
        Block top = g.world.getHighestBlockAt(x, z, org.bukkit.HeightMap.MOTION_BLOCKING_NO_LEAVES);
        return top.getLocation().add(0, 1, 0);
    }

    /** Keks-Kiste: 8 s Fallschirm (Partikel), dann steht eine Truhe voller Beute da. */
    private void supplyDrop() {
        Location at = randomSpot();
        g.broadcast("<acc>📦 Die Keks-Kiste landet bei <txt>X " + at.getBlockX() + " Z " + at.getBlockZ() + " <mut>(goldener Lichtstrahl)");
        for (int i = 0; i < 8; i++) {
            int step = i;
            Bukkit.getScheduler().runTaskLater(g.plugin, () -> {
                if (g.state != Game.State.RUNNING) return;
                for (int y = 0; y < 40; y += 2)
                    g.world.spawnParticle(Particle.DUST, at.clone().add(0.5, y, 0.5), 2, 0.1, 0.1, 0.1, 0, new Particle.DustOptions(Color.fromRGB(0xFFD166), 2f));
                Location fall = at.clone().add(0.5, 32 - step * 4, 0.5);
                g.world.spawnParticle(Particle.CLOUD, fall.clone().add(0, 1.5, 0), 20, 1, 0.1, 1, 0);
                g.world.spawnParticle(Particle.BLOCK, fall, 6, 0.3, 0.3, 0.3, org.bukkit.Material.BARREL.createBlockData());
            }, i * 20L);
        }
        Bukkit.getScheduler().runTaskLater(g.plugin, () -> {
            if (g.state != Game.State.RUNNING) return;
            Block b = at.getBlock();
            b.setType(org.bukkit.Material.CHEST, false);
            if (b.getState() instanceof org.bukkit.block.Chest chest) {
                org.bukkit.inventory.Inventory inv = chest.getBlockInventory();
                int cookies = cfg().getInt("events.supply-cookies", 48);
                ThreadLocalRandom r = ThreadLocalRandom.current();
                List<Integer> slots = new ArrayList<>();
                for (int i = 0; i < 27; i++) slots.add(i);
                java.util.Collections.shuffle(slots, r);   // jeder Stapel in einen eigenen Slot
                int per = Math.min(64, Math.max(16, (cookies + 19) / 20));
                for (int left = cookies, n = 0; left > 0 && n < 24; left -= per, n++) inv.setItem(slots.get(n), new ItemStack(Items.COOKIE, Math.min(per, left)));
                inv.addItem(Items.cookieBlock(4), new ItemStack(org.bukkit.Material.GOLDEN_APPLE, 2), new ItemStack(org.bukkit.Material.ENDER_PEARL, 1));
            }
            supply = b;
            supplyLeft = 90;
            supplyOpened = false;
            g.world.playSound(at, Sound.BLOCK_ANVIL_LAND, 1f, 1.2f);
            g.world.spawnParticle(Particle.EXPLOSION, at.clone().add(0.5, 0.5, 0.5), 3, 0.5, 0.2, 0.5, 0);
        }, 160L);
    }

    private void tickSupply() {
        if (supply == null) return;
        if (supply.getType() != org.bukkit.Material.CHEST || --supplyLeft <= 0) {
            supply.setType(org.bukkit.Material.AIR, false);
            supply = null;
            return;
        }
        if (tick % 2 == 0) g.world.spawnParticle(Particle.WAX_ON, supply.getLocation().add(0.5, 1.2, 0.5), 3, 0.3, 0.2, 0.3, 0);
    }

    /** Aus dem Listener: jemand öffnet eine Truhe. */
    boolean supplyOpened(Player p, Block b) {
        if (supply == null || !supply.equals(b)) return false;
        if (!supplyOpened) {
            supplyOpened = true;
            TeamState t = g.team(p);
            g.broadcast("<acc>📦 " + (t == null ? "<txt>" : t.color.tag()) + Msg.esc(p.getName()) + " <mut>hat die Keks-Kiste geknackt!");
            supplyLeft = Math.min(supplyLeft, 20);   // noch 20 s zum Ausräumen
        }
        return true;
    }

    /** Gewitter: Blitz auf eine zufällige gebaute Maschine → 20 s keine Produktion. */
    private void lightning() {
        List<Machine> all = new java.util.ArrayList<>();
        for (TeamState t : g.teams.values()) for (Machine m : t.machines) if (m.built()) all.add(m);
        if (all.isEmpty()) {
            g.world.strikeLightningEffect(randomSpot());
            return;
        }
        Machine m = all.get(ThreadLocalRandom.current().nextInt(all.size()));
        g.world.strikeLightningEffect(m.center());
        m.disabledUntil = g.secondsPlayed() + cfg().getInt("events.lightning-seconds", 20);
        m.updateLabel();
        for (TeamState t : g.teams.values())
            if (t.machines.contains(m)) g.teamMessage(t, "<info>⚡ Ein Blitz hat eure " + m.type.displayName() + " getroffen – " + cfg().getInt("events.lightning-seconds", 20) + " s Pause!");
    }

    // ── Krümelmonster ────────────────────────────────────────────────

    private void tickBoss() {
        if (!cfg().getBoolean("boss.enabled", true) || g.tutorial() || g.duel() || g.king()) return;
        if (!bossSpawned && g.secondsPlayed() >= cfg().getInt("boss.minute", 8) * 60 / (g.rush() ? 2 : 1)) spawnBoss();
        if (boss == null) return;
        if (boss.isDead() || !boss.isValid()) {
            boss = null;
            if (bossBar != null) for (Player p : g.players()) p.hideBossBar(bossBar);
            return;
        }
        double max = boss.getAttribute(Attribute.MAX_HEALTH).getValue();
        // Niemand in der Arena → langsam heilen
        if (bossTarget == null && boss.getHealth() < max) boss.setHealth(Math.min(max, boss.getHealth() + cfg().getDouble("boss.heal-per-second", 1)));
        bossBar.progress((float) Math.max(0, Math.min(1, boss.getHealth() / max)));
        bossBar.name(Msg.mm("<pri><bold>Krümelmonster</bold> <txt>" + (int) Math.ceil(boss.getHealth()) + " <dim>/ " + (int) max
                + " <mut>· Belohnung: <acc>" + cfg().getInt("boss.reward", 64) + " 🍪 + Stärke"));
    }

    // Gesteuerter Boss (keine Vanilla-KI): bleibt in der Arena um die Mitte, jagt nur Spieler darin
    private Player bossTarget;
    private Location bossHome;
    private int bossAttackCd, bossStompCd, bossStompWarn;

    private void spawnBoss() {
        bossSpawned = true;
        Location c = g.centerSource();
        bossHome = new Location(g.world, c.getX(), ground(c.getX(), c.getZ(), c.getY()), c.getZ());
        int players = 0;
        for (TeamState t : g.teams.values()) players += t.members.size();
        double hp = cfg().getDouble("boss.hp-base", 60) + cfg().getDouble("boss.hp-per-player", 15) * players;
        boss = g.world.spawn(bossHome, Ravager.class, r -> {
            r.customName(Msg.mm("<pri><bold>Krümelmonster"));
            r.setCustomNameVisible(true);
            r.setRemoveWhenFarAway(false);
            r.setPersistent(false);
            r.setAware(false);   // eigene Steuerung, keine Vanilla-KI
            r.setCanJoinRaid(false);
            r.getAttribute(Attribute.MAX_HEALTH).setBaseValue(hp);
            r.setHealth(hp);
            if (r.getAttribute(Attribute.KNOCKBACK_RESISTANCE) != null) r.getAttribute(Attribute.KNOCKBACK_RESISTANCE).setBaseValue(1.0);
        });
        bossTarget = null;
        bossAttackCd = 40;
        bossStompCd = cfg().getInt("boss.stomp-every-seconds", 18) * 20;
        bossBar = BossBar.bossBar(Component.empty(), 1f, BossBar.Color.RED, BossBar.Overlay.NOTCHED_20);
        for (Player p : g.players()) {
            p.showBossBar(bossBar);
            p.showTitle(Title.title(Msg.mm("<pri><bold>Krümelmonster!"), Msg.mm("<mut>In der Mitte – wer es besiegt, bekommt einen Schatz"),
                    Title.Times.times(Duration.ofMillis(300), Duration.ofSeconds(3), Duration.ofMillis(600))));
            p.playSound(p.getLocation(), Sound.ENTITY_RAVAGER_ROAR, 1f, 0.8f);
        }
        g.broadcast("<pri><bold>Das Krümelmonster ist erwacht!</bold> <mut>Es bleibt in der Mitte. Besiegt es: <acc>"
                + cfg().getInt("boss.reward", 64) + " Kekse <mut>aufs Team-Konto + 2 Min. Stärke.");
    }

    /** Jeden Tick: Ziel wählen, laufen, zuschlagen, Stampfer. */
    void tickBossMove() {
        if (boss == null || !boss.isValid() || boss.isDead() || bossHome == null) return;
        double arena = cfg().getDouble("boss.arena-radius", 9);
        Location here = boss.getLocation();
        if (g.ticks() % 10 == 0) bossTarget = pickBossTarget(arena);
        if (bossAttackCd > 0) bossAttackCd--;

        // Stampfer: angekündigt, dann Rückstoß im Umkreis
        if (bossStompWarn > 0) {
            if (--bossStompWarn == 0) stomp(here);
            else if (bossStompWarn % 5 == 0) g.world.spawnParticle(Particle.CRIT, here.clone().add(0, 0.3, 0), 20, 2.5, 0.1, 2.5, 0);
            return;   // steht still, solange er ausholt
        }
        if (bossTarget != null && --bossStompCd <= 0) {
            bossStompCd = cfg().getInt("boss.stomp-every-seconds", 18) * 20;
            bossStompWarn = 35;
            g.world.playSound(here, Sound.ENTITY_RAVAGER_ROAR, 1.2f, 1.3f);
            for (Player p : g.players()) if (p.getLocation().distanceSquared(here) < 8 * 8) p.sendActionBar(Msg.mm("<bad><bold>⚠ Das Krümelmonster stampft gleich – weg da!"));
            return;
        }

        Location goal = bossTarget != null ? bossTarget.getLocation() : bossHome;
        Vector dir = goal.toVector().subtract(here.toVector()).setY(0);
        double dist = dir.length();
        if (bossTarget != null && dist < 2.6) {
            face(here, dir);
            if (bossAttackCd <= 0) {
                boss.playEffect(org.bukkit.EntityEffect.ENTITY_ATTACK);
                bossTarget.damage(cfg().getDouble("boss.hit-damage", 2), boss);
                Vector kb = dir.lengthSquared() > 0.01 ? dir.clone().normalize().multiply(0.35).setY(0.25) : new Vector(0, 0.25, 0);
                bossTarget.setVelocity(bossTarget.getVelocity().add(kb));
                bossAttackCd = cfg().getInt("boss.hit-cooldown-ticks", 40);
            }
            return;
        }
        if (dist < 0.4) return;
        double speed = cfg().getDouble("boss.walk-speed", 0.11) * (bossTarget == null ? 0.7 : 1);
        Vector step = dir.multiply(Math.min(speed, dist) / dist);
        double nx = here.getX() + step.getX(), nz = here.getZ() + step.getZ();
        // nie aus der Arena
        double dx = nx - bossHome.getX(), dz = nz - bossHome.getZ();
        double r = Math.sqrt(dx * dx + dz * dz);
        if (r > arena) {
            nx = bossHome.getX() + dx / r * arena;
            nz = bossHome.getZ() + dz / r * arena;
        }
        double ny = ground(nx, nz, here.getY());
        Location next = new Location(g.world, nx, ny, nz);
        next.setDirection(step.setY(0));
        boss.teleport(next);
    }

    private void face(Location here, Vector dir) {
        if (dir.lengthSquared() < 0.01) return;
        Location l = here.clone();
        l.setDirection(dir.clone().setY(0));
        boss.setRotation(l.getYaw(), 0);
    }

    private Player pickBossTarget(double arena) {
        Player best = null;
        double bd = Double.MAX_VALUE;
        double reach = (arena + 3) * (arena + 3);
        for (Player p : g.players()) {
            if (g.team(p) == null || g.respawning.contains(p.getUniqueId()) || p.getGameMode() != org.bukkit.GameMode.SURVIVAL) continue;
            Location l = p.getLocation();
            if (!l.getWorld().equals(g.world) || l.distanceSquared(bossHome) > reach || Math.abs(l.getY() - bossHome.getY()) > 6) continue;
            double d = l.distanceSquared(boss.getLocation());
            if (d < bd) {
                bd = d;
                best = p;
            }
        }
        return best;
    }

    private void stomp(Location here) {
        g.world.playSound(here, Sound.ENTITY_GENERIC_EXPLODE, 0.8f, 1.4f);
        g.world.spawnParticle(Particle.EXPLOSION, here.clone().add(0, 0.5, 0), 6, 2, 0.2, 2, 0);
        double radius = cfg().getDouble("boss.stomp-range", 3.5);
        for (Player p : g.players()) {
            if (g.team(p) == null || g.respawning.contains(p.getUniqueId()) || p.getGameMode() != org.bukkit.GameMode.SURVIVAL) continue;
            Vector d = p.getLocation().toVector().subtract(here.toVector());
            if (d.lengthSquared() > radius * radius) continue;
            p.damage(cfg().getDouble("boss.stomp-dmg", 2), boss);
            Vector kb = d.setY(0).lengthSquared() > 0.01 ? d.normalize().multiply(0.6) : new Vector(0, 0, 0);
            p.setVelocity(kb.setY(0.35));
        }
    }

    /** Boden unter x/z (Laub zählt nicht), nicht höher als 2 Blöcke über der aktuellen Höhe. */
    private double ground(double x, double z, double current) {
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        int y = g.world.getHighestBlockYAt(bx, bz, org.bukkit.HeightMap.MOTION_BLOCKING_NO_LEAVES);
        double top = y + 1;
        if (top - current > 2) top = current;   // nicht auf Mauern/Bäume klettern
        return top;
    }

    boolean isBoss(org.bukkit.entity.Entity e) {
        return boss != null && boss.equals(e);
    }

    void bossDamaged(Player by, double dmg) {
        bossDamage.merge(by.getUniqueId(), dmg, Double::sum);
    }

    void bossKilled(Player killer) {
        if (bossBar != null) for (Player p : g.players()) p.hideBossBar(bossBar);
        bossTarget = null;
        // Wer am meisten Schaden gemacht hat, holt die Beute fürs Team
        UUID best = bossDamage.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(null);
        Player winner = best != null ? Bukkit.getPlayer(best) : killer;
        if (winner == null) winner = killer;
        boss = null;
        TeamState t = winner == null ? null : g.team(winner);
        if (t == null) {
            g.broadcast("<mut>Das Krümelmonster ist besiegt.");
            return;
        }
        int reward = cfg().getInt("boss.reward", 64);
        t.account += reward;
        for (Player p : g.members(t)) p.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, 20 * 120, 0, false, true, true));
        g.broadcast("<pri><bold>Krümelmonster besiegt!</bold> " + t.color.colored() + " <mut>(" + Msg.esc(winner.getName())
                + ") bekommt <acc>" + reward + " Kekse <mut>+ Stärke.");
        g.updateBar(t);
        g.plugin.levels().xp(winner, 20);
        if (killer != null) g.plugin.stats().add(killer.getUniqueId(), killer.getName(), "boss_kills", 1);
    }

    // ── Fallen & Schild ──────────────────────────────────────────────

    private void tickTraps() {
        long now = System.currentTimeMillis();
        int radius = cfg().getInt("traps.radius", 12);
        for (TeamState t : g.teams.values()) {
            if (t.traps.isEmpty() || now < t.trapReadyAt) continue;
            for (Player p : g.players()) {
                TeamState pt = g.team(p);
                if (pt == null || pt == t || g.respawning.contains(p.getUniqueId()) || p.getGameMode() != org.bukkit.GameMode.SURVIVAL) continue;
                double dx = p.getX() - t.base.cx, dz = p.getZ() - t.base.cz;
                if (dx * dx + dz * dz > radius * radius) continue;
                Trap trap = t.traps.removeFirst();
                t.trapReadyAt = now + 20_000;
                trigger(t, trap, p);
                break;
            }
        }
    }

    private void trigger(TeamState t, Trap trap, Player intruder) {
        switch (trap) {
            case ALARM -> intruder.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 20 * 15, 0, false, false, true));
            case LAEHMUNG -> {
                intruder.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 20 * 8, 1, false, false, true));
                intruder.addPotionEffect(new PotionEffect(PotionEffectType.MINING_FATIGUE, 20 * 8, 1, false, false, true));
            }
            case BLINDHEIT -> {
                intruder.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 20 * 6, 0, false, false, true));
                intruder.addPotionEffect(new PotionEffect(PotionEffectType.NAUSEA, 20 * 6, 0, false, false, true));
            }
            case RUECKSTOSS -> {
                Vector away = intruder.getLocation().toVector().subtract(new Vector(t.base.cx, intruder.getY(), t.base.cz));
                if (away.lengthSquared() < 0.01) away = new Vector(1, 0, 0);
                intruder.setVelocity(away.normalize().multiply(2.2).setY(0.9));
            }
        }
        intruder.playSound(intruder.getLocation(), Sound.BLOCK_BELL_USE, 1f, 1.4f);
        Msg.send(intruder, "<bad>Du bist in eine Falle getappt: <txt>" + trap.displayName());
        g.teamMessage(t, "<bad><bold>⚠ Falle ausgelöst!</bold> <txt>" + trap.displayName() + " <mut>bei " + g.team(intruder).color.tag()
                + Msg.esc(intruder.getName()));
        for (Player o : g.members(t)) o.playSound(o.getLocation(), Sound.BLOCK_BELL_RESONATE, 1f, 1f);
    }

    boolean shielded(TeamState t) {
        return System.currentTimeMillis() < t.shieldUntil;
    }

    private void tickShields() {
        for (TeamState t : g.teams.values()) {
            if (!shielded(t) || t.base.cubeCells.isEmpty()) continue;
            int[] a = t.base.cubeCells.getFirst(), b = t.base.cubeCells.getLast();
            for (int i = 0; i < 12; i++) {
                double x = Math.min(a[0], b[0]) + ThreadLocalRandom.current().nextDouble() * (Math.abs(b[0] - a[0]) + 1);
                double z = Math.min(a[2], b[2]) + ThreadLocalRandom.current().nextDouble() * (Math.abs(b[2] - a[2]) + 1);
                double y = a[1] + ThreadLocalRandom.current().nextDouble() * MapGenerator.CUBE;
                g.world.spawnParticle(Particle.END_ROD, x, y, z, 1, 0, 0, 0, 0);
            }
            long left = (t.shieldUntil - System.currentTimeMillis()) / 1000;
            if (left == 10) g.teamMessage(t, "<info>Zuckerguss-Schild hält noch 10 s.");
        }
    }

    // ── Kopfgeld & Comeback ──────────────────────────────────────────

    private void tickBounty() {
        List<TeamState> active = new ArrayList<>(g.teams.values().stream().filter(t -> !t.members.isEmpty()).toList());
        if (active.size() < 2) return;
        active.sort(Comparator.comparingInt((TeamState t) -> -g.score(t)));
        TeamState lead = active.getFirst(), second = active.get(1);
        boolean bounty = cfg().getBoolean("bounty.enabled", true) && lead.percent() >= cfg().getInt("bounty.min-percent", 40)
                && lead.percent() - second.percent() >= cfg().getInt("bounty.lead", 15);
        for (TeamState t : active) {
            boolean b = t == lead && bounty;
            if (b && !t.bounty) {
                g.broadcast("<acc>💰 Kopfgeld auf " + t.color.colored() + "<mut>! Jeder Kill an ihnen bringt <acc>+"
                        + cfg().getInt("bounty.reward", 5) + " Extra-Kekse<mut>.");
            }
            t.bounty = b;
            if (b) for (Player p : g.members(t)) p.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 220, 0, false, false, false));
            // Comeback: weit zurückliegende Teams bekommen passiv Kekse aufs Konto
            if (cfg().getBoolean("comeback.enabled", true) && lead.percent() - t.percent() >= cfg().getInt("comeback.behind", 40)) {
                int gain = cfg().getInt("comeback.cookies", 3);
                t.account += gain;
                if (t.comebackTicks++ == 0) g.teamMessage(t, "<ok>Comeback-Hilfe aktiv: <mut>+" + gain + " Kekse alle 10 s aufs Team-Konto.");
                g.updateBar(t);
            } else {
                t.comebackTicks = 0;
            }
        }
    }

    // ── Ping ─────────────────────────────────────────────────────────

    void ping(Player p) {
        ping(p, null);
    }

    /** kind: attack, help, cookies, defend – null = automatisch (Gegner in der Nähe → Angriff). */
    void ping(Player p, String kind) {
        TeamState t = g.team(p);
        if (t == null) return;
        long now = System.currentTimeMillis();
        Long cd = g.pingCooldown.get(p.getUniqueId());
        if (cd != null && now < cd) return;
        g.pingCooldown.put(p.getUniqueId(), now + 4000);
        RayTraceResult hit = p.rayTraceBlocks(80);
        Location loc = hit != null && hit.getHitBlock() != null ? hit.getHitBlock().getLocation().add(0.5, 1, 0.5)
                : p.getEyeLocation().add(p.getLocation().getDirection().multiply(20));
        Player enemy = null;
        for (Player o : g.players()) {
            TeamState ot = g.team(o);
            if (ot != null && ot != t && o.getLocation().distanceSquared(loc) < 9) enemy = o;
        }
        String what = kind == null ? (enemy != null ? "<bad>Gegner hier!" : "<acc>Hierhin!") : switch (kind) {
            case "attack" -> "<bad>⚔ Angriff hier!";
            case "help" -> "<acc>🆘 Hilfe!";
            case "cookies" -> "<pri>🍪 Kekse hier!";
            case "defend" -> "<info>🛡 Verteidigen!";
            default -> "<acc>Hierhin!";
        };
        // Marker nur fürs eigene Team sichtbar
        org.bukkit.entity.TextDisplay marker = g.world.spawn(loc.clone().add(0, 1.8, 0), org.bukkit.entity.TextDisplay.class, td -> {
            td.text(Msg.mm(what + "\n<txt>" + Msg.esc(p.getName())));
            td.setBillboard(org.bukkit.entity.Display.Billboard.CENTER);
            td.setSeeThrough(true);
            td.setPersistent(false);
            td.setVisibleByDefault(false);
        });
        for (Player m : g.members(t)) m.showEntity(g.plugin, marker);
        Bukkit.getScheduler().runTaskLater(g.plugin, marker::remove, 160L);
        for (Player m : g.members(t)) {
            int d = (int) m.getLocation().distance(loc);
            m.sendMessage(Msg.prefixed(t.color.tag() + "📍 " + Msg.esc(p.getName()) + ": " + what + " <dim>(" + d + " Blöcke, X "
                    + loc.getBlockX() + " Z " + loc.getBlockZ() + ")"));
            m.playSound(m.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.8f, 1.8f);
        }
        Color c = t.color.armor();
        for (int i = 0; i < 5; i++) {
            Bukkit.getScheduler().runTaskLater(g.plugin, () -> {
                for (int y = 0; y < 12; y++)
                    for (Player m : g.members(t))
                        m.spawnParticle(Particle.DUST, loc.clone().add(0, y * 0.8, 0), 3, 0.05, 0.05, 0.05, 0, new Particle.DustOptions(c, 1.6f));
            }, i * 20L);
        }
    }
}
