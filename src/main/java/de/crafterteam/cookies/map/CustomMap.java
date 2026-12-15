package de.crafterteam.cookies.map;

import de.crafterteam.cookies.CookiesPlugin;
import de.crafterteam.cookies.game.Role;
import de.crafterteam.cookies.game.TeamColor;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Eine selbst gebaute Map (Map-Editor): Punkte in plugins/Cookies/maps/&lt;name&gt;.yml, Blöcke in &lt;name&gt;.cmap.
 * Pro Team: Spawn, Cube (5×5×5, untere Ecke), 4 NPCs, Lehrling. Dazu Keks-Quellen und der Wartelobby-Spawn.
 */
public final class CustomMap {

    /** Punkte einer Team-Basis (Weltkoordinaten). */
    public static final class BaseDef {
        public double[] spawn;            // x, y, z, yaw
        public int[] cube;                // untere Ecke x, y, z
        public final Map<Role, double[]> npcs = new EnumMap<>(Role.class);
        public double[] helper;

        boolean complete() {
            return spawn != null && cube != null && helper != null && npcs.size() == Role.values().length;
        }
    }

    public record Source(int x, int y, int z, String kind) {}

    public final String name;
    public Theme theme = Theme.BAECKEREI;
    public int teams = 4, teamSize = 2;
    public double[] lobby;
    public final List<Source> sources = new ArrayList<>();
    public final Map<Integer, BaseDef> bases = new TreeMap<>();

    public CustomMap(String name) {
        this.name = name;
    }

