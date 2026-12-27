package de.crafterteam.cookies.lobby;

import de.crafterteam.cookies.CookiesPlugin;
import de.crafterteam.cookies.net.LobbyDb;
import de.crafterteam.cookies.stats.Ranked;
import de.crafterteam.cookies.stats.Stats;
import de.crafterteam.cookies.util.Msg;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.world.WorldLoadEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Bestenlisten-Hologramme (Top 10) – frei platzierbar per /cookies holo, aktualisieren sich live.
 * Typen: wins, kills, cookies, blocks, elo, duel, clans, cycle (wechselt alle 10 s).
 */
public final class Holograms implements Listener {

    public static final List<String> TYPES = List.of("wins", "kills", "cookies", "blocks", "elo", "duel", "clans", "cycle");
    private static final List<String> CYCLE = List.of("wins", "elo", "cookies", "kills", "duel", "clans");

    private static final class Holo {
        final String world;
        final double x, y, z;
        final String type;
        TextDisplay entity;
        net.kyori.adventure.text.Component shown;

        Holo(String world, double x, double y, double z, String type) {
            this.world = world;
            this.x = x;
            this.y = y;
            this.z = z;
            this.type = type;
        }

        Location loc() {
            World w = Bukkit.getWorld(world);
            return w == null ? null : new Location(w, x, y, z);
        }
    }

    private final CookiesPlugin plugin;
    private final List<Holo> holos = new ArrayList<>();
    private int cycle;
    private int ticks;

    public Holograms(CookiesPlugin plugin) {
        this.plugin = plugin;
    }

