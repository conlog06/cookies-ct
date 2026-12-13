package de.crafterteam.cookies.net;

import de.crafterteam.cookies.CookiesPlugin;
import de.crafterteam.cookies.game.Game;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.lang.reflect.Method;
import java.util.UUID;

/**
 * Optionale Anbindung an das LobbySystem (läuft auf diesem Server im Modus "game").
 * Ohne LobbySystem passiert nichts. Mit LobbySystem:
 * <ul>
 *   <li>Navigator/NPC in der Lobby zeigen "Wartet auf Spieler" bzw. "Läuft" (Server-Status)</li>
 *   <li>Siege, Kills, Tode und Runden landen in ls_game_stats (game "cookies") → Profil & Bestenlisten</li>
 *   <li>Cookies-Level im Lobby-Profil, Lobby-XP und Coins für Runden/Siege</li>
 * </ul>
 * Per Reflection angebunden, damit Cookies auch ohne LobbySystem baut und läuft.
 */
public final class LobbyBridge {

    private final CookiesPlugin plugin;
    private Object game;   // de.crafterteam.lobbysystem.api.GameAPI
    private Object coins;  // de.crafterteam.lobbysystem.api.CoinAPI
    private Method setState, addStats, setLevel, addXp, addCoins;
    private String lastState;

    public LobbyBridge(CookiesPlugin plugin) {
        this.plugin = plugin;
    }

    public boolean active() {
        return game != null;
    }

    /** Vergibt das LobbySystem selbst Coins (CoinAPI)? */
    public boolean coinsActive() {
        return coins != null && addCoins != null;
    }

    /** Beim Start (verzögert, damit LobbySystem schon geladen ist). */
    public void init() {
        if (!plugin.getConfig().getBoolean("lobbysystem.enabled", true)) return;
        if (Bukkit.getPluginManager().getPlugin("LobbySystem") == null) return;
        try {
            Class<?> api = Class.forName("de.crafterteam.lobbysystem.api.LobbySystemAPI");
            game = api.getMethod("game").invoke(null);
            if (game == null) return;
            Class<?> g = Class.forName("de.crafterteam.lobbysystem.api.GameAPI");
            g.getMethod("setGame", String.class).invoke(game, plugin.getConfig().getString("lobbysystem.game-id", "cookies"));
            setState = g.getMethod("setState", String.class);
            addStats = g.getMethod("addStats", UUID.class, String.class, int.class, int.class, int.class, int.class);
            setLevel = g.getMethod("setLevel", UUID.class, String.class, int.class);
            addXp = g.getMethod("addXp", UUID.class, long.class);
            try {
                coins = api.getMethod("coins").invoke(null);
                if (coins != null)
                    addCoins = Class.forName("de.crafterteam.lobbysystem.api.CoinAPI").getMethod("addCoins", UUID.class, long.class, String.class);
            } catch (ReflectiveOperationException ignored) {
                coins = null;
            }
            Bukkit.getScheduler().runTaskTimer(plugin, this::updateState, 20L, 40L);
            plugin.getLogger().info("LobbySystem gefunden – Status, Stats, Level & Coins werden an die Lobby gemeldet.");
        } catch (ReflectiveOperationException | LinkageError e) {
            game = null;
            plugin.getLogger().warning("LobbySystem gefunden, aber die GameAPI passt nicht: " + e);
        }
    }

    /** WAITING, solange eine Runde Spieler aufnimmt (Wartelobby/Countdown), sonst INGAME. */
    private void updateState() {
        Game g = plugin.games().current();
        String state = g != null && (g.state() == Game.State.WAITING || g.state() == Game.State.COUNTDOWN) ? "WAITING" : "INGAME";
        if (state.equals(lastState)) return;
        lastState = state;
        call(setState, game, state);
    }

    /** Aus Stats.add: relevante Werte weiterreichen. */
    public void stat(UUID id, String name, String key, int amount) {
        if (game == null || amount == 0) return;
        switch (key) {
            case "wins" -> {
                call(addStats, game, id, name, amount, 0, 0, 0);
                coins(id, plugin.getConfig().getLong("lobbysystem.coins.win", 50) * amount, "cookies_win");
            }
            case "kills" -> {
                call(addStats, game, id, name, 0, amount, 0, 0);
                coins(id, plugin.getConfig().getLong("lobbysystem.coins.kill", 2) * amount, "cookies_kill");
            }
            case "deaths" -> call(addStats, game, id, name, 0, 0, amount, 0);
            case "games" -> {
                call(addStats, game, id, name, 0, 0, 0, amount);
                coins(id, plugin.getConfig().getLong("lobbysystem.coins.game", 10) * amount, "cookies_game");
            }
            case "xp" -> {
                long lobbyXp = Math.round(amount * plugin.getConfig().getDouble("lobbysystem.xp-factor", 0.5));
                if (lobbyXp > 0) call(addXp, game, id, lobbyXp);
                Player p = Bukkit.getPlayer(id);
                if (p != null) call(setLevel, game, id, name, plugin.levels().level(p));
            }
            default -> {
            }
        }
    }

    private void coins(UUID id, long amount, String reason) {
        if (coins != null && amount > 0) call(addCoins, coins, id, amount, reason);
    }

    private void call(Method m, Object target, Object... args) {
        if (m == null || target == null) return;
        try {
            m.invoke(target, args);
        } catch (ReflectiveOperationException | RuntimeException e) {
            plugin.getLogger().fine("LobbySystem-Aufruf fehlgeschlagen: " + e);
        }
    }
}
