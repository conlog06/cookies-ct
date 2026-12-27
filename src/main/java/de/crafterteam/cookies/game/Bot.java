package de.crafterteam.cookies.game;

import de.crafterteam.cookies.map.MapGenerator;
import de.crafterteam.cookies.util.Msg;
import de.crafterteam.cookies.util.Sfx;
import org.bukkit.GameMode;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.block.Block;
import org.bukkit.entity.Item;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Bot-Mitspieler (Mannequin): läuft zu den Keks-Quellen, sammelt, bringt die Kekse zum Bäcker,
 * greift Gegner in der Nähe an und baut ab und zu am gegnerischen Cube. Passive Bots (Tutorial) stehen nur in ihrer Basis.
 */
final class Bot {

    enum Task { COLLECT, RETURN, RAID, FIGHT, IDLE }

    static final List<String> NAMES = List.of("Keksi", "Krümelchen", "Schoki", "Vanilli", "Zimtstern", "Mürbi", "Butterkeks",
            "Spekulatius", "Makrone", "Plätzchen", "Lebkuchen", "Haferkeks");

    final Game g;
    final TeamState team;
    final String name;
    final boolean passive;
    Mannequin body;
    String skin;   // Minecraft-Account, dessen Skin der Bot trägt
    int carried;
    Task task;
    private Location target;
    private Player enemy;
    private int hitCooldown, respawnTicks, stuck, wait, knock, raidLeft, wantCarry;

    Bot(Game g, TeamState team, String name, boolean passive) {
        this.g = g;
        this.team = team;
        this.name = name;
        this.passive = passive;
        this.task = passive ? Task.IDLE : Task.COLLECT;
        newCarryGoal();
    }

    private org.bukkit.configuration.file.FileConfiguration cfg() {
        return g.plugin.getConfig();
    }

    String display() {
        return team.color.tag() + "[Bot] " + Msg.esc(name);
    }

    boolean alive() {
        return body != null && body.isValid();
    }

    private void newCarryGoal() {
        int min = cfg().getInt("bots.carry-min", 10), max = Math.max(min, cfg().getInt("bots.carry-max", 24));
        wantCarry = min + ThreadLocalRandom.current().nextInt(max - min + 1);
    }

    void spawn() {
        Location at = team.base.spawn.clone();
        body = g.world.spawn(at, Mannequin.class, m -> {
            m.customName(Msg.mm(display()));
            m.setCustomNameVisible(true);
            m.setPersistent(false);
            m.setRemoveWhenFarAway(false);
            m.setImmovable(false);
            m.setCanPickupItems(false);
            m.setDescription(Msg.mm("<mut>Bot"));
            if (skin != null && de.crafterteam.cookies.net.SkinCache.isFile(skin)) {
                com.destroystokyo.paper.profile.ProfileProperty tex = g.plugin.skins().texture(skin);
                if (tex != null) m.setProfile(io.papermc.paper.datacomponent.item.ResolvableProfile.resolvableProfile()
                        .uuid(java.util.UUID.nameUUIDFromBytes(("cookies-bot:" + skin).getBytes(java.nio.charset.StandardCharsets.UTF_8)))
                        .addProperty(tex).build());
            } else if (skin != null && skin.matches("[A-Za-z0-9_]{3,16}"))
                m.setProfile(io.papermc.paper.datacomponent.item.ResolvableProfile.resolvableProfile().name(skin).build());
            EntityEquipment eq = m.getEquipment();
            if (skin == null) {
                eq.setHelmet(Items.leather(Material.LEATHER_HELMET, team.color));
                eq.setChestplate(Items.leather(Material.LEATHER_CHESTPLATE, team.color));
            }
            eq.setLeggings(Items.leather(Material.LEATHER_LEGGINGS, team.color));
            eq.setBoots(Items.leather(Material.LEATHER_BOOTS, team.color));
            eq.setItemInMainHand(new ItemStack(passive ? Material.COOKIE : Material.STONE_SWORD));
            for (org.bukkit.inventory.EquipmentSlot s : org.bukkit.inventory.EquipmentSlot.values()) {
                try {
                    eq.setDropChance(s, 0f);
                } catch (IllegalArgumentException ignored) {
                }
            }
        });
        g.teamEntry(team.color, body.getUniqueId().toString(), true);
        task = passive ? Task.IDLE : Task.COLLECT;
        target = null;
        enemy = null;
    }