    public static String slug(String name) {
        return name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]", "_");
    }

    public static File folder(CookiesPlugin plugin) {
        return new File(plugin.getDataFolder(), "maps");
    }

    public static File yml(CookiesPlugin plugin, String name) {
        return new File(folder(plugin), slug(name) + ".yml");
    }

    public static File blocks(CookiesPlugin plugin, String name) {
        return new File(folder(plugin), slug(name) + ".cmap");
    }

    public static boolean exists(CookiesPlugin plugin, String name) {
        return yml(plugin, name).exists() && blocks(plugin, name).exists();
    }

    public BaseDef base(int team) {
        return bases.computeIfAbsent(team, k -> new BaseDef());
    }

    // ── Laden / Speichern ────────────────────────────────────────────

    public static CustomMap load(CookiesPlugin plugin, String name) {
        File f = yml(plugin, name);
        if (!f.exists()) return null;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(f);
        CustomMap m = new CustomMap(y.getString("name", name));
        m.theme = Theme.parse(y.getString("theme", "baeckerei"));
        m.teams = Math.max(2, Math.min(8, y.getInt("teams", 4)));
        m.teamSize = Math.max(1, Math.min(8, y.getInt("team-size", 2)));
        m.lobby = parse(y.getString("lobby"));
        for (String s : y.getStringList("sources")) {
            String[] p = s.split(",");
            if (p.length < 4) continue;
            try {
                m.sources.add(new Source(Integer.parseInt(p[0].trim()), Integer.parseInt(p[1].trim()), Integer.parseInt(p[2].trim()), p[3].trim()));
            } catch (NumberFormatException ignored) {
            }
        }
        ConfigurationSection bs = y.getConfigurationSection("bases");
        if (bs != null) {
            for (String k : bs.getKeys(false)) {
                ConfigurationSection b = bs.getConfigurationSection(k);
                if (b == null) continue;
                BaseDef d = m.base(Integer.parseInt(k));
                d.spawn = parse(b.getString("spawn"));
                double[] c = parse(b.getString("cube"));
                d.cube = c == null ? null : new int[]{(int) c[0], (int) c[1], (int) c[2]};
                d.helper = parse(b.getString("helper"));
                for (Role r : Role.values()) {
                    double[] n = parse(b.getString("npc-" + r.name().toLowerCase(Locale.ROOT)));
                    if (n != null) d.npcs.put(r, n);
                }
            }
        }
        return m;
    }

    public void save(CookiesPlugin plugin) throws IOException {
        YamlConfiguration y = new YamlConfiguration();
        y.set("name", name);
        y.set("theme", theme.name().toLowerCase(Locale.ROOT));
        y.set("teams", teams);
        y.set("team-size", teamSize);
        y.set("lobby", fmt(lobby));
        List<String> src = new ArrayList<>();
        for (Source s : sources) src.add(s.x() + "," + s.y() + "," + s.z() + "," + s.kind());
        y.set("sources", src);
        for (Map.Entry<Integer, BaseDef> e : bases.entrySet()) {
            String k = "bases." + e.getKey();
            BaseDef d = e.getValue();
            y.set(k + ".spawn", fmt(d.spawn));
            y.set(k + ".cube", d.cube == null ? null : d.cube[0] + "," + d.cube[1] + "," + d.cube[2]);
            y.set(k + ".helper", fmt(d.helper));
            for (Map.Entry<Role, double[]> n : d.npcs.entrySet()) y.set(k + ".npc-" + n.getKey().name().toLowerCase(Locale.ROOT), fmt(n.getValue()));
        }
        folder(plugin).mkdirs();
        y.save(yml(plugin, name));
    }

    private static double[] parse(String s) {
        if (s == null || s.isBlank()) return null;
        String[] p = s.split(",");
        double[] out = new double[Math.max(4, p.length)];
        try {
            for (int i = 0; i < p.length; i++) out[i] = Double.parseDouble(p[i].trim());
        } catch (NumberFormatException e) {
            return null;
        }
        return out;
    }

    private static String fmt(double[] v) {
        if (v == null) return null;
        return String.format(Locale.ROOT, "%.2f,%.2f,%.2f,%.1f", v[0], v[1], v[2], v.length > 3 ? v[3] : 0);
    }

    // ── Prüfen ───────────────────────────────────────────────────────

    /** Was fehlt noch? Leer = spielbereit. */
    public List<String> missing() {
        List<String> out = new ArrayList<>();
        TeamColor[] colors = TeamColor.values();
        for (int i = 0; i < teams; i++) {
            BaseDef d = bases.get(i);
            String n = colors[i].displayName();
            if (d == null) {
                out.add("Team " + n + ": alles");
                continue;
            }
            if (d.spawn == null) out.add("Team " + n + ": Spawn");
            if (d.cube == null) out.add("Team " + n + ": Cube");
            if (d.helper == null) out.add("Team " + n + ": Lehrling");
            for (Role r : Role.values()) if (!d.npcs.containsKey(r)) out.add("Team " + n + ": " + r.displayName());
        }
        if (sources.isEmpty()) out.add("Mindestens eine Keks-Quelle");
        if (lobby == null) out.add("Wartelobby-Spawn");
        return out;
    }

    /** Äußerster Punkt (für die Weltgrenze). */
    public int radius() {
        double r = 40;
        for (BaseDef d : bases.values()) {
            if (d.spawn != null) r = Math.max(r, Math.max(Math.abs(d.spawn[0]), Math.abs(d.spawn[2])));
            if (d.cube != null) r = Math.max(r, Math.max(Math.abs(d.cube[0]) + 5, Math.abs(d.cube[2]) + 5));
        }
        for (Source s : sources) r = Math.max(r, Math.max(Math.abs(s.x()), Math.abs(s.z())));
        return (int) Math.ceil(r) + 25;
    }

    // ── Spielen ──────────────────────────────────────────────────────

    /** Layout für eine Runde (Blöcke sind schon eingefügt). */
    public MapGenerator.Layout toLayout(World w, List<TeamColor> colors) {
        MapGenerator.Layout l = new MapGenerator.Layout();
        l.custom = true;
        l.radius = radius();
        for (int i = 0; i < colors.size(); i++) {
            BaseDef d = bases.get(i);
            if (d == null || !d.complete()) continue;
            int cx = (int) Math.floor(d.spawn[0]), cz = (int) Math.floor(d.spawn[2]);
            int fx = 0, fz = 0;
            if (Math.abs(cx) >= Math.abs(cz)) fx = cx > 0 ? -1 : 1;
            else fz = cz > 0 ? -1 : 1;
            MapGenerator.Base b = new MapGenerator.Base(colors.get(i), cx, cz, fx, fz);
            b.spawn = loc(w, d.spawn);
            b.helper = loc(w, d.helper);
            for (Map.Entry<Role, double[]> n : d.npcs.entrySet()) b.npcs.put(n.getKey(), loc(w, n.getValue()));
            for (int y = 0; y < MapGenerator.CUBE; y++)
                for (int z = 0; z < MapGenerator.CUBE; z++)
                    for (int x = 0; x < MapGenerator.CUBE; x++) b.cubeCells.add(new int[]{d.cube[0] + x, d.cube[1] + y, d.cube[2] + z});
            l.bases.add(b);
        }
        for (Source s : sources) {
            l.gold.add(new int[]{s.x(), s.y(), s.z()});
            l.goldKind.add(s.kind());
        }
        l.lobby = loc(w, lobby);
        return l;
    }

    private static Location loc(World w, double[] v) {
        return new Location(w, v[0], v[1], v[2], (float) (v.length > 3 ? v[3] : 0), 0);
    }
}
