package de.crafterteam.cookies.net;

import de.crafterteam.cookies.CookiesPlugin;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * Optional: direkte MySQL-Verbindung zur LobbySystem-Datenbank.
 * Liefert Party-Zugehörigkeit (ls_party_members, vom BungeeSystem) und das gemeinsame Coin-Guthaben (ls_players.coins).
 */
public final class LobbyDb {

    private final CookiesPlugin plugin;
    private final ExecutorService db = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "Cookies-LobbyDB");
        t.setDaemon(true);
        return t;
    });
    private final Map<UUID, String> parties = new ConcurrentHashMap<>();
    private final Map<UUID, Clan> clans = new ConcurrentHashMap<>();
    private volatile boolean enabled, partyTable, coinsTable, clanTable;
    private volatile List<ClanStat> clanTop = List.of();

    /** Clan aus dem BungeeSystem (ls_clans). */
    public record Clan(String id, String name, String tag) {}

    /** Clan-Kriegs-Wertung (ck_clan_stats). */
    public record ClanStat(String id, String name, String tag, int elo, int wins, int games) {}
    private String url, user, password;
    private Connection connection;

    public LobbyDb(CookiesPlugin plugin) {
        this.plugin = plugin;
    }

    public void start() {
        ConfigurationSection m = plugin.getConfig().getConfigurationSection("lobbysystem.mysql");
        enabled = m != null && m.getBoolean("enabled", false);
        if (!enabled) return;
        String props = m.getString("properties", "useSSL=false&allowPublicKeyRetrieval=true&characterEncoding=utf8");
        url = "jdbc:mysql://" + m.getString("host", "localhost") + ":" + m.getInt("port", 3306) + "/" + m.getString("database", "lobby")
                + (props == null || props.isBlank() ? "?connectTimeout=5000" : "?" + props + (props.contains("connectTimeout") ? "" : "&connectTimeout=5000"));
        user = m.getString("user", "root");
        password = m.getString("password", "");
        try {
            Class.forName("com.mysql.cj.jdbc.Driver");
        } catch (ClassNotFoundException ignored) {
        }
        run(con -> {
            partyTable = exists(con, "ls_party_members");
            coinsTable = exists(con, "ls_players");
            clanTable = exists(con, "ls_clan_members") && exists(con, "ls_clans");
            try (java.sql.Statement st = con.createStatement()) {
                st.executeUpdate("create table if not exists ck_clan_stats (clan_id varchar(36) not null primary key, name varchar(32) not null, "
                        + "tag varchar(8) not null, elo int not null default 1000, wins int not null default 0, games int not null default 0)");
            }
            plugin.getLogger().info("LobbySystem-Datenbank verbunden (Party-Teams: " + partyTable + ", gemeinsame Coins: " + coinsTable
                    + ", Clans: " + clanTable + ").");
            loadClanTop(con);
        });
    }

    public void stop() {
        db.shutdown();
    }

    public boolean coinsAvailable() {
        return enabled && coinsTable;
    }

    public String party(UUID id) {
        return parties.get(id);
    }

    public boolean clansAvailable() {
        return enabled && clanTable;
    }

    public Clan clan(UUID id) {
        return clans.get(id);
    }

    /** Zwischengespeicherte Clan-Bestenliste (alle 60 s neu). */
    public List<ClanStat> clanTop() {
        return clanTop;
    }

    public void refreshClanTop() {
        run(this::loadClanTop);
    }

    private void loadClanTop(Connection con) throws SQLException {
        List<ClanStat> l = new ArrayList<>();
        try (PreparedStatement ps = con.prepareStatement("select clan_id, name, tag, elo, wins, games from ck_clan_stats where games > 0 order by elo desc limit 10");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) l.add(new ClanStat(rs.getString(1), rs.getString(2), rs.getString(3), rs.getInt(4), rs.getInt(5), rs.getInt(6)));
        }
        clanTop = List.copyOf(l);
    }

    /**
     * Clan-Krieg abrechnen: Clans in Platzierungs-Reihenfolge (Platz 1 zuerst). Elo wie beim Ranked (jeder gegen jeden).
     * done bekommt (auf dem Hauptthread) die Elo-Änderung je Clan-ID.
     */
    public void clanResult(List<Clan> placement, double k, Consumer<Map<String, Integer>> done) {
        if (!clansAvailable() || placement.size() < 2) return;
        List<Clan> list = new ArrayList<>(placement);
        run(con -> {
            int n = list.size();
            double[] elo = new double[n];
            for (int i = 0; i < n; i++) {
                elo[i] = 1000;
                try (PreparedStatement ps = con.prepareStatement("select elo from ck_clan_stats where clan_id = ?")) {
                    ps.setString(1, list.get(i).id());
                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next()) elo[i] = rs.getInt(1);
                    }
                }
            }
            double[] delta = new double[n];
            for (int i = 0; i < n; i++)
                for (int j = i + 1; j < n; j++) {
                    double ei = 1 / (1 + Math.pow(10, (elo[j] - elo[i]) / 400));
                    double d = k * (1 - ei) / (n - 1);
                    delta[i] += d;
                    delta[j] -= d;
                }
            Map<String, Integer> out = new HashMap<>();
            for (int i = 0; i < n; i++) {
                Clan c = list.get(i);
                int d = (int) Math.round(delta[i]);
                int next = (int) Math.max(100, Math.round(elo[i]) + d);
                try (PreparedStatement ps = con.prepareStatement("insert into ck_clan_stats (clan_id, name, tag, elo, wins, games) values (?, ?, ?, ?, ?, 1) "
                        + "on duplicate key update name = values(name), tag = values(tag), elo = values(elo), wins = wins + values(wins), games = games + 1")) {
                    ps.setString(1, c.id());
                    ps.setString(2, c.name());
                    ps.setString(3, c.tag());
                    ps.setInt(4, next);
                    ps.setInt(5, i == 0 ? 1 : 0);
                    ps.executeUpdate();
                }
                out.put(c.id(), d);
            }
            loadClanTop(con);
            Bukkit.getScheduler().runTask(plugin, () -> done.accept(out));
        });
    }

    /** Party-IDs der Spieler mit einer Abfrage neu laden. */
    public void refreshParties(Collection<UUID> ids) {
        if (!enabled || (!partyTable && !clanTable) || ids.isEmpty()) return;
        List<UUID> list = new ArrayList<>(ids);
        run(con -> {
            Map<UUID, String> found = new HashMap<>();
            String in = String.join(",", Collections.nCopies(list.size(), "?"));
            if (partyTable) {
                try (PreparedStatement ps = con.prepareStatement("select uuid, party_id from ls_party_members where uuid in (" + in + ")")) {
                    for (int i = 0; i < list.size(); i++) ps.setString(i + 1, list.get(i).toString());
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) found.put(UUID.fromString(rs.getString(1)), rs.getString(2));
                    }
                }
            }
            for (UUID u : list) {
                String p = found.get(u);
                if (p == null) parties.remove(u);
                else parties.put(u, p);
            }
            if (!clanTable) return;
            Map<UUID, Clan> cl = new HashMap<>();
            try (PreparedStatement ps = con.prepareStatement("select m.uuid, c.id, c.name, c.tag from ls_clan_members m join ls_clans c on c.id = m.clan_id "
                    + "where m.uuid in (" + in + ")")) {
                for (int i = 0; i < list.size(); i++) ps.setString(i + 1, list.get(i).toString());
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) cl.put(UUID.fromString(rs.getString(1)), new Clan(rs.getString(2), rs.getString(3), rs.getString(4)));
                }
            }
            for (UUID u : list) {
                Clan c = cl.get(u);
                if (c == null) clans.remove(u);
                else clans.put(u, c);
            }
        });
    }

    /** Guthaben lesen; Antwort auf dem Hauptthread (-1 = Fehler). */
    public void balance(UUID id, Consumer<Long> done) {
        run(con -> {
            long v = 0;
            try (PreparedStatement ps = con.prepareStatement("select coins from ls_players where uuid = ?")) {
                ps.setString(1, id.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) v = rs.getLong(1);
                }
            }
            long result = v;
            Bukkit.getScheduler().runTask(plugin, () -> done.accept(result));
        }, () -> Bukkit.getScheduler().runTask(plugin, () -> done.accept(-1L)));
    }

    /** Coins abziehen, nur wenn genug da ist (atomar). */
    public void spend(UUID id, long amount, Consumer<Boolean> done) {
        run(con -> {
            int n;
            try (PreparedStatement ps = con.prepareStatement("update ls_players set coins = coins - ? where uuid = ? and coins >= ?")) {
                ps.setLong(1, amount);
                ps.setString(2, id.toString());
                ps.setLong(3, amount);
                n = ps.executeUpdate();
            }
            boolean ok = n > 0;
            Bukkit.getScheduler().runTask(plugin, () -> done.accept(ok));
        }, () -> Bukkit.getScheduler().runTask(plugin, () -> done.accept(false)));
    }

    public void add(UUID id, long amount) {
        run(con -> {
            try (PreparedStatement ps = con.prepareStatement("update ls_players set coins = coins + ? where uuid = ?")) {
                ps.setLong(1, amount);
                ps.setString(2, id.toString());
                ps.executeUpdate();
            }
        });
    }

    // ── intern ───────────────────────────────────────────────────────

    private interface Task {
        void run(Connection con) throws SQLException;
    }

    private void run(Task task) {
        run(task, null);
    }

    private void run(Task task, Runnable onError) {
        if (!enabled || db.isShutdown()) {
            if (onError != null) onError.run();
            return;
        }
        db.execute(() -> {
            try {
                task.run(conn());
            } catch (SQLException | RuntimeException e) {
                plugin.getLogger().warning("LobbySystem-Datenbank: " + e.getMessage());
                if (onError != null && plugin.isEnabled()) onError.run();
            }
        });
    }

    private Connection conn() throws SQLException {
        if (connection == null || connection.isClosed() || !connection.isValid(2)) {
            if (connection != null) try {
                connection.close();   // kaputte Verbindung freigeben, sonst sammeln sie sich an
            } catch (SQLException ignored) {
            }
            connection = DriverManager.getConnection(url, user, password);
        }
        return connection;
    }

    private static boolean exists(Connection con, String table) throws SQLException {
        try (ResultSet rs = con.getMetaData().getTables(con.getCatalog(), null, table, null)) {
            return rs.next();
        }
    }
}