    public void start() {
        load();
        Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 40L, 20L);
    }

    public void stop() {
        for (Holo h : holos) if (h.entity != null) h.entity.remove();
    }

    private void load() {
        stop();
        holos.clear();
        for (String s : plugin.getConfig().getStringList("holograms.list")) {
            String[] p = s.split(";");
            if (p.length < 5) continue;
            try {
                holos.add(new Holo(p[0], Double.parseDouble(p[1]), Double.parseDouble(p[2]), Double.parseDouble(p[3]), p[4].toLowerCase(Locale.ROOT)));
            } catch (NumberFormatException ignored) {
            }
        }
    }

    private void persist() {
        List<String> l = new ArrayList<>();
        for (Holo h : holos) l.add(String.format(Locale.ROOT, "%s;%.2f;%.2f;%.2f;%s", h.world, h.x, h.y, h.z, h.type));
        plugin.getConfig().set("holograms.list", l);
        plugin.saveConfig();
    }

    public void add(Location l, String type) {
        holos.add(new Holo(l.getWorld().getName(), l.getX(), l.getY() + 1.6, l.getZ(), type));
        persist();
        tick();
    }

    /** Nächstes Hologramm im Umkreis von 5 Blöcken entfernen. */
    public boolean removeNear(Location l) {
        Holo best = null;
        double bd = 25;
        for (Holo h : holos) {
            Location hl = h.loc();
            if (hl == null || !hl.getWorld().equals(l.getWorld())) continue;
            double d = hl.distanceSquared(l);
            if (d < bd) {
                bd = d;
                best = h;
            }
        }
        if (best == null) return false;
        if (best.entity != null) best.entity.remove();
        holos.remove(best);
        persist();
        return true;
    }

    public int count() {
        return holos.size();
    }

    @EventHandler
    public void onWorldLoad(WorldLoadEvent e) {
        Bukkit.getScheduler().runTaskLater(plugin, this::tick, 20L);
    }

    private void tick() {
        ticks++;
        if (ticks % 10 == 0) cycle = (cycle + 1) % CYCLE.size();
        if (ticks % 60 == 0) plugin.lobbyDb().refreshClanTop();
        for (Holo h : holos) {
            Location l = h.loc();
            if (l == null || !l.getWorld().isChunkLoaded(l.getBlockX() >> 4, l.getBlockZ() >> 4)) continue;
            if (h.entity == null || !h.entity.isValid()) {
                h.entity = spawn(l);
                h.shown = null;
            }
            net.kyori.adventure.text.Component text = h.type.equals("cycle") ? cycleText() : text(h.type);
            if (text == h.shown) continue;
            h.shown = text;
            h.entity.text(text);
        }
    }

    public static TextDisplay spawn(Location l) {
        return l.getWorld().spawn(l, TextDisplay.class, td -> {
            td.setBillboard(Display.Billboard.VERTICAL);
            td.setPersistent(false);
            td.setShadowed(true);
            td.setLineWidth(260);
            td.setBackgroundColor(Color.fromARGB(150, 24, 14, 8));
            td.setAlignment(TextDisplay.TextAlignment.CENTER);
        });
    }

    private static String title(String type) {
        return switch (type) {
            case "wins" -> "Siege";
            case "kills" -> "Kills";
            case "cookies" -> "Gesammelte Kekse";
            case "blocks" -> "Cube-Blöcke";
            case "elo" -> "Ranked · Saison " + Ranked.seasonName(Ranked.season());
            case "duel" -> "Keks-Duell";
            case "clans" -> "Clan-Kriege";
            default -> type;
        };
    }

    /** Text eines Top-10-Hologramms (auch für die Wartelobby). */
    public String render(String type) {
        StringBuilder sb = new StringBuilder("<logo> <dim>· <acc><bold>" + title(type) + "</bold>\n<dim>━━━━━━━━━━━━━━━━━━");
        String[] medal = {"<#FFD166>", "<#C0C0C0>", "<#CD7F32>"};
        int i = 0;
        if (type.equals("clans")) {
            List<LobbyDb.ClanStat> top = plugin.lobbyDb().clanTop();
            for (LobbyDb.ClanStat c : top) {
                String col = i < 3 ? medal[i] : "<mut>";
                sb.append("\n").append(col).append("#").append(i + 1).append(" <txt>[").append(Msg.esc(c.tag())).append("] ").append(Msg.esc(c.name()))
                        .append(" <dim>– <acc>").append(c.elo()).append(" <dim>(").append(c.wins()).append(" S)");
                i++;
            }
            if (top.isEmpty()) sb.append("\n<mut>").append(plugin.lobbyDb().clansAvailable() ? "Noch keine Clan-Kriege" : "Braucht die LobbySystem-Datenbank");
            return sb.toString();
        }
        List<Stats.Entry> top = switch (type) {
            case "elo" -> plugin.ranked().top(10);
            case "duel" -> plugin.stats().top("duel_elo", 10);
            default -> plugin.stats().top(type, 10);
        };
        String key = type.equals("duel") ? "duel_elo" : type;
        for (Stats.Entry e : top) {
            String col = i < 3 ? medal[i] : "<mut>";
            String extra = type.equals("elo") || type.equals("duel") ? " " + Ranked.tier(e.get(key)).colored() : "";
            sb.append("\n").append(col).append("#").append(i + 1).append(" <txt>").append(Msg.esc(e.name())).append(" <dim>– <acc>").append(e.get(key)).append(extra);
            i++;
        }
        if (top.isEmpty()) sb.append("\n<mut>Noch keine Einträge");
        return sb.toString();
    }

    private record Cached(net.kyori.adventure.text.Component text, String raw, long at) {}

    private final java.util.Map<String, Cached> cache = new java.util.HashMap<>();

    /** Fertiger Text, höchstens alle 10 s neu sortiert (und nur neu geparst, wenn sich etwas geändert hat). */
    private net.kyori.adventure.text.Component text(String type) {
        long now = System.currentTimeMillis();
        Cached c = cache.get(type);
        if (c != null && now - c.at() < 10_000) return c.text();
        String raw = render(type);
        Cached next = new Cached(c != null && c.raw().equals(raw) ? c.text() : Msg.mm(raw), raw, now);
        cache.put(type, next);
        return next.text();
    }

    /** Für die Wartelobby: wechselnder Typ. */
    public net.kyori.adventure.text.Component cycleText() {
        return text(CYCLE.get(cycle));
    }
}
