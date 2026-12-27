package de.crafterteam.cookies.web;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import de.crafterteam.cookies.CookiesPlugin;
import de.crafterteam.cookies.stats.Levels;
import de.crafterteam.cookies.stats.Ranked;
import de.crafterteam.cookies.stats.Stats;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executors;

/**
 * Statistik-Webseite (eingebauter Webserver, Standard-Port 8167):
 * „/“ Bestenlisten, „/spieler/&lt;Name&gt;“ Profil, „/api/top/&lt;key&gt;“ JSON. Daten alle 30 s vom Hauptthread kopiert.
 */
public final class StatsWeb {

    private final CookiesPlugin plugin;
    private HttpServer server;
    private java.util.concurrent.ExecutorService pool;
    private long refreshedAt;
    private volatile List<Stats.Entry> snap = List.of();
    private volatile List<de.crafterteam.cookies.net.LobbyDb.ClanStat> clans = List.of();

    public StatsWeb(CookiesPlugin plugin) {
        this.plugin = plugin;
    }

    public void start() {
        if (!plugin.getConfig().getBoolean("web.enabled", true)) return;
        int port = plugin.getConfig().getInt("web.port", 8167);
        try {
            server = HttpServer.create(new InetSocketAddress(port), 0);
            pool = Executors.newFixedThreadPool(2, r -> {
                Thread t = new Thread(r, "Cookies-Web");
                t.setDaemon(true);
                return t;
            });
            server.setExecutor(pool);
            server.createContext("/", this::handle);
            server.start();
            plugin.getLogger().info("Statistik-Webseite läuft auf Port " + port + ".");
        } catch (IOException e) {
            plugin.getLogger().warning("Statistik-Webseite konnte nicht starten (Port " + port + "): " + e.getMessage());
        }
    }

    /** Daten nur holen, wenn jemand die Seite aufruft (höchstens alle 30 s, im Web-Thread). */
    private synchronized void refresh() {
        long now = System.currentTimeMillis();
        if (now - refreshedAt < 30_000) return;
        refreshedAt = now;
        snap = plugin.stats().snapshot();
        clans = plugin.lobbyDb().clanTop();
    }

    public void stop() {
        if (server != null) server.stop(0);
        if (pool != null) pool.shutdownNow();
    }

    // ── HTTP ─────────────────────────────────────────────────────────

    private void handle(HttpExchange ex) throws IOException {
        try {
            refresh();
            String path = URLDecoder.decode(ex.getRequestURI().getPath(), StandardCharsets.UTF_8);
            String q = ex.getRequestURI().getQuery();
            if (path.equals("/") && q != null && q.startsWith("name=")) {
                String n = URLDecoder.decode(q.substring(5), StandardCharsets.UTF_8).trim();
                ex.getResponseHeaders().add("Location", "/spieler/" + n.replaceAll("[^A-Za-z0-9_]", ""));
                send(ex, 302, "text/plain", "");
                return;
            }
            if (path.equals("/")) send(ex, 200, "text/html; charset=utf-8", index());
            else if (path.startsWith("/spieler/")) {
                String name = path.substring(9).replaceAll("[^A-Za-z0-9_]", "");
                String html = player(name);
                send(ex, html == null ? 404 : 200, "text/html; charset=utf-8", html == null ? page("Nicht gefunden",
                        "<div class='card'><h2>Spieler nicht gefunden</h2><p class='mut'>" + esc(name) + " hat noch keine Runde gespielt.</p><a href='/'>← Zurück</a></div>") : html);
            } else if (path.startsWith("/api/top/")) {
                String key = path.substring(9).replaceAll("[^a-z_]", "");
                StringBuilder b = new StringBuilder("[");
                for (Stats.Entry e : top(key, 50)) {
                    if (b.length() > 1) b.append(',');
                    b.append("{\"name\":\"").append(e.name().replace("\"", "")).append("\",\"value\":").append(e.get(key)).append('}');
                }
                send(ex, 200, "application/json", b.append(']').toString());
            } else send(ex, 404, "text/plain", "404");
        } catch (RuntimeException e) {
            send(ex, 500, "text/plain", "Fehler");
        }
    }

