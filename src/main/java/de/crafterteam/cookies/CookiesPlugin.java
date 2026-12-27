package de.crafterteam.cookies;

import de.crafterteam.cookies.game.GameListener;
import de.crafterteam.cookies.game.GameManager;
import de.crafterteam.cookies.stats.Stats;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.Locale;

public final class CookiesPlugin extends JavaPlugin implements Listener {

    private GameManager games;
    private Stats stats;
    private de.crafterteam.cookies.stats.Levels levels;
    private final de.crafterteam.cookies.net.LobbyDb lobbyDb = new de.crafterteam.cookies.net.LobbyDb(this);
    private de.crafterteam.cookies.stats.Coins coins;
    private de.crafterteam.cookies.stats.Ranked ranked;
    private de.crafterteam.cookies.net.ResourcePack resourcePack;
    private final de.crafterteam.cookies.net.LobbyBridge lobbyBridge = new de.crafterteam.cookies.net.LobbyBridge(this);
    private de.crafterteam.cookies.stats.Quests quests;
    private de.crafterteam.cookies.lobby.Holograms holograms;
    private de.crafterteam.cookies.report.Reports reports;
    private de.crafterteam.cookies.editor.MapEditor editor;
    private de.crafterteam.cookies.net.SkinCache skins;
    private de.crafterteam.cookies.stats.Titles titles;
    private de.crafterteam.cookies.stats.Battlepass battlepass;
    private de.crafterteam.cookies.stats.MapRatings ratings;
    private de.crafterteam.cookies.game.Pets pets;
    private de.crafterteam.cookies.web.StatsWeb web;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        addNewMaps();
        getConfig().options().copyDefaults(true);
        saveConfig();
        de.crafterteam.cookies.game.ItemsAccess.init(this);
        stats = new Stats(this);
        stats.load();
        levels = new de.crafterteam.cookies.stats.Levels(this);
        coins = new de.crafterteam.cookies.stats.Coins(this);
        ranked = new de.crafterteam.cookies.stats.Ranked(this);
        quests = new de.crafterteam.cookies.stats.Quests(this);
        titles = new de.crafterteam.cookies.stats.Titles(this);
        battlepass = new de.crafterteam.cookies.stats.Battlepass(this);
        ratings = new de.crafterteam.cookies.stats.MapRatings(this);
        de.crafterteam.cookies.util.Sfx.init(this);
        // gemeinsamer Server: MySQL-Zugangsdaten aus der Turnier-Config übernehmen. Nur im Speicher – nach dem Verbinden
        // wieder zurück, damit sie nicht beim nächsten saveConfig() in der eigenen config.yml landen
        java.util.Map<String, Object> own = new java.util.HashMap<>();
        for (String k : List.of("enabled", "host", "port", "database", "user", "password")) own.put(k, getConfig().get("lobbysystem.mysql." + k));
        if (de.crafterteam.cookies.util.TurnierHook.mysql(getConfig(), "lobbysystem.mysql")) getConfig().set("lobbysystem.mysql.enabled", true);
        lobbyDb.start();
        own.forEach((k, v) -> getConfig().set("lobbysystem.mysql." + k, v));
        resourcePack = new de.crafterteam.cookies.net.ResourcePack(this);
        resourcePack.start();
        getServer().getPluginManager().registerEvents(resourcePack, this);
        holograms = new de.crafterteam.cookies.lobby.Holograms(this);
        getServer().getPluginManager().registerEvents(holograms, this);
        holograms.start();
        reports = new de.crafterteam.cookies.report.Reports(this);
        reports.start();
        skins = new de.crafterteam.cookies.net.SkinCache(this);
        skins.start();
        editor = new de.crafterteam.cookies.editor.MapEditor(this);
        getServer().getPluginManager().registerEvents(editor, this);
        // Party-Zugehörigkeit der Wartenden regelmäßig auffrischen
        Bukkit.getScheduler().runTaskTimer(this, () -> {
            java.util.List<java.util.UUID> ids = new java.util.ArrayList<>();
            for (de.crafterteam.cookies.game.Game g : games == null ? java.util.List.<de.crafterteam.cookies.game.Game>of() : games.all())
                if (g.state() == de.crafterteam.cookies.game.Game.State.WAITING || g.state() == de.crafterteam.cookies.game.Game.State.COUNTDOWN)
                    for (Player p : g.players()) ids.add(p.getUniqueId());
            lobbyDb.refreshParties(ids);
        }, 100L, 100L);
        games = new GameManager(this);
        games.cleanupLeftovers();
        getServer().getPluginManager().registerEvents(new GameListener(this), this);
        getServer().getPluginManager().registerEvents(this, this);
        getServer().getMessenger().registerOutgoingPluginChannel(this, "BungeeCord");
        Bukkit.getScheduler().runTaskTimer(this, stats::save, 20L * 300, 20L * 300);
        pets = new de.crafterteam.cookies.game.Pets(this);
        pets.start();
        web = new de.crafterteam.cookies.web.StatsWeb(this);
        web.start();
        Bukkit.getScheduler().runTaskTimer(this, this::announceSeason, 20L * 60, 20L * 3600);

