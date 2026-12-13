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
    private volatile boolean enabled, partyTable, coinsTable;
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
                + (props == null || props.isBlank() ? "" : "?" + props);
        user = m.getString("user", "root");
        password = m.getString("password", "");
        try {
            Class.forName("com.mysql.cj.jdbc.Driver");
        } catch (ClassNotFoundException ignored) {
        }
        run(con -> {
            partyTable = exists(con, "ls_party_members");
            coinsTable = exists(con, "ls_players");
            plugin.getLogger().info("LobbySystem-Datenbank verbunden (Party-Teams: " + partyTable + ", gemeinsame Coins: " + coinsTable + ").");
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

    /** Party-IDs der Spieler mit einer Abfrage neu laden. */
    public void refreshParties(Collection<UUID> ids) {
        if (!enabled || !partyTable || ids.isEmpty()) return;
        List<UUID> list = new ArrayList<>(ids);
        run(con -> {
            Map<UUID, String> found = new HashMap<>();
            String in = String.join(",", Collections.nCopies(list.size(), "?"));
            try (PreparedStatement ps = con.prepareStatement("select uuid, party_id from ls_party_members where uuid in (" + in + ")")) {
                for (int i = 0; i < list.size(); i++) ps.setString(i + 1, list.get(i).toString());
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) found.put(UUID.fromString(rs.getString(1)), rs.getString(2));
                }
            }
            for (UUID u : list) {
                String p = found.get(u);
                if (p == null) parties.remove(u);
                else parties.put(u, p);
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
            } catch (SQLException e) {
                plugin.getLogger().warning("LobbySystem-Datenbank: " + e.getMessage());
                if (onError != null && plugin.isEnabled()) onError.run();
            }
        });
    }

    private Connection conn() throws SQLException {
        if (connection == null || connection.isClosed() || !connection.isValid(2)) connection = DriverManager.getConnection(url, user, password);
        return connection;
    }

    private static boolean exists(Connection con, String table) throws SQLException {
        try (ResultSet rs = con.getMetaData().getTables(con.getCatalog(), null, table, null)) {
            return rs.next();
        }
    }
}