    void remove() {
        if (body != null) {
            g.teamEntry(team.color, body.getUniqueId().toString(), false);
            body.remove();
        }
        body = null;
    }

    // ── Tick ─────────────────────────────────────────────────────────

    void tick(int ticks) {
        if (g.state != Game.State.RUNNING) return;
        if (!alive()) {
            if (body != null) {   // Körper ohne Tod verschwunden (z. B. durch ein anderes Plugin) → neu einsteigen
                remove();
                respawnTicks = 60;
            }
            if (--respawnTicks <= 0) spawn();
            return;
        }
        Location here = body.getLocation();
        if (here.getY() < MapGenerator.Y - 25) {
            die(null);
            return;
        }
        if (hitCooldown > 0) hitCooldown--;
        if (ticks % 4 == 0 && !passive) pickup(here);
        if (ticks % 10 == 0) think(here);
        if (knock > 0) {
            knock--;
            return;
        }
        if (wait > 0) {
            wait--;
            return;
        }
        if (target != null) step(here);
        if (task == Task.FIGHT && enemy != null && hitCooldown <= 0 && enemy.getLocation().distanceSquared(here) < 2.7 * 2.7) attack();
    }

    /** Kekse in Reichweite einsammeln (wie ein Spieler). */
    private void pickup(Location here) {
        for (Item it : g.world.getNearbyEntitiesByType(Item.class, here, 1.7)) {
            if (it.getItemStack().getType() != Items.COOKIE || it.getPickupDelay() > 0) continue;
            carried += it.getItemStack().getAmount();
            it.remove();
            g.world.playSound(here, org.bukkit.Sound.ENTITY_ITEM_PICKUP, 0.4f, 1.4f);
        }
    }

    /** Entscheidung alle 0,5 s. */
    private void think(Location here) {
        if (passive) {
            if (target == null || here.distanceSquared(target) < 1.5) {
                ThreadLocalRandom r = ThreadLocalRandom.current();
                target = team.base.spawn.clone().add(r.nextDouble(-4, 4), 0, r.nextDouble(-4, 4));
                wait = 20 + r.nextInt(60);
            }
            return;
        }
        // Kampf: Gegner in der Nähe?
        Player near = nearestEnemy(here, (task == Task.FIGHT ? 14 : 7) * lvl(0.7, 1, 1.3));
        if (near != null) {
            if (task != Task.FIGHT) task = Task.FIGHT;
            enemy = near;
            target = near.getLocation();
            return;
        }
        if (task == Task.FIGHT) {
            enemy = null;
            task = carried >= wantCarry ? Task.RETURN : Task.COLLECT;
        }
        switch (task) {
            case COLLECT -> {
                if (carried >= wantCarry) {
                    task = Task.RETURN;
                    think(here);
                    return;
                }
                if (target == null || here.distanceSquared(target) < 1.6 * 1.6) {
                    target = pickSource(here);
                    if (here.distanceSquared(target) < 2.5 * 2.5) wait = 30;   // an der Quelle kurz warten
                }
            }
            case RETURN -> {
                Location baker = team.base.npcs.get(Role.BAECKER);
                Location stand = baker.clone().add(team.base.spawn.clone().subtract(baker).toVector().normalize().multiply(1.4));
                target = stand;
                if (here.distanceSquared(stand) < 2.2 * 2.2) {
                    deliver();
                    double raid = cfg().getDouble("bots.raid-chance", 0.25) * lvl(0.4, 1, 1.8);
                    TeamState victim = raidTarget();
                    if (victim != null && ThreadLocalRandom.current().nextDouble() < raid) {
                        task = Task.RAID;
                        raidLeft = 2 + ThreadLocalRandom.current().nextInt(3);
                        target = victim.base.helper.clone();
                    } else {
                        task = Task.COLLECT;
                        target = null;
                    }
                    newCarryGoal();
                }
            }
            case RAID -> {
                TeamState victim = null;
                for (TeamState t : g.teams.values()) if (t != team && target != null && t.base.helper.distanceSquared(target) < 1) victim = t;
                if (victim == null || victim.filled <= 0 || raidLeft <= 0) {
                    task = Task.COLLECT;
                    target = null;
                    return;
                }
                if (here.distanceSquared(victim.base.helper) < 2.5 * 2.5) breakCube(victim, here);
            }
            default -> {
            }
        }
    }