        CookiesCommand cmd = new CookiesCommand(this);
        getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, e -> {
            e.registrar().register("cookies", "Cookies – Kekse sammeln, Cube füllen", List.of("keks", "kekse", "ck"), cmd);
            // Kurzbefehle wie /join oder /leave nur auf einem eigenen Cookies-Server
            if (getConfig().getBoolean("shortcuts.enabled", true) && !de.crafterteam.cookies.util.TurnierHook.shared()) {
                for (String s : getConfig().getStringList("shortcuts.commands")) {
                    String n = s.toLowerCase(Locale.ROOT).trim();
                    if (n.isEmpty() || n.equals("cookies")) continue;
                    try {
                        e.registrar().register(n, "Cookies: /cookies " + n, cmd.shortcut(n));
                    } catch (RuntimeException ex) {
                        getLogger().warning("Kurzbefehl /" + n + " nicht registriert: " + ex.getMessage());
                    }
                }
            }
        });
        // Erste Runde vorbereiten, damit der erste Spieler nicht warten muss
        Bukkit.getScheduler().runTaskLater(this, () -> games.lobby(), 40L);
        // LobbySystem (Modus "game") anbinden, sobald alle Plugins geladen sind
        Bukkit.getScheduler().runTask(this, lobbyBridge::init);
        getLogger().info("Cookies aktiv – " + games.variants().size() + " Map-Varianten.");
    }

    /** Einmalig: Spielmodi, die in einer älteren config.yml noch fehlen (Rush, Königreich), in die Map-Liste aufnehmen. */
    private void addNewMaps() {
        if (getConfig().contains("maps-version", true)) return;
        org.bukkit.configuration.Configuration defaults = getConfig().getDefaults();
        if (defaults != null && getConfig().contains("maps", true)) {
            List<java.util.Map<?, ?>> maps = new java.util.ArrayList<>(getConfig().getMapList("maps"));
            java.util.Set<String> modes = new java.util.HashSet<>();
            for (java.util.Map<?, ?> m : maps) modes.add(String.valueOf(m.get("mode")).toLowerCase(Locale.ROOT));
            int before = maps.size();
            for (java.util.Map<?, ?> m : defaults.getMapList("maps"))
                if (m.get("mode") != null && !modes.contains(String.valueOf(m.get("mode")).toLowerCase(Locale.ROOT))) maps.add(m);
            if (maps.size() > before) {
                getConfig().set("maps", maps);
                getLogger().info((maps.size() - before) + " neue Map(s) in die config.yml übernommen.");
            }
        }
        getConfig().set("maps-version", 1);
    }

    @Override
    public void onDisable() {
        if (editor != null) editor.shutdown();
        if (pets != null) pets.stop();
        if (web != null) web.stop();
        if (holograms != null) holograms.stop();
        if (games != null) games.shutdownAll();
        if (stats != null) stats.save();
        lobbyDb.stop();
        if (resourcePack != null) resourcePack.stop();
    }

    public GameManager games() { return games; }
    public Stats stats() { return stats; }
    public de.crafterteam.cookies.stats.Levels levels() { return levels; }
    public de.crafterteam.cookies.net.LobbyDb lobbyDb() { return lobbyDb; }
    public de.crafterteam.cookies.stats.Coins coins() { return coins; }
    public de.crafterteam.cookies.stats.Ranked ranked() { return ranked; }
    public de.crafterteam.cookies.net.ResourcePack resourcePack() { return resourcePack; }
    public de.crafterteam.cookies.net.LobbyBridge lobbyBridge() { return lobbyBridge; }
    public de.crafterteam.cookies.stats.Quests quests() { return quests; }
    public de.crafterteam.cookies.lobby.Holograms holograms() { return holograms; }
    public de.crafterteam.cookies.report.Reports reports() { return reports; }
    public de.crafterteam.cookies.editor.MapEditor editor() { return editor; }
    public de.crafterteam.cookies.net.SkinCache skins() { return skins; }
    public de.crafterteam.cookies.stats.Titles titles() { return titles; }
    public de.crafterteam.cookies.stats.Battlepass battlepass() { return battlepass; }
    public de.crafterteam.cookies.stats.MapRatings ratings() { return ratings; }
    public de.crafterteam.cookies.game.Pets pets() { return pets; }

    /** Saisonwechsel: Top 3 der alten Saison einmalig an Discord. */
    private void announceSeason() {
        java.io.File f = new java.io.File(getDataFolder(), "data.yml");
        org.bukkit.configuration.file.YamlConfiguration y = org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(f);
        int now = de.crafterteam.cookies.stats.Ranked.season();
        int done = y.getInt("discord-season", 0);
        if (done == now) return;
        y.set("discord-season", now);
        try {
            y.save(f);
        } catch (java.io.IOException ignored) {
        }
        if (done == 0) return;   // erster Start: nichts nachträglich melden
        java.util.List<String[]> rows = new java.util.ArrayList<>();
        for (de.crafterteam.cookies.stats.Stats.Entry e : stats.snapshot()) {
            int peak = e.get("season") == done ? Math.max(e.get("season_peak"), e.get("elo")) : e.get("season_last") == done ? e.get("season_last_peak") : 0;
            if (peak > 0) rows.add(new String[]{e.name(), String.valueOf(peak)});
        }
        rows.sort((a, b) -> Integer.compare(Integer.parseInt(b[1]), Integer.parseInt(a[1])));
        StringBuilder top = new StringBuilder();
        String[] medal = {"🥇", "🥈", "🥉"};
        for (int i = 0; i < Math.min(3, rows.size()); i++)
            top.append(medal[i]).append(' ').append(rows.get(i)[0]).append(" – ").append(rows.get(i)[1]).append(" Elo (")
                    .append(de.crafterteam.cookies.stats.Ranked.tier(Integer.parseInt(rows.get(i)[1])).name()).append(")\n");
        de.crafterteam.cookies.util.Discord.send(this, "seasons", "🏆 Saison " + de.crafterteam.cookies.stats.Ranked.seasonName(done) + " ist vorbei!",
                rows.isEmpty() ? "Keine Ranked-Runden." : top.toString(), 0xFFD166, java.util.List.of());
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (p.isOnline()) battlepass.claim(p);   // z. B. Premium nachträglich bekommen
        }, 40L);
        // Gemeinsamer Server mit dem Turnier-Plugin: Spieler nicht übernehmen, Pack erst beim Beitritt senden
        boolean shared = de.crafterteam.cookies.util.TurnierHook.shared();
        if (!shared) resourcePack.send(p);
        if (shared || !getConfig().getBoolean("auto-join", true)) {
            Bukkit.getScheduler().runTaskLater(this, () -> {
                if (p.isOnline() && games.get(p) == null) games.tryRejoin(p);
            }, 5L);
            return;
        }
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (!p.isOnline() || games.get(p) != null) return;
            if (games.tryRejoin(p)) return;   // zurück in die alte Runde
            games.join(p);
        }, 5L);
    }

    /** Ort nach dem Verlassen (config: lobby) oder null = vorheriger Ort. */
    public Location lobby() {
        String s = getConfig().getString("lobby", "");
        if (s == null || s.isBlank()) return null;
        String[] p = s.split(";");
        if (p.length < 4) return null;
        World w = Bukkit.getWorld(p[0]);
        if (w == null) return null;
        try {
            return new Location(w, Double.parseDouble(p[1]), Double.parseDouble(p[2]), Double.parseDouble(p[3]),
                    p.length > 4 ? Float.parseFloat(p[4]) : 0f, p.length > 5 ? Float.parseFloat(p[5]) : 0f);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    public void setLobby(Location l) {
        getConfig().set("lobby", String.format(Locale.ROOT, "%s;%.2f;%.2f;%.2f;%.1f;%.1f",
                l.getWorld().getName(), l.getX(), l.getY(), l.getZ(), l.getYaw(), l.getPitch()));
        saveConfig();
    }

    /** Optional: BungeeCord/Velocity – nach dem Verlassen auf den Lobby-Server. */
    public void sendToLobbyServer(Player p) {
        if (de.crafterteam.cookies.util.TurnierHook.shared()) {   // gemeinsamer Server: zurück in die Turnier-Lobby
            de.crafterteam.cookies.util.TurnierHook.toLobby(p);
            return;
        }
        String server = getConfig().getString("lobby-server", "");
        if (server == null || server.isBlank()) return;
        try (ByteArrayOutputStream b = new ByteArrayOutputStream(); DataOutputStream out = new DataOutputStream(b)) {
            out.writeUTF("Connect");
            out.writeUTF(server);
            p.sendPluginMessage(this, "BungeeCord", b.toByteArray());
        } catch (IOException ignored) {
        }
    }
}
