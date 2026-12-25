package de.crafterteam.cookies.game;

import de.crafterteam.cookies.CookiesPlugin;
import de.crafterteam.cookies.stats.Stats;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.FireworkEffect;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** Kosmetik (mit Coins kaufen): Kill-Effekte, Spuren, Siegestänze. Rein optisch. */
public enum Cosmetic {

    // Kill-Effekte
    KILL_HEARTS(Category.KILL, "Herzensbrecher", Material.RED_DYE, 300),
    KILL_COOKIES(Category.KILL, "Krümelexplosion", Material.COOKIE, 500),
    KILL_LIGHTNING(Category.KILL, "Donnerkeks", Material.LIGHTNING_ROD, 800),
    KILL_NOTES(Category.KILL, "Schlusston", Material.NOTE_BLOCK, 400),
    KILL_SOUL(Category.KILL, "Seelenfeuer", Material.SOUL_LANTERN, 650),
    // Spuren
    TRAIL_FLAME(Category.TRAIL, "Ofenglut", Material.BLAZE_POWDER, 400),
    TRAIL_CRUMBS(Category.TRAIL, "Keksspur", Material.COOKIE, 300),
    TRAIL_GLITTER(Category.TRAIL, "Zuckerglitzer", Material.SUGAR, 450),
    TRAIL_SNOW(Category.TRAIL, "Puderzucker", Material.SNOWBALL, 350),
    TRAIL_HEARTS(Category.TRAIL, "Liebesspur", Material.PINK_DYE, 600),
    // Siegestänze
    WIN_FIREWORK(Category.WIN, "Großes Feuerwerk", Material.FIREWORK_ROCKET, 500),
    WIN_COOKIERAIN(Category.WIN, "Keksregen", Material.COOKIE, 700),
    WIN_LIGHTNING(Category.WIN, "Gewitter", Material.TRIDENT, 900),
    WIN_DRAGON(Category.WIN, "Drachenatem", Material.DRAGON_BREATH, 1200),
    // Neu (immer hinten anhängen – die Reihenfolge ist in den Statistiken gespeichert!)
    TRAIL_STARS(Category.TRAIL, "Sternenstaub", Material.NETHER_STAR, -1),        // Battlepass
    KILL_FIREWORK(Category.KILL, "Feuerwerks-Kill", Material.FIREWORK_STAR, -1), // Battlepass Premium
    WIN_TOTEM(Category.WIN, "Totem-Tanz", Material.TOTEM_OF_UNDYING, -1),        // Battlepass Premium
    PET_CAT(Category.PET, "Keks-Katze", Material.STRING, 800),
    PET_RABBIT(Category.PET, "Hoppel-Keks", Material.CARROT, 600),
    PET_CHICKEN(Category.PET, "Küken", Material.EGG, 500),
    PET_AXOLOTL(Category.PET, "Axolotl", Material.AXOLOTL_BUCKET, -1),            // Battlepass
    PET_BEE(Category.PET, "Honigbiene", Material.HONEYCOMB, -1),                 // Battlepass Premium
    PET_FOX(Category.PET, "Keks-Fuchs", Material.SWEET_BERRIES, -1);             // Battlepass Premium

    public enum Category {
        KILL("Kill-Effekte", "cos_kill", Material.DIAMOND_SWORD),
        TRAIL("Spuren", "cos_trail", Material.LEATHER_BOOTS),
        WIN("Siegestänze", "cos_win", Material.FIREWORK_ROCKET),
        PET("Haustiere", "cos_pet", Material.LEAD);

        public final String name, key;
        public final Material icon;

        Category(String name, String key, Material icon) {
            this.name = name;
            this.key = key;
            this.icon = icon;
        }
    }

    public final Category category;
    public final String displayName;
    public final Material icon;
    public final int price;

    Cosmetic(Category category, String displayName, Material icon, int price) {
        this.category = category;
        this.displayName = displayName;
        this.icon = icon;
        this.price = price;
    }

    private int bit() {
        return 1 << ordinal();
    }

    public boolean owned(CookiesPlugin plugin, Player p) {
        Stats.Entry e = plugin.stats().get(p.getUniqueId());
        return e != null && (e.get("cos_owned") & bit()) != 0;
    }

    public void unlock(CookiesPlugin plugin, Player p) {
        Stats.Entry e = plugin.stats().get(p.getUniqueId());
        int owned = e == null ? 0 : e.get("cos_owned");
        plugin.stats().set(p.getUniqueId(), p.getName(), "cos_owned", owned | bit());
    }

    /** Ausgewählte Kosmetik einer Kategorie oder null. */
    public static Cosmetic selected(CookiesPlugin plugin, Player p, Category c) {
        Stats.Entry e = plugin.stats().get(p.getUniqueId());
        int v = e == null ? 0 : e.get(c.key);
        if (v <= 0 || v > values().length) return null;
        Cosmetic cos = values()[v - 1];
        return cos.category == c && cos.owned(plugin, p) ? cos : null;
    }

