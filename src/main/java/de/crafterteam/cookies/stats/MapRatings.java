package de.crafterteam.cookies.stats;

import de.crafterteam.cookies.CookiesPlugin;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Sterne-Bewertung der Maps nach der Runde (ratings.yml). Schlecht bewertete Maps kommen seltener dran. */
public final class MapRatings {

    private final CookiesPlugin plugin;
    private final File file;
    private final YamlConfiguration data;
    private final Map<UUID, String> lastPlayed = new HashMap<>();
    private final Map<UUID, Long> lastAt = new HashMap<>();

    public MapRatings(CookiesPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "ratings.yml");
        this.data = YamlConfiguration.loadConfiguration(file);
    }

    private static String key(String map) {
        return map.replaceAll("[^A-Za-z0-9_-]", "_");
    }

    /** Am Rundenende: darf diese Map bewerten. */
    public void played(UUID id, String map) {
        lastPlayed.put(id, map);
        lastAt.put(id, System.currentTimeMillis());
    }

    /** Bewertung abgeben (1–5). Gibt die bewertete Map zurück oder null. */
    public String rate(UUID id, int stars) {
        String map = lastPlayed.get(id);
        Long at = lastAt.get(id);
        if (map == null || at == null || System.currentTimeMillis() - at > 10 * 60_000L) return null;
        data.set(key(map) + ".name", map);
        data.set(key(map) + ".votes." + id, Math.max(1, Math.min(5, stars)));
        try {
            data.save(file);
        } catch (IOException e) {
            plugin.getLogger().warning("ratings.yml: " + e.getMessage());
        }
        return map;
    }

    /** Durchschnitt (0 = noch keine Bewertung). */
    public double average(String map) {
        ConfigurationSection v = data.getConfigurationSection(key(map) + ".votes");
        if (v == null || v.getKeys(false).isEmpty()) return 0;
        double sum = 0;
        int n = 0;
        for (String k : v.getKeys(false)) {
            sum += v.getInt(k);
            n++;
        }
        return sum / n;
    }

    public int count(String map) {
        ConfigurationSection v = data.getConfigurationSection(key(map) + ".votes");
        return v == null ? 0 : v.getKeys(false).size();
    }

    /** Gewicht für die Zufallsauswahl: 5 Sterne = 1,4×, 1 Stern = 0,3×, unbewertet = 1×. */
    public double weight(String map) {
        double a = average(map);
        if (a <= 0 || count(map) < plugin.getConfig().getInt("map-rating.min-votes", 3)) return 1;
        return 0.3 + (a - 1) / 4 * 1.1;
    }

    public static String stars(double avg) {
        if (avg <= 0) return "<dim>☆☆☆☆☆ (neu)";
        int full = (int) Math.round(avg);
        return "<acc>" + "★".repeat(full) + "<dim>" + "☆".repeat(5 - full) + " <mut>" + String.format(java.util.Locale.ROOT, "%.1f", avg);
    }
}