    private Location pickSource(Location here) {
        List<int[]> gold = g.layout.gold;
        Location best = g.centerSource();
        double bestScore = Double.MAX_VALUE;
        ThreadLocalRandom r = ThreadLocalRandom.current();
        for (int[] gp : gold) {
            Location l = new Location(g.world, gp[0] + 0.5, gp[1] + 1, gp[2] + 0.5);
            int lying = 0;
            for (Item it : g.world.getNearbyEntitiesByType(Item.class, l, 2.5)) if (it.getItemStack().getType() == Items.COOKIE) lying += it.getItemStack().getAmount();
            double score = l.distance(here) - lying * 4 + r.nextDouble(0, 10);
            if (score < bestScore) {
                bestScore = score;
                best = l;
            }
        }
        return best;
    }

    private TeamState raidTarget() {
        TeamState best = null;
        for (TeamState t : g.teams.values()) {
            if (t == team || t.filled <= 0 || g.features.shielded(t)) continue;
            if (best == null || t.filled > best.filled) best = t;
        }
        return best;
    }

    private Player nearestEnemy(Location here, double range) {
        Player best = null;
        double bd = range * range;
        for (TeamState t : g.teams.values()) {
            if (t == team) continue;
            for (Player p : g.members(t)) {
                if (g.respawning.contains(p.getUniqueId()) || p.getGameMode() != GameMode.SURVIVAL || !p.getWorld().equals(g.world)) continue;
                double d = p.getLocation().distanceSquared(here);
                if (d < bd) {
                    bd = d;
                    best = p;
                }
            }
        }
        return best;
    }

    // ── Aktionen ─────────────────────────────────────────────────────

    private void deliver() {
        if (carried <= 0) return;
        int cost = g.costPerBlock(team);
        int n = Math.min(g.openSlots(team), carried / cost);
        if (n > 0) {
            carried -= n * cost;
            team.queue += n;
            g.updateCubeLabel(team);
        }
        team.account += carried;   // Rest sicher aufs Konto
        carried = 0;
        g.updateBar(team);
        body.swingMainHand();
        Sfx.DELIVER.play(g.world, body.getLocation());
    }

    private void breakCube(TeamState victim, Location here) {
        for (int i = victim.base.cubeCells.size() - 1; i >= 0; i--) {
            int[] c = victim.base.cubeCells.get(i);
            Block b = g.world.getBlockAt(c[0], c[1], c[2]);
            if (b.getType() != Items.COOKIE_BLOCK) continue;
            if (b.getLocation().add(0.5, 0.5, 0.5).distanceSquared(here) > 6 * 6) continue;
            b.setType(Material.AIR, false);
            g.world.dropItemNaturally(b.getLocation().add(0.5, 0.5, 0.5), new ItemStack(Items.COOKIE, 1));
            victim.filled = Math.max(0, victim.filled - 1);
            victim.history.add(new int[]{g.secondsPlayed(), i, -1});
            g.cubeChanged(victim);
            g.world.spawnParticle(Particle.BLOCK, b.getLocation().add(0.5, 0.5, 0.5), 12, 0.3, 0.3, 0.3, Items.COOKIE_BLOCK.createBlockData());
            body.swingMainHand();
            raidLeft--;
            wait = 25;
            long now = System.currentTimeMillis();
            if (now - victim.lastAttackWarn > 5000) {
                victim.lastAttackWarn = now;
                g.teamMessage(victim, "<bad><bold>⚠ Euer Cube wird abgebaut!</bold> <mut>(" + display() + "<mut>)");
                for (Player o : g.members(victim)) Sfx.STEAL.play(o);
            }
            return;
        }
        raidLeft = 0;
    }

