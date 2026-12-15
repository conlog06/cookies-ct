package de.crafterteam.cookies.editor;

import de.crafterteam.cookies.CookiesPlugin;
import de.crafterteam.cookies.game.Game;
import de.crafterteam.cookies.game.Items;
import de.crafterteam.cookies.game.PlayerSnapshot;
import de.crafterteam.cookies.game.Role;
import de.crafterteam.cookies.game.TeamColor;
import de.crafterteam.cookies.map.CustomMap;
import de.crafterteam.cookies.map.MapGenerator;
import de.crafterteam.cookies.map.Schematic;
import de.crafterteam.cookies.map.Theme;
import de.crafterteam.cookies.map.VoidGenerator;
import de.crafterteam.cookies.util.Msg;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.block.Block;
import org.bukkit.entity.Display;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.PlayerInventory;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Map-Editor: eigene Cookies-Maps bauen (Kreativmodus in einer eigenen Void-Welt), Basen/Cube/NPCs/Quellen
 * per Werkzeug setzen und als spielbare Variante speichern (Blöcke + Punkte → plugins/Cookies/maps/).
 */
public final class MapEditor implements Listener {

    public static final String WORLD_PREFIX = "ckedit_";
    private static final String[] KINDS = {"center", "ring", "glade"};
    private static final String[] KIND_NAMES = {"Mitte (groß)", "Ring (mittel)", "Lichtung (klein)"};

    private static final class Session {
        final CustomMap map;
        final World world;
        final PlayerSnapshot snapshot;
        int team, role, kind;
        final List<TextDisplay> markers = new ArrayList<>();

        Session(CustomMap map, World world, PlayerSnapshot snapshot) {
            this.map = map;
            this.world = world;
            this.snapshot = snapshot;
        }
    }

    private final CookiesPlugin plugin;
    private final Map<UUID, Session> sessions = new HashMap<>();

    public MapEditor(CookiesPlugin plugin) {
        this.plugin = plugin;
    }

    public boolean editing(Player p) {
        return sessions.containsKey(p.getUniqueId());
    }

    // ── Öffnen / Verlassen ───────────────────────────────────────────

    public void create(Player p, String name, int teams, int size, Theme theme) {
        if (CustomMap.yml(plugin, name).exists()) {
            Msg.send(p, "<bad>Die Map gibt es schon – <txt>/cookies editor bearbeiten " + Msg.esc(name));
            return;
        }
        CustomMap m = new CustomMap(name);
        m.teams = Math.max(2, Math.min(8, teams));
        m.teamSize = Math.max(1, Math.min(8, size));
        m.theme = theme;
        try {
            m.save(plugin);
        } catch (IOException e) {
            Msg.send(p, "<bad>Konnte nicht speichern: " + Msg.esc(e.getMessage()));
            return;
        }
        open(p, name, true);
    }

    public void open(Player p, String name, boolean fresh) {
        CustomMap m = CustomMap.load(plugin, name);
        if (m == null) {
            Msg.send(p, "<bad>Map <txt>" + Msg.esc(name) + " <bad>gibt es nicht. <mut>Neu: <txt>/cookies editor neu <Name> [Teams] [Größe] [Thema]");
            return;
        }
        if (editing(p)) leave(p);
        Game g = plugin.games().get(p);
        if (g != null) {
            if (g.state() == Game.State.RUNNING && !g.isSpectator(p)) {
                Msg.send(p, "<bad>Verlass zuerst deine Runde.");
                return;
            }
            g.leave(p, false);
        }
        World w = world(m, fresh);
        Session s = new Session(m, w, PlayerSnapshot.capture(p));
        sessions.put(p.getUniqueId(), s);
        PlayerSnapshot.reset(p);
        p.setGameMode(GameMode.CREATIVE);
        p.setAllowFlight(true);
        p.teleport(new Location(w, 0.5, MapGenerator.Y + 2, 0.5));
        p.setFlying(true);
        tools(p, s);
        refreshMarkers(s);
        Msg.send(p, "<acc><bold>Map-Editor: " + Msg.esc(m.name) + "</bold> <dim>(" + m.teams + "×" + m.teamSize + ", " + m.theme.displayName() + ")");
        p.sendMessage(Msg.mm("  <mut>Bau die Map frei (Kreativ, WorldEdit geht auch). Boden-Höhe wie im Spiel: <txt>y " + MapGenerator.Y));
        p.sendMessage(Msg.mm("  <mut>Werkzeuge: <txt>Rechtsklick<mut> = setzen, <txt>Schleichen + Rechtsklick<mut> = Auswahl wechseln"));
        p.sendMessage(Msg.mm("  <mut>Buch = was fehlt noch, Smaragd = speichern. <txt>/cookies editor verlassen <mut>zum Beenden."));
    }