    public static void select(CookiesPlugin plugin, Player p, Category c, Cosmetic cos) {
        plugin.stats().set(p.getUniqueId(), p.getName(), c.key, cos == null ? 0 : cos.ordinal() + 1);
    }

    // ── Effekte ──────────────────────────────────────────────────────

    static void playKill(CookiesPlugin plugin, Player killer, Location at) {
        Cosmetic c = selected(plugin, killer, Category.KILL);
        if (c == null) return;
        World w = at.getWorld();
        Location l = at.clone().add(0, 1, 0);
        switch (c) {
            case KILL_HEARTS -> w.spawnParticle(Particle.HEART, l, 12, 0.6, 0.6, 0.6, 0);
            case KILL_COOKIES -> {
                w.spawnParticle(Particle.ITEM, l, 40, 0.4, 0.4, 0.4, 0.15, new ItemStack(Material.COOKIE));
                w.playSound(l, Sound.ENTITY_GENERIC_EAT, 1f, 1.2f);
            }
            case KILL_LIGHTNING -> w.strikeLightningEffect(at);
            case KILL_NOTES -> {
                w.spawnParticle(Particle.NOTE, l, 15, 0.7, 0.6, 0.7, 1);
                w.playSound(l, Sound.BLOCK_NOTE_BLOCK_CHIME, 1f, 0.6f);
            }
            case KILL_FIREWORK -> w.spawn(l, Firework.class, fw -> {
                var meta = fw.getFireworkMeta();
                meta.addEffect(FireworkEffect.builder().with(FireworkEffect.Type.BURST).withColor(Color.fromRGB(0xE0A458), Color.WHITE).build());
                meta.setPower(0);
                fw.setFireworkMeta(meta);
                fw.detonate();
            });
            case KILL_SOUL -> {
                w.spawnParticle(Particle.SOUL_FIRE_FLAME, l, 40, 0.3, 0.6, 0.3, 0.05);
                w.playSound(l, Sound.PARTICLE_SOUL_ESCAPE, 1.5f, 1f);
            }
            default -> {
            }
        }
    }

    static void playTrail(CookiesPlugin plugin, Player p) {
        Cosmetic c = selected(plugin, p, Category.TRAIL);
        if (c == null) return;
        Location l = p.getLocation().add(0, 0.15, 0);
        World w = l.getWorld();
        switch (c) {
            case TRAIL_FLAME -> w.spawnParticle(Particle.FLAME, l, 2, 0.1, 0, 0.1, 0.01);
            case TRAIL_CRUMBS -> w.spawnParticle(Particle.ITEM, l, 2, 0.1, 0, 0.1, 0.02, new ItemStack(Material.COOKIE));
            case TRAIL_GLITTER -> w.spawnParticle(Particle.WAX_ON, l, 2, 0.2, 0.1, 0.2, 0);
            case TRAIL_SNOW -> w.spawnParticle(Particle.SNOWFLAKE, l, 2, 0.2, 0.1, 0.2, 0);
            case TRAIL_HEARTS -> w.spawnParticle(Particle.HEART, l.add(0, 0.3, 0), 1, 0.2, 0.1, 0.2, 0);
            case TRAIL_STARS -> w.spawnParticle(Particle.END_ROD, l.add(0, 0.2, 0), 1, 0.15, 0.05, 0.15, 0.005);
            default -> {
            }
        }
    }

    static void playWin(CookiesPlugin plugin, Player p) {
        Cosmetic c = selected(plugin, p, Category.WIN);
        if (c == null) return;
        for (int i = 0; i < 6; i++) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!p.isOnline()) return;
                Location l = p.getLocation();
                World w = l.getWorld();
                switch (c) {
                    case WIN_FIREWORK -> w.spawn(l.clone().add(Math.random() * 4 - 2, 1, Math.random() * 4 - 2), Firework.class, fw -> {
                        var meta = fw.getFireworkMeta();
                        meta.addEffect(FireworkEffect.builder().with(FireworkEffect.Type.STAR).withColor(Color.ORANGE, Color.YELLOW).withTrail().build());
                        meta.setPower(1);
                        fw.setFireworkMeta(meta);
                    });
                    case WIN_COOKIERAIN -> w.spawnParticle(Particle.ITEM, l.clone().add(0, 5, 0), 60, 3, 0.5, 3, 0.05, new ItemStack(Material.COOKIE));
                    case WIN_LIGHTNING -> w.strikeLightningEffect(l.clone().add(Math.random() * 8 - 4, 0, Math.random() * 8 - 4));
                    case WIN_DRAGON -> w.spawnParticle(Particle.REVERSE_PORTAL, l.clone().add(0, 1, 0), 120, 1.5, 1, 1.5, 0.05);
                    case WIN_TOTEM -> {
                        w.spawnParticle(Particle.TOTEM_OF_UNDYING, l.clone().add(0, 1, 0), 80, 0.6, 1, 0.6, 0.4);
                        w.playSound(l, Sound.ITEM_TOTEM_USE, 0.6f, 1.3f);
                    }
                    default -> {
                    }
                }
            }, i * 20L);
        }
    }
}