    private void attack() {
        double dmg = cfg().getDouble("bots.damage", 2.5) * lvl(0.6, 1, 1.4);
        body.swingMainHand();
        g.botHit(enemy, this);
        enemy.damage(dmg, body);
        Vector kb = enemy.getLocation().toVector().subtract(body.getLocation().toVector()).setY(0);
        if (kb.lengthSquared() > 0.01) enemy.setVelocity(enemy.getVelocity().add(kb.normalize().multiply(0.35).setY(0.25)));
        hitCooldown = (int) Math.round((14 + ThreadLocalRandom.current().nextInt(8)) * lvl(1.4, 1, 0.75));
    }

    /** Getroffen: kurz Rückstoß wirken lassen. */
    void knocked() {
        knock = 8;
    }

    void die(Player killer) {
        if (body == null) return;
        Location at = body.getLocation();
        if (carried > 0 && at.getY() > MapGenerator.Y - 20) {
            for (int left = carried; left > 0; left -= 64) g.world.dropItemNaturally(at, new ItemStack(Items.COOKIE, Math.min(64, left)));
        }
        int lost = carried;
        carried = 0;
        remove();
        respawnTicks = cfg().getInt("respawn-seconds", 5) * 20;
        task = passive ? Task.IDLE : Task.COLLECT;
        target = null;
        g.botKilled(this, killer, lost);
    }

    // ── Laufen ───────────────────────────────────────────────────────

    private double detour;
    private int detourTicks;

    /** Wert je nach Bot-Stärke (leicht / mittel / schwer). */
    private double lvl(double easy, double normal, double hard) {
        return switch (g.botLevel()) {
            case "leicht" -> easy;
            case "schwer" -> hard;
            default -> normal;
        };
    }

    private void step(Location here) {
        double speed = cfg().getDouble("bots.speed", 0.21) * (task == Task.FIGHT ? 1.15 : 1) * lvl(0.85, 1, 1.12);
        Vector dir = target.toVector().subtract(here.toVector()).setY(0);
        double dist = dir.length();
        if (dist < 0.3) return;
        dir.multiply(1 / dist);
        double len = Math.min(speed, dist);
        // Hindernis? Erst die zuletzt erfolgreiche Umweg-Richtung, dann ±30°…±135°
        double[] base = {0, 30, -30, 60, -60, 90, -90, 135, -135};
        double[] angles = new double[base.length + 1];
        angles[0] = detour;
        System.arraycopy(base, 0, angles, 1, base.length);
        for (int i = 0; i < angles.length; i++) {
            double a = angles[i];
            Vector d = rotate(dir, Math.toRadians(a)).multiply(len);
            double nx = here.getX() + d.getX(), nz = here.getZ() + d.getZ();
            double ny = ground(nx, nz);
            if (ny - here.getY() > 1.1 && stuck < 80) continue;      // zu hoch (erst nach 4 s Umweg klettern)
            if (ny < MapGenerator.Y - 12) continue;                  // Abgrund
            Location next = new Location(g.world, nx, ny, nz);
            next.setDirection(d.clone().setY(0));
            body.teleport(next);
            if (a == 0) {
                stuck = 0;
                detour = 0;
            } else {
                stuck++;
                if (i > 0) {             // neuer Umweg: ein paar Schritte beibehalten (kein Zickzack) …
                    detour = a;
                    detourTicks = 12;
                } else if (--detourTicks <= 0) detour = 0;   // … dann wieder den direkten Weg versuchen
            }
            return;
        }
        detour = 0;
        if (++stuck > 100) {   // festgefahren → neues Ziel
            target = null;
            stuck = 0;
        }
    }

    private double ground(double x, double z) {
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        int y = g.world.getHighestBlockYAt(bx, bz, HeightMap.MOTION_BLOCKING_NO_LEAVES);
        Block b = g.world.getBlockAt(bx, y, bz);
        double top = b.getBoundingBox().getMaxY();
        return Double.isFinite(top) && top > y ? top : y + 1;
    }

    private static Vector rotate(Vector v, double rad) {
        double c = Math.cos(rad), s = Math.sin(rad);
        return new Vector(v.getX() * c - v.getZ() * s, 0, v.getX() * s + v.getZ() * c);
    }
}