    private World world(CustomMap m, boolean fresh) {
        String name = WORLD_PREFIX + CustomMap.slug(m.name);
        World w = Bukkit.getWorld(name);
        if (w == null) w = new WorldCreator(name).generator(new VoidGenerator()).createWorld();
        if (w == null) throw new IllegalStateException("Editor-Welt konnte nicht erstellt werden");
        w.setAutoSave(true);
        w.setGameRule(org.bukkit.GameRules.ADVANCE_TIME, false);
        w.setGameRule(org.bukkit.GameRules.ADVANCE_WEATHER, false);
        w.setGameRule(org.bukkit.GameRules.SPAWN_MOBS, false);
        w.setGameRule(org.bukkit.GameRules.SPAWN_MONSTERS, false);
        w.setGameRule(org.bukkit.GameRules.RANDOM_TICK_SPEED, 0);
        w.setTime(m.theme.time());
        int r = radiusChunks() * 16;
        w.getWorldBorder().setCenter(0.5, 0.5);
        w.getWorldBorder().setSize(r * 2.0);
        if (fresh && w.getBlockAt(0, MapGenerator.Y, 0).getType().isAir()) {
            for (int x = -12; x <= 12; x++)
                for (int z = -12; z <= 12; z++)
                    w.getBlockAt(x, MapGenerator.Y, z).setType(x == 0 && z == 0 ? Material.LODESTONE : Material.GRASS_BLOCK, false);
        }
        return w;
    }

    private int radiusChunks() {
        return Math.max(4, Math.min(24, plugin.getConfig().getInt("editor.radius-chunks", 12)));
    }

