package de.crafterteam.cookies.stats;

import de.crafterteam.cookies.CookiesPlugin;
import org.bukkit.entity.Player;

import java.util.function.Consumer;

/**
 * Coins für den Kosmetik-Shop & Saison-Belohnungen.
 * Mit LobbySystem-Datenbank: das gemeinsame Lobby-Guthaben. Sonst eigene Cookies-Coins (stats "coins").
 */
public final class Coins {

    private final CookiesPlugin plugin;

    public Coins(CookiesPlugin plugin) {
        this.plugin = plugin;
    }

    public boolean shared() {
        return plugin.lobbyDb().coinsAvailable();
    }

    public void balance(Player p, Consumer<Long> done) {
        if (shared()) plugin.lobbyDb().balance(p.getUniqueId(), done);
        else {
            Stats.Entry e = plugin.stats().get(p.getUniqueId());
            done.accept((long) (e == null ? 0 : e.get("coins")));
        }
    }

    public void spend(Player p, long amount, Consumer<Boolean> done) {
        if (shared()) {
            plugin.lobbyDb().spend(p.getUniqueId(), amount, done);
            return;
        }
        Stats.Entry e = plugin.stats().get(p.getUniqueId());
        if (e == null || e.get("coins") < amount) {
            done.accept(false);
            return;
        }
        plugin.stats().add(p.getUniqueId(), p.getName(), "coins", (int) -amount);
        done.accept(true);
    }

    /** Belohnung (z. B. Saison). */
    public void give(Player p, long amount) {
        if (amount <= 0) return;
        if (shared()) plugin.lobbyDb().add(p.getUniqueId(), amount);
        else plugin.stats().add(p.getUniqueId(), p.getName(), "coins", (int) amount);
    }

    /** Coins fürs Spielen – nicht doppelt, wenn das LobbySystem (API) schon ins selbe Guthaben bucht. */
    public void earn(Player p, long amount) {
        if (shared() && plugin.lobbyBridge().coinsActive()) return;
        give(p, Math.round(amount * de.crafterteam.cookies.util.Weekend.coins(plugin.getConfig())));
    }
}
