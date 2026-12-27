package de.crafterteam.cookies.stats;

import de.crafterteam.cookies.CookiesPlugin;
import de.crafterteam.cookies.game.Cosmetic;
import de.crafterteam.cookies.util.Msg;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

/**
 * Battlepass pro Saison (Monat): 30 Stufen, Battlepass-XP = normale XP aus Runden.
 * Kostenloser Pfad für alle, Premium-Pfad mit Recht cookies.battlepass.premium. Belohnungen kommen automatisch.
 */
public final class Battlepass {

    public static final int TIERS = 30;

    /** Belohnung einer Stufe. */
    public record Reward(int coins, Cosmetic cosmetic, String title) {
        public String text() {
            if (cosmetic != null) return "<pri>" + cosmetic.displayName + " <dim>(" + cosmetic.category.name + ")";
            if (title != null) return "<acc>Titel „" + title + "“";
            return "<acc>" + coins + " Coins";
        }

        public Material icon() {
            if (cosmetic != null) return cosmetic.icon;
            if (title != null) return Material.NAME_TAG;
            return coins >= 100 ? Material.GOLD_BLOCK : Material.GOLD_NUGGET;
        }
    }

    private final CookiesPlugin plugin;

    public Battlepass(CookiesPlugin plugin) {
        this.plugin = plugin;
    }

    public int xpPerTier() {
        return Math.max(50, plugin.getConfig().getInt("battlepass.xp-per-tier", 250));
    }

    public static Reward free(int tier) {
        return switch (tier) {
            case 10 -> new Reward(0, Cosmetic.TRAIL_STARS, null);
            case 20 -> new Reward(0, Cosmetic.PET_AXOLOTL, null);
            case 30 -> new Reward(0, null, "Saison-Held");
            default -> new Reward(tier % 5 == 0 ? 100 : 25, null, null);
        };
    }

    public static Reward premium(int tier) {
        return switch (tier) {
            case 5 -> new Reward(0, Cosmetic.PET_BEE, null);
            case 15 -> new Reward(0, Cosmetic.KILL_FIREWORK, null);
            case 25 -> new Reward(0, Cosmetic.WIN_TOTEM, null);
            case 30 -> new Reward(0, Cosmetic.PET_FOX, null);
            default -> new Reward(tier % 5 == 0 ? 250 : 60, null, null);
        };
    }

    private Stats.Entry entry(Player p) {
        return plugin.stats().get(p.getUniqueId());
    }

    private int get(Player p, String k) {
        Stats.Entry e = entry(p);
        return e == null ? 0 : e.get(k);
    }

    /** Neue Saison → Fortschritt zurück. */
    private void roll(Player p) {
        int season = Ranked.season();
        if (get(p, "bp_season") == season) return;
        plugin.stats().set(p.getUniqueId(), p.getName(), "bp_season", season);
        plugin.stats().set(p.getUniqueId(), p.getName(), "bp_xp", 0);
        plugin.stats().set(p.getUniqueId(), p.getName(), "bp_free", 0);
        plugin.stats().set(p.getUniqueId(), p.getName(), "bp_prem", 0);
    }

    public int xp(Player p) {
        roll(p);
        return get(p, "bp_xp");
    }

    public int tier(Player p) {
        return Math.min(TIERS, xp(p) / xpPerTier());
    }

    public boolean premium(Player p) {
        return p.hasPermission("cookies.battlepass.premium");
    }

    /** Aus Levels.xp(): Battlepass-XP gutschreiben und neue Stufen auszahlen. */
    public void addXp(Player p, int amount) {
        if (!plugin.getConfig().getBoolean("battlepass.enabled", true) || amount <= 0) return;
        roll(p);
        plugin.stats().set(p.getUniqueId(), p.getName(), "bp_xp", get(p, "bp_xp") + amount);
        claim(p);
    }

    /** Alle erreichten, noch nicht ausgezahlten Stufen auszahlen. */
    public void claim(Player p) {
        if (!plugin.getConfig().getBoolean("battlepass.enabled", true)) return;
        int tier = tier(p);
        int free = get(p, "bp_free");
        for (int t = free + 1; t <= tier; t++) give(p, free(t), t, false);
        if (tier > free) plugin.stats().set(p.getUniqueId(), p.getName(), "bp_free", tier);
        if (premium(p)) {
            int prem = get(p, "bp_prem");
            for (int t = prem + 1; t <= tier; t++) give(p, premium(t), t, true);
            if (tier > prem) plugin.stats().set(p.getUniqueId(), p.getName(), "bp_prem", tier);
        }
    }

    private void give(Player p, Reward r, int tier, boolean prem) {
        if (r.coins() > 0) plugin.coins().give(p, r.coins());
        if (r.cosmetic() != null) r.cosmetic().unlock(plugin, p);
        if (r.title() != null) plugin.stats().set(p.getUniqueId(), p.getName(), "bp_hero", 1);
        Msg.send(p, "<acc><bold>Battlepass Stufe " + tier + "</bold>" + (prem ? " <pri>[Premium]" : "") + " <mut>→ " + r.text());
        p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.6f, 1.6f);
    }
}