    public void leave(Player p) {
        Session s = sessions.remove(p.getUniqueId());
        if (s == null) return;
        for (TextDisplay t : s.markers) t.remove();
        s.world.save();
        s.snapshot.restore(p, plugin.lobby());
        Msg.send(p, "<mut>Editor verlassen. <dim>(Die Welt bleibt erhalten – weiterbauen mit /cookies editor bearbeiten " + Msg.esc(s.map.name) + ")");
        if (plugin.getConfig().getBoolean("auto-join", true)) Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (p.isOnline() && plugin.games().get(p) == null && !editing(p)) plugin.games().join(p);
        }, 5L);
    }

    public void shutdown() {
        for (UUID id : new ArrayList<>(sessions.keySet())) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) leave(p);
        }
    }

    public List<String> list() {
        List<String> out = new ArrayList<>();
        java.io.File[] files = CustomMap.folder(plugin).listFiles((d, n) -> n.endsWith(".yml"));
        if (files != null) for (java.io.File f : files) {
            CustomMap m = CustomMap.load(plugin, f.getName().replace(".yml", ""));
            if (m != null) out.add(m.name);
        }
        return out;
    }

    // ── Werkzeuge ────────────────────────────────────────────────────

    private void tools(Player p, Session s) {
        PlayerInventory inv = p.getInventory();
        inv.clear();
        TeamColor c = TeamColor.values()[s.team];
        Role r = Role.values()[s.role];
        inv.setItem(0, Items.tagged(c.wool(), 1, "ed_team", c.tag() + "<bold>Team: " + c.displayName(),
                "<mut>Rechtsklick: nächstes Team", "<mut>Schleichen + Rechtsklick: vorheriges"));
        inv.setItem(1, Items.tagged(Material.RECOVERY_COMPASS, 1, "ed_spawn", "<ok><bold>Spawn setzen", "<mut>Rechtsklick: Spawn von " + c.colored() + " <mut>hier (mit Blickrichtung)"));
        inv.setItem(2, Items.tagged(Items.COOKIE_BLOCK, 1, "ed_cube", "<pri><bold>Cube setzen",
                "<mut>Rechtsklick auf einen Block: Cube (5×5×5)", "<mut>beginnt darüber, wächst nach +X / +Z"));
        inv.setItem(3, Items.tagged(Material.VILLAGER_SPAWN_EGG, 1, "ed_npc", "<acc><bold>NPC: " + r.displayName(),
                "<mut>Rechtsklick: " + r.displayName() + " von " + c.colored() + " <mut>hier", "<mut>Schleichen + Rechtsklick: anderer NPC"));
        inv.setItem(4, Items.tagged(Material.CAKE, 1, "ed_helper", "<pri><bold>Lehrling Krümel", "<mut>Rechtsklick: steht hier (neben dem Cube)"));
        inv.setItem(5, Items.tagged(Material.GOLD_BLOCK, 1, "ed_source", "<acc><bold>Keks-Quelle: " + KIND_NAMES[s.kind],
                "<mut>Rechtsklick auf Block: Quelle setzen/entfernen", "<mut>Schleichen + Rechtsklick: Größe wechseln"));
        inv.setItem(6, Items.tagged(Material.CLOCK, 1, "ed_lobby", "<info><bold>Wartelobby-Spawn", "<mut>Rechtsklick: hier warten die Spieler vor dem Start"));
        inv.setItem(7, Items.tagged(Material.BOOK, 1, "ed_check", "<txt><bold>Was fehlt noch?"));
        inv.setItem(8, Items.tagged(Material.EMERALD, 1, "ed_save", "<ok><bold>Speichern", "<mut>Blöcke + Punkte sichern & als Variante eintragen"));
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        Player p = e.getPlayer();
        Session s = sessions.get(p.getUniqueId());
        if (s == null) return;
        String id = Items.id(e.getItem());
        if (id == null || !id.startsWith("ed_")) return;
        e.setCancelled(true);
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        boolean sneak = p.isSneaking();
        Block clicked = e.getClickedBlock();
        CustomMap m = s.map;
        TeamColor c = TeamColor.values()[s.team];
        CustomMap.BaseDef base = m.base(s.team);
        Location at = p.getLocation();
        double[] here = {at.getBlockX() + 0.5, at.getBlockY(), at.getBlockZ() + 0.5, Math.round(at.getYaw() / 45f) * 45f};
        switch (id) {
            case "ed_team" -> s.team = Math.floorMod(s.team + (sneak ? -1 : 1), m.teams);
            case "ed_spawn" -> {
                base.spawn = here;
                Msg.send(p, "<ok>Spawn von " + c.colored() + " <ok>gesetzt.");
            }
            case "ed_cube" -> {
                if (clicked == null) {
                    Msg.send(p, "<bad>Klick auf einen Block.");
                    return;
                }
                if (base.cube != null) frame(s.world, base.cube, null);
                base.cube = new int[]{clicked.getX(), clicked.getY() + 1, clicked.getZ()};
                frame(s.world, base.cube, c.glass());
                Msg.send(p, "<ok>Cube von " + c.colored() + " <ok>gesetzt <dim>(" + base.cube[0] + ", " + base.cube[1] + ", " + base.cube[2] + ")");
            }
            case "ed_npc" -> {
                if (sneak) s.role = (s.role + 1) % Role.values().length;
                else {
                    Role r = Role.values()[s.role];
                    base.npcs.put(r, here);
                    Msg.send(p, "<ok>" + r.displayName() + " von " + c.colored() + " <ok>gesetzt.");
                    s.role = (s.role + 1) % Role.values().length;   // gleich den nächsten NPC
                }
            }
            case "ed_helper" -> {
                base.helper = here;
                Msg.send(p, "<ok>Lehrling von " + c.colored() + " <ok>gesetzt.");
            }
            case "ed_source" -> {
                if (sneak) {
                    s.kind = (s.kind + 1) % KINDS.length;
                    break;
                }
                if (clicked == null) {
                    Msg.send(p, "<bad>Klick auf einen Block.");
                    return;
                }
                CustomMap.Source old = null;
                for (CustomMap.Source src : m.sources)
                    if (src.x() == clicked.getX() && src.y() == clicked.getY() && src.z() == clicked.getZ()) old = src;
                if (old != null) {
                    m.sources.remove(old);
                    Msg.send(p, "<mut>Keks-Quelle entfernt.");
                } else {
                    m.sources.add(new CustomMap.Source(clicked.getX(), clicked.getY(), clicked.getZ(), KINDS[s.kind]));
                    clicked.setType(Material.GOLD_BLOCK, false);
                    Msg.send(p, "<ok>Keks-Quelle <txt>" + KIND_NAMES[s.kind] + " <ok>gesetzt <dim>(" + m.sources.size() + " insgesamt)");
                }
            }
            case "ed_lobby" -> {
                m.lobby = here;
                Msg.send(p, "<ok>Wartelobby-Spawn gesetzt.");
            }
            case "ed_check" -> {
                List<String> miss = m.missing();
                if (miss.isEmpty()) Msg.send(p, "<ok><bold>Alles da!</bold> <mut>Mit dem Smaragd speichern.");
                else {
                    Msg.send(p, "<acc>Es fehlt noch:");
                    for (String x : miss) p.sendMessage(Msg.mm("  <dim>• <txt>" + x));
                }
                return;
            }
            case "ed_save" -> {
                save(p, s);
                return;
            }
            default -> {
                return;
            }
        }
        try {
            m.save(plugin);
        } catch (IOException ex) {
            Msg.send(p, "<bad>Konnte nicht speichern: " + Msg.esc(ex.getMessage()));
        }
        p.playSound(at, Sound.UI_BUTTON_CLICK, 0.6f, 1.6f);
        tools(p, s);
        refreshMarkers(s);
    }

    /** Glasrahmen um den Cube (Kanten), null = entfernen. */
    private static void frame(World w, int[] c, Material m) {
        for (int x = -1; x <= 5; x++)
            for (int y = -1; y <= 5; y++)
                for (int z = -1; z <= 5; z++) {
                    int edges = (x == -1 || x == 5 ? 1 : 0) + (y == -1 || y == 5 ? 1 : 0) + (z == -1 || z == 5 ? 1 : 0);
                    if (edges < 2 || y == -1) continue;
                    Block b = w.getBlockAt(c[0] + x, c[1] + y, c[2] + z);
                    if (m == null) {
                        if (b.getType().name().endsWith("STAINED_GLASS")) b.setType(Material.AIR, false);
                    } else if (b.getType().isAir()) b.setType(m, false);
                }
    }

    private void save(Player p, Session s) {
        List<String> miss = s.map.missing();
        if (!miss.isEmpty()) {
            Msg.send(p, "<bad>Noch nicht fertig – es fehlt: <txt>" + String.join(", ", miss.subList(0, Math.min(5, miss.size()))) + (miss.size() > 5 ? " …" : ""));
            return;
        }
        for (TextDisplay t : s.markers) t.remove();
        s.markers.clear();
        int chunks = Math.min(radiusChunks(), s.map.radius() / 16 + 2);
        Msg.send(p, "<mut>Speichere Blöcke …");
        Schematic.save(plugin, s.world, chunks, CustomMap.blocks(plugin, s.map.name), count -> {
            refreshMarkers(s);
            if (count < 0) {
                Msg.send(p, "<bad>Speichern fehlgeschlagen (siehe Konsole).");
                return;
            }
            try {
                s.map.save(plugin);
            } catch (IOException e) {
                Msg.send(p, "<bad>Punkte konnten nicht gespeichert werden.");
                return;
            }
            register(s.map);
            s.world.save();
            Msg.send(p, "<ok><bold>Gespeichert!</bold> <mut>" + count + " Blöcke. <txt>" + Msg.esc(s.map.name) + " <mut>ist jetzt in der Map-Abstimmung.");
            p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.2f);
        });
    }

    /** Als Variante in die config (maps) eintragen bzw. aktualisieren. */
    private void register(CustomMap m) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<?, ?> e : plugin.getConfig().getMapList("maps")) {
            Object custom = e.get("custom");
            if (custom != null && CustomMap.slug(String.valueOf(custom)).equals(CustomMap.slug(m.name))) continue;
            Map<String, Object> copy = new LinkedHashMap<>();
            for (Map.Entry<?, ?> x : e.entrySet()) copy.put(String.valueOf(x.getKey()), x.getValue());
            out.add(copy);
        }
        Map<String, Object> v = new LinkedHashMap<>();
        v.put("name", m.name);
        v.put("theme", m.theme.name().toLowerCase(Locale.ROOT));
        v.put("teams", m.teams);
        v.put("team-size", m.teamSize);
        v.put("custom", m.name);
        out.add(v);
        plugin.getConfig().set("maps", out);
        plugin.saveConfig();
    }

    /** Aus der Rotation nehmen (Dateien bleiben). */
    public boolean unregister(String name) {
        List<Map<String, Object>> out = new ArrayList<>();
        boolean found = false;
        for (Map<?, ?> e : plugin.getConfig().getMapList("maps")) {
            Object custom = e.get("custom");
            if (custom != null && CustomMap.slug(String.valueOf(custom)).equals(CustomMap.slug(name))) {
                found = true;
                continue;
            }
            Map<String, Object> copy = new LinkedHashMap<>();
            for (Map.Entry<?, ?> x : e.entrySet()) copy.put(String.valueOf(x.getKey()), x.getValue());
            out.add(copy);
        }
        if (found) {
            plugin.getConfig().set("maps", out);
            plugin.saveConfig();
        }
        return found;
    }

    // ── Markierungen ─────────────────────────────────────────────────

    private void refreshMarkers(Session s) {
        for (TextDisplay t : s.markers) t.remove();
        s.markers.clear();
        CustomMap m = s.map;
        for (Map.Entry<Integer, CustomMap.BaseDef> e : m.bases.entrySet()) {
            if (e.getKey() >= TeamColor.values().length) continue;
            TeamColor c = TeamColor.values()[e.getKey()];
            CustomMap.BaseDef d = e.getValue();
            if (d.spawn != null) marker(s, d.spawn, c.tag() + "<bold>Spawn " + c.displayName());
            if (d.helper != null) marker(s, d.helper, c.tag() + "Lehrling");
            if (d.cube != null) marker(s, new double[]{d.cube[0] + 2.5, d.cube[1] + 5.8, d.cube[2] + 2.5}, c.tag() + "<bold>Cube " + c.displayName());
            for (Map.Entry<Role, double[]> n : d.npcs.entrySet()) marker(s, n.getValue(), c.tag() + n.getKey().displayName());
        }
        for (CustomMap.Source src : m.sources) marker(s, new double[]{src.x() + 0.5, src.y() + 1.2, src.z() + 0.5}, "<acc>Quelle: " + src.kind());
        if (m.lobby != null) marker(s, m.lobby, "<info><bold>Wartelobby");
    }

    private void marker(Session s, double[] v, String text) {
        Location l = new Location(s.world, v[0], v[1] + 2.1, v[2]);
        s.markers.add(s.world.spawn(l, TextDisplay.class, td -> {
            td.text(Msg.mm(text));
            td.setBillboard(Display.Billboard.CENTER);
            td.setPersistent(false);
            td.setSeeThrough(true);
        }));
    }

    // ── Schutz ───────────────────────────────────────────────────────

    @EventHandler
    public void onBreak(BlockBreakEvent e) {
        Session s = sessions.get(e.getPlayer().getUniqueId());
        if (s == null) return;
        String id = Items.id(e.getPlayer().getInventory().getItemInMainHand());
        if (id != null && id.startsWith("ed_")) e.setCancelled(true);
    }

    @EventHandler
    public void onDrop(PlayerDropItemEvent e) {
        if (!editing(e.getPlayer())) return;
        String id = Items.id(e.getItemDrop().getItemStack());
        if (id != null && id.startsWith("ed_")) e.setCancelled(true);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        if (editing(e.getPlayer())) leave(e.getPlayer());
    }
}