    private static void send(HttpExchange ex, int code, String type, String body) throws IOException {
        byte[] b = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().add("Content-Type", type);
        ex.getResponseHeaders().add("Cache-Control", "max-age=30");
        ex.sendResponseHeaders(code, b.length == 0 ? -1 : b.length);
        if (b.length > 0) try (OutputStream o = ex.getResponseBody()) {
            o.write(b);
        }
        ex.close();
    }

    // ── Seiten ───────────────────────────────────────────────────────

    private List<Stats.Entry> top(String key, int n) {
        int season = Ranked.season();
        List<Stats.Entry> l = new ArrayList<>(snap);
        l.removeIf(e -> e.get(key) <= 0 || (key.equals("elo") && e.get("season") != season));
        l.sort(Comparator.comparingInt((Stats.Entry e) -> -e.get(key)));
        return l.subList(0, Math.min(n, l.size()));
    }

    private static String esc(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("'", "&#39;").replace("\"", "&quot;");
    }

    private static String head(String name) {
        return "<img class='head' loading='lazy' src='https://mc-heads.net/avatar/" + esc(name) + "/32' alt=''>";
    }

    private String table(String title, String key, String unit) {
        StringBuilder b = new StringBuilder("<div class='card'><h2>" + title + "</h2><ol>");
        List<Stats.Entry> l = top(key, 10);
        for (Stats.Entry e : l) {
            b.append("<li><a href='/spieler/").append(esc(e.name())).append("'>").append(head(e.name())).append("<span>").append(esc(e.name()))
                    .append("</span></a><b>").append(e.get(key)).append(unit).append("</b></li>");
        }
        if (l.isEmpty()) b.append("<li class='mut'>Noch keine Einträge</li>");
        return b.append("</ol></div>").toString();
    }

    private String index() {
        StringBuilder b = new StringBuilder();
        b.append("<form class='search' action='/'><input name='name' placeholder='Spielername suchen …' maxlength='16' autocomplete='off'><button>Suchen</button></form>");
        b.append("<p class='mut center'>Saison ").append(Ranked.seasonName(Ranked.season())).append(" · ").append(snap.size()).append(" Spieler</p>");
        b.append("<div class='grid'>");
        b.append(table("Ranked-Elo", "elo", ""));
        b.append(table("Siege", "wins", ""));
        b.append(table("Kills", "kills", ""));
        b.append(table("Gesammelte Kekse", "cookies", ""));
        b.append(table("Cube-Blöcke", "blocks", ""));
        b.append(table("Keks-Duell", "duel_elo", ""));
        StringBuilder c = new StringBuilder("<div class='card'><h2>Clan-Kriege</h2><ol>");
        for (var cl : clans) c.append("<li><span>[").append(esc(cl.tag())).append("] ").append(esc(cl.name())).append("</span><b>").append(cl.elo()).append("</b></li>");
        if (clans.isEmpty()) c.append("<li class='mut'>Noch keine Clan-Kriege</li>");
        b.append(c).append("</ol></div>");
        b.append("</div>");
        return page("Bestenlisten", b.toString());
    }

    private String player(String name) {
        Stats.Entry e = null;
        for (Stats.Entry x : snap) if (x.name().equalsIgnoreCase(name)) e = x;
        if (e == null) return null;
        int lvl = Levels.level(e.get("xp"));
        int elo = e.get("season") == Ranked.season() && e.get("elo") > 0 ? e.get("elo") : Ranked.START;
        Ranked.Tier tier = Ranked.tier(elo);
        int games = e.get("games"), wins = e.get("wins"), kills = e.get("kills"), deaths = e.get("deaths");
        String wr = games == 0 ? "–" : Math.round(wins * 100.0 / games) + " %";
        String kd = deaths == 0 ? String.valueOf(kills) : String.format(Locale.ROOT, "%.2f", kills / (double) deaths);
        StringBuilder b = new StringBuilder("<div class='card profile'><img class='body' src='https://mc-heads.net/body/" + esc(e.name()) + "/120' alt=''><div>");
        b.append("<h2>").append(esc(e.name())).append("</h2>");
        b.append("<p><span class='pill'>Level ").append(lvl).append("</span>");
        if (e.get("prestige") > 0) b.append(" <span class='pill gold'>✦ Prestige ").append(e.get("prestige")).append("</span>");
        b.append(" <span class='pill'>").append(tier.name()).append(" · ").append(elo).append(" Elo</span></p>");
        b.append("</div></div><div class='grid stats'>");
        String[][] rows = {{"Runden", String.valueOf(games)}, {"Siege", String.valueOf(wins)}, {"Siegquote", wr}, {"Kills", String.valueOf(kills)},
                {"K/D", kd}, {"Kekse gesammelt", String.valueOf(e.get("cookies"))}, {"Cube-Blöcke", String.valueOf(e.get("blocks"))},
                {"Geklaut", String.valueOf(e.get("stolen"))}, {"Duelle gewonnen", String.valueOf(e.get("duel_wins"))},
                {"Duell-Elo", String.valueOf(e.get("duel_elo") > 0 ? e.get("duel_elo") : Ranked.START)}, {"Bestes Elo (Saison)", String.valueOf(e.get("season_peak"))},
                {"Krümelmonster besiegt", String.valueOf(e.get("boss_kills"))}};
        for (String[] r : rows) b.append("<div class='card stat'><small>").append(r[0]).append("</small><b>").append(r[1]).append("</b></div>");
        b.append("</div><p class='center'><a href='/'>← Bestenlisten</a></p>");
        return page(e.name(), b.toString());
    }

