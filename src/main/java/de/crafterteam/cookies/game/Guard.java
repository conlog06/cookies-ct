package de.crafterteam.cookies.game;

import de.crafterteam.cookies.util.Msg;
import org.bukkit.GameMode;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.IronGolem;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Snowball;
import org.bukkit.entity.Snowman;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Vector;

/**
 * Basis-Verteidigung (beim Händler kaufen): Keks-Turm (steht still, wirft Schneebälle mit Verlangsamung)
 * und Keks-Golem (läuft in eurer Basis herum und schlägt Gegner). Beide gesteuert, ohne Vanilla-KI.
 */
final class Guard {

    enum Type {
        TURM("Keks-Turm", 40),
        GOLEM("Keks-Golem", 80);

        final String displayName;
        final double health;

        Type(String displayName, double health) {
            this.displayName = displayName;
            this.health = health;
        }
    }

    static NamespacedKey KEY;

    final Game g;
    final TeamState team;
    final Type type;
    final LivingEntity body;
    private final Location home;
    private int cooldown;
    private Player target;

    Guard(Game g, TeamState team, Type type, Location at) {
        this.g = g;
        this.team = team;
        this.type = type;
        this.home = at.clone();
        if (KEY == null) KEY = new NamespacedKey(g.plugin, "guard");
        java.util.function.Consumer<LivingEntity> setup = e -> {
            e.customName(Msg.mm(team.color.tag() + "<bold>" + type.displayName));
            e.setCustomNameVisible(true);
            e.setPersistent(false);
            e.setRemoveWhenFarAway(false);
            if (e instanceof org.bukkit.entity.Mob m) m.setAware(false);
            e.getAttribute(Attribute.MAX_HEALTH).setBaseValue(type.health);
            e.setHealth(type.health);
            if (e.getAttribute(Attribute.KNOCKBACK_RESISTANCE) != null) e.getAttribute(Attribute.KNOCKBACK_RESISTANCE).setBaseValue(1);
            e.getPersistentDataContainer().set(KEY, PersistentDataType.STRING, team.color.name());
        };
        body = type == Type.TURM ? g.world.spawn(at, Snowman.class, s -> {
            s.setDerp(false);
            setup.accept(s);
        }) : g.world.spawn(at, IronGolem.class, s -> {
            s.setPlayerCreated(true);
            setup.accept(s);
        });
        g.teamEntry(team.color, body.getUniqueId().toString(), true);
    }

    boolean alive() {
        return body.isValid() && !body.isDead();
    }

    void remove() {
        g.teamEntry(team.color, body.getUniqueId().toString(), false);
        body.remove();
    }

    private double range() {
        return g.plugin.getConfig().getDouble(type == Type.TURM ? "guards.turret-range" : "guards.golem-range", type == Type.TURM ? 11 : 8);
    }

    /** Jeden Tick. */
    void tick(int ticks) {
        if (!alive()) return;
        if (cooldown > 0) cooldown--;
        if (ticks % 10 == 0) target = pick();
        if (type == Type.TURM) {
            if (target != null && cooldown <= 0) shoot();
            if (target != null) face(target.getLocation());
            return;
        }
        // Golem: zum Ziel laufen (nie weiter als range vom Aufstellort), sonst zurück
        Location here = body.getLocation();
        Location goal = target != null ? target.getLocation() : home;
        Vector dir = goal.toVector().subtract(here.toVector()).setY(0);
        double dist = dir.length();
        if (target != null && dist < 2.4) {
            face(goal);
            if (cooldown <= 0) {
                body.playEffect(org.bukkit.EntityEffect.ENTITY_ATTACK);
                target.damage(g.plugin.getConfig().getDouble("guards.golem-damage", 3), body);
                target.setVelocity(target.getVelocity().add(dir.clone().normalize().multiply(0.4).setY(0.35)));
                cooldown = 30;
            }
            return;
        }
        if (dist < 0.4) return;
        Vector step = dir.multiply(Math.min(0.13, dist) / dist);
        double nx = here.getX() + step.getX(), nz = here.getZ() + step.getZ();
        double dx = nx - home.getX(), dz = nz - home.getZ(), r = Math.sqrt(dx * dx + dz * dz);
        double max = range();
        if (r > max) {
            nx = home.getX() + dx / r * max;
            nz = home.getZ() + dz / r * max;
        }
        int y = g.world.getHighestBlockYAt((int) Math.floor(nx), (int) Math.floor(nz), HeightMap.MOTION_BLOCKING_NO_LEAVES) + 1;
        double ny = y - here.getY() > 1.2 ? here.getY() : y;
        Location next = new Location(g.world, nx, ny, nz);
        next.setDirection(step.setY(0));
        body.teleport(next);
    }

    private void face(Location at) {
        Location l = body.getLocation();
        Vector d = at.toVector().subtract(l.toVector()).setY(0);
        if (d.lengthSquared() < 0.01) return;
        l.setDirection(d);
        body.setRotation(l.getYaw(), 0);
    }

    private Player pick() {
        Player best = null;
        double bd = range() * range();
        Location c = type == Type.TURM ? body.getLocation() : home;
        for (TeamState t : g.teams.values()) {
            if (t == team) continue;
            for (Player p : g.members(t)) {
                if (g.respawning.contains(p.getUniqueId()) || p.getGameMode() != GameMode.SURVIVAL || !p.getWorld().equals(g.world)) continue;
                double d = p.getLocation().distanceSquared(c);
                if (d < bd && (type != Type.TURM || body.hasLineOfSight(p))) {
                    bd = d;
                    best = p;
                }
            }
        }
        return best;
    }

    private void shoot() {
        Location from = body.getEyeLocation();
        Vector v = target.getEyeLocation().toVector().subtract(from.toVector());
        double d = v.length();
        v.normalize().multiply(1.5).add(new Vector(0, d * 0.012, 0));   // etwas Bogen
        Snowball s = g.world.spawn(from.add(v.clone().normalize().multiply(0.6)), Snowball.class, sb -> {
            sb.setShooter(body);
            sb.getPersistentDataContainer().set(KEY, PersistentDataType.STRING, team.color.name());
        });
        s.setVelocity(v);
        g.world.playSound(from, Sound.ENTITY_SNOW_GOLEM_SHOOT, 0.8f, 1.2f);
        cooldown = g.plugin.getConfig().getInt("guards.turret-cooldown-ticks", 25);
    }

    void died(Player killer) {
        g.world.spawnParticle(Particle.BLOCK, body.getLocation().add(0, 1, 0), 30, 0.4, 0.6, 0.4, Items.COOKIE_BLOCK.createBlockData());
        g.teamMessage(team, "<bad>⚠ Euer " + type.displayName + " wurde zerstört" + (killer != null ? " von <txt>" + Msg.esc(killer.getName()) : "") + "<bad>!");
        remove();
    }
}
