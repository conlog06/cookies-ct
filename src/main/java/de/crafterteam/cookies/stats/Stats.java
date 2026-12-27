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
    private final Map<UUID, Entry> entries = new java.util.concurrent.ConcurrentHashMap<>();   // Chat & Webseite lesen asynchron
    private volatile boolean dirty;
    private long saveSeq, writtenSeq;

    public Stats(CookiesPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "stats.yml");
    }

    public void load() {
        entries.clear();
        if (!file.exists()) return;
        YamlConfiguration y = new YamlConfiguration();
        try {
            y.load(file);
        } catch (IOException | org.bukkit.configuration.InvalidConfigurationException ex) {
            // beschädigte Datei sichern, statt sie beim nächsten Speichern zu überschreiben
            File copy = new File(file.getParentFile(), "stats-defekt-" + System.currentTimeMillis() + ".yml");
            try {
                java.nio.file.Files.copy(file.toPath(), copy.toPath());
            } catch (IOException ignored) {
            }
            plugin.getLogger().severe("stats.yml ist beschädigt – Kopie liegt in " + copy.getName() + ": " + ex.getMessage());
            return;
        }
        for (String k : y.getKeys(false)) {
            ConfigurationSection s = y.getConfigurationSection(k);
            if (s == null) continue;
            try {
                Map<String, Integer> v = new java.util.concurrent.ConcurrentHashMap<>();
                for (String key : s.getKeys(false)) if (!key.equals("name") && s.isInt(key)) v.put(key, s.getInt(key));
                entries.put(UUID.fromString(k), new Entry(UUID.fromString(k), s.getString("name", "?"), v));
            } catch (IllegalArgumentException ignored) {
            }
        }
    }

    public void add(UUID id, String name, String key, int amount) {
        Entry e = entries.computeIfAbsent(id, i -> new Entry(i, name, new java.util.concurrent.ConcurrentHashMap<>()));
        Entry fixed = e.name().equals(name) ? e : new Entry(id, name, e.values());
        fixed.values().merge(key, amount, Integer::sum);
        entries.put(id, fixed);
        dirty = true;
        plugin.lobbyBridge().stat(id, name, key, amount);
    }

    /** Wert direkt setzen (Elo, Saison, Auswahl). */
    public void set(UUID id, String name, String key, int value) {
        Entry e = entries.computeIfAbsent(id, i -> new Entry(i, name, new java.util.concurrent.ConcurrentHashMap<>()));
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

    /** Kopie auf dem Hauptthread, YAML & Schreiben im Hintergrund (beim Herunterfahren direkt). */
    public void save() {
        boolean running = plugin.isEnabled();
        if (!dirty && running) return;
        dirty = false;
        List<Entry> snap = snapshot();
        long seq = ++saveSeq;
        if (running) org.bukkit.Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> write(snap, seq));
        else write(snap, seq);
    }

    private synchronized void write(List<Entry> snap, long seq) {
        if (seq <= writtenSeq) return;   // ein neuerer Stand ist schon gespeichert
        YamlConfiguration y = new YamlConfiguration();
        for (Entry e : snap) {
            ConfigurationSection s = y.createSection(e.id().toString());
            s.set("name", e.name());
            for (Map.Entry<String, Integer> v : e.values().entrySet()) s.set(v.getKey(), v.getValue());
        }
        java.nio.file.Path target = file.toPath(), tmp = target.resolveSibling("stats.yml.tmp");
        try {
            java.nio.file.Files.createDirectories(target.getParent());
            java.nio.file.Files.writeString(tmp, y.saveToString());
            java.nio.file.Files.move(tmp, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING);   // nie eine halbe Datei
            writtenSeq = seq;
        } catch (IOException ex) {
            dirty = true;
            plugin.getLogger().warning("stats.yml konnte nicht gespeichert werden: " + ex.getMessage());
        }
    }
}