    private String page(String title, String body) {
        String server = esc(plugin.getConfig().getString("web.title", "CrafterTeam Cookies"));
        return "<!doctype html><html lang='de'><head><meta charset='utf-8'><meta name='viewport' content='width=device-width,initial-scale=1'>"
                + "<title>" + esc(title) + " · " + server + "</title><style>"
                + ":root{--bg:#1d1410;--card:#2a1d16;--line:#3d2a1f;--txt:#f3e6d8;--mut:#b49a85;--acc:#e8a33d;--pri:#d97b4a}"
                + "*{box-sizing:border-box}body{margin:0;background:var(--bg);color:var(--txt);font:16px/1.5 system-ui,sans-serif}"
                + "header{padding:28px 16px 8px;text-align:center}header h1{margin:0;font-size:28px}header h1 span{color:var(--acc)}"
                + "main{max-width:1100px;margin:0 auto;padding:0 16px 40px}.grid{display:grid;grid-template-columns:repeat(auto-fill,minmax(300px,1fr));gap:14px}"
                + ".card{background:var(--card);border:1px solid var(--line);border-radius:14px;padding:16px}.card h2{margin:0 0 10px;font-size:18px;color:var(--acc)}"
                + "ol{margin:0;padding:0;list-style:none;counter-reset:r}li{display:flex;align-items:center;justify-content:space-between;padding:6px 0;border-top:1px solid var(--line);counter-increment:r}"
                + "li:first-child{border-top:0}li a{display:flex;align-items:center;gap:10px;color:var(--txt);text-decoration:none}li a::before{content:counter(r);width:22px;color:var(--mut);font-variant-numeric:tabular-nums}"
                + "li b{color:var(--acc);font-variant-numeric:tabular-nums}.head{width:24px;height:24px;border-radius:4px;image-rendering:pixelated}"
                + ".mut{color:var(--mut)}.center{text-align:center}a{color:var(--acc)}"
                + ".search{display:flex;gap:8px;max-width:420px;margin:8px auto}.search input{flex:1;padding:10px 12px;border-radius:10px;border:1px solid var(--line);background:var(--card);color:var(--txt);font:inherit}"
                + ".search button{padding:10px 16px;border-radius:10px;border:0;background:var(--acc);color:#2a1d16;font-weight:700;cursor:pointer}"
                + ".profile{display:flex;gap:20px;align-items:center;margin-bottom:14px}.profile .body{height:120px;image-rendering:pixelated}.profile h2{font-size:26px;color:var(--txt)}"
                + ".pill{display:inline-block;padding:3px 10px;border-radius:99px;background:var(--line);font-size:14px}.pill.gold{background:#5a4314;color:#ffd166}"
                + ".stats{grid-template-columns:repeat(auto-fill,minmax(160px,1fr))}.stat small{display:block;color:var(--mut)}.stat b{font-size:22px}"
                + "</style></head><body><header><h1>🍪 <span>Cookies</span> Statistiken</h1><p class='mut'>" + server + "</p></header><main>" + body + "</main></body></html>";
    }
}
