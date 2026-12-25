package de.crafterteam.cookies.stats;

import de.crafterteam.cookies.CookiesPlugin;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Einfache Statistiken in stats.yml (wins, losses, games, kills, deaths, cookies, blocks, gold). */
public final class Stats {

    public static final List<String> KEYS = List.of("wins", "losses", "games", "kills", "deaths", "cookies", "blocks", "gold", "xp",
            "coins", "elo", "season", "season_peak", "season_last", "season_last_peak", "cos_owned", "cos_kill", "cos_trail", "cos_win",
            "duel_elo", "duel_wins", "duels");

    public record Entry(UUID id, String name, Map<String, Integer> values) {
        public int get(String k) {
            return values.getOrDefault(k, 0);
        }
    }

    private final CookiesPlugin plugin;
    private final File file;
    private final Map<UUID, Entry> entries = new HashMap<>();
    private boolean dirty;

    public Stats(CookiesPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "stats.yml");
    }

    public void load() {
        entries.clear();
        if (!file.exists()) return;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        for (String k : y.getKeys(false)) {
            ConfigurationSection s = y.getConfigurationSection(k);
            if (s == null) continue;
            try {
                Map<String, Integer> v = new HashMap<>();
                for (String key : s.getKeys(false)) if (!key.equals("name") && s.isInt(key)) v.put(key, s.getInt(key));
                entries.put(UUID.fromString(k), new Entry(UUID.fromString(k), s.getString("name", "?"), v));
            } catch (IllegalArgumentException ignored) {
            }
        }
    }

    public void add(UUID id, String name, String key, int amount) {
        Entry e = entries.computeIfAbsent(id, i -> new Entry(i, name, new HashMap<>()));
        Entry fixed = e.name().equals(name) ? e : new Entry(id, name, e.values());
        fixed.values().merge(key, amount, Integer::sum);
        entries.put(id, fixed);
        dirty = true;
        plugin.lobbyBridge().stat(id, name, key, amount);
    }

    /** Wert direkt setzen (Elo, Saison, Auswahl). */
    public void set(UUID id, String name, String key, int value) {
        Entry e = entries.computeIfAbsent(id, i -> new Entry(i, name, new HashMap<>()));
        e.values().put(key, value);
        dirty = true;
    }

    public Entry get(UUID id) {
        return entries.get(id);
    }

    /** Kopie aller Einträge (für andere Threads, z. B. die Statistik-Webseite). */
    public List<Entry> snapshot() {
        List<Entry> out = new ArrayList<>(entries.size());
        for (Entry e : entries.values()) out.add(new Entry(e.id(), e.name(), new HashMap<>(e.values())));
        return out;
    }

    public List<Entry> top(String key, int n) {
        List<Entry> l = new ArrayList<>(entries.values());
        l.removeIf(e -> e.get(key) <= 0);
        l.sort((a, b) -> Integer.compare(b.get(key), a.get(key)));
        return l.subList(0, Math.min(n, l.size()));
    }

    public void save() {
        if (!dirty) return;
        YamlConfiguration y = new YamlConfiguration();
        for (Entry e : entries.values()) {
            ConfigurationSection s = y.createSection(e.id().toString());
            s.set("name", e.name());
            for (Map.Entry<String, Integer> v : e.values().entrySet()) s.set(v.getKey(), v.getValue());
        }
        String data = y.saveToString();
        dirty = false;
        Runnable write = () -> {
            try {
                java.nio.file.Files.createDirectories(file.toPath().getParent());
                java.nio.file.Files.writeString(file.toPath(), data);
            } catch (IOException ex) {
                plugin.getLogger().warning("stats.yml konnte nicht gespeichert werden: " + ex.getMessage());
            }
        };
        if (plugin.isEnabled()) org.bukkit.Bukkit.getScheduler().runTaskAsynchronously(plugin, write);
        else write.run();
    }
}
