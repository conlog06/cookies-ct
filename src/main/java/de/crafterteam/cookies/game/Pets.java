package de.crafterteam.cookies.game;

import de.crafterteam.cookies.CookiesPlugin;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.Ageable;
import org.bukkit.entity.Axolotl;
import org.bukkit.entity.Bee;
import org.bukkit.entity.Cat;
import org.bukkit.entity.Chicken;
import org.bukkit.entity.Fox;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Rabbit;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Kosmetik-Haustiere: laufen hinter dem Spieler her (Lobby & Runde), unverwundbar, ohne Vanilla-KI. */
public final class Pets {

    private final CookiesPlugin plugin;
    private final Map<UUID, LivingEntity> pets = new HashMap<>();
    private final Map<UUID, Cosmetic> kind = new HashMap<>();

    public Pets(CookiesPlugin plugin) {
        this.plugin = plugin;
    }

    public void start() {
        Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 20L, 2L);
    }

    public void stop() {
        for (LivingEntity e : pets.values()) e.remove();
        pets.clear();
        kind.clear();
    }

    public boolean isPet(org.bukkit.entity.Entity e) {
        for (LivingEntity p : pets.values()) if (p.getUniqueId().equals(e.getUniqueId())) return true;
        return false;
    }

    private void tick() {
        if (!plugin.getConfig().getBoolean("cosmetics.pets", true)) {
            if (!pets.isEmpty()) stop();
            return;
        }
        java.util.Set<UUID> keep = new java.util.HashSet<>();
        for (Game g : plugin.games().all()) {
            for (Player p : g.players()) {
                Cosmetic c = Cosmetic.selected(plugin, p, Cosmetic.Category.PET);
                if (c == null || !visible(g, p)) continue;
                LivingEntity pet = pets.get(p.getUniqueId());
                if (pet != null && (kind.get(p.getUniqueId()) != c || !pet.isValid() || !pet.getWorld().equals(p.getWorld()))) {
                    remove(p.getUniqueId());
                    pet = null;
                }
                if (pet == null) {
                    pet = spawn(p, c);
                    if (pet == null) continue;
                    pets.put(p.getUniqueId(), pet);
                    kind.put(p.getUniqueId(), c);
                }
                keep.add(p.getUniqueId());
                follow(p, pet, c == Cosmetic.PET_BEE);
            }
        }
        if (pets.size() > keep.size())
            for (UUID id : new java.util.ArrayList<>(pets.keySet())) if (!keep.contains(id)) remove(id);
    }

    private static boolean visible(Game g, Player p) {
        return !g.isSpectator(p) && !p.isInvisible() && p.getGameMode() != GameMode.SPECTATOR && !g.respawning.contains(p.getUniqueId());
    }

    private void remove(UUID id) {
        LivingEntity e = pets.remove(id);
        kind.remove(id);
        if (e != null) e.remove();
    }

    private LivingEntity spawn(Player p, Cosmetic c) {
        Location at = behind(p);
        Class<? extends LivingEntity> type = switch (c) {
            case PET_CAT -> Cat.class;
            case PET_RABBIT -> Rabbit.class;
            case PET_CHICKEN -> Chicken.class;
            case PET_AXOLOTL -> Axolotl.class;
            case PET_BEE -> Bee.class;
            case PET_FOX -> Fox.class;
            default -> null;
        };
        if (type == null) return null;
        return p.getWorld().spawn(at, type, e -> {
            e.setPersistent(false);
            e.setInvulnerable(true);
            e.setSilent(true);
            e.setCollidable(false);
            e.setRemoveWhenFarAway(false);
            if (e instanceof Mob m) m.setAware(false);
            if (e instanceof Ageable a) {
                a.setBaby();
                a.setAgeLock(true);
            }
            if (e instanceof Axolotl ax) ax.setVariant(Axolotl.Variant.LUCY);
            if (e instanceof Fox f) f.setFoxType(Fox.Type.RED);
        });
    }

    private static Location behind(Player p) {
        Vector back = p.getLocation().getDirection().setY(0);
        if (back.lengthSquared() < 0.01) back = new Vector(0, 0, 1);
        back.normalize().multiply(-1.4);
        Vector side = new Vector(-back.getZ(), 0, back.getX()).normalize().multiply(0.6);
        return p.getLocation().add(back).add(side);
    }

    private void follow(Player p, LivingEntity pet, boolean flying) {
        Location goal = behind(p);
        if (flying) goal.add(0, 1.2 + Math.sin(System.currentTimeMillis() / 300.0) * 0.15, 0);
        Location here = pet.getLocation();
        double d = here.distance(goal);
        if (d > 8) {
            pet.teleport(goal);
            return;
        }
        if (d < 0.25) return;
        Vector step = goal.toVector().subtract(here.toVector()).multiply(Math.min(1, 0.35 + d * 0.05));
        Location next = here.add(step);
        Vector look = p.getLocation().toVector().subtract(next.toVector()).setY(0);
        if (look.lengthSquared() > 0.01) next.setDirection(look);
        pet.teleport(next);
    }
}
