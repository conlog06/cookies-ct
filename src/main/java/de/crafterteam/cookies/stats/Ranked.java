package de.crafterteam.cookies.stats;

import de.crafterteam.cookies.CookiesPlugin;
import de.crafterteam.cookies.util.Msg;
import net.kyori.adventure.title.Title;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

import java.time.Duration;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Ranked: Elo pro Spieler (Start 1000), Ränge Bronze → Champion, monatliche Saisons.
 * Saisonwechsel wird pro Spieler beim nächsten Kontakt abgerechnet (Belohnung nach Saison-Höchstwert, weicher Reset).
 */
public final class Ranked {

    public enum Tier {
        BRONZE("Bronze", "#CD7F32", 0), SILBER("Silber", "#C0C0C0", 900), GOLD("Gold", "#FFD166", 1100),
        PLATIN("Platin", "#7DD3FC", 1250), DIAMANT("Diamant", "#60A5FA", 1400), MEISTER("Meister", "#C084FC", 1600),
        CHAMPION("Champion", "#F87171", 1800);

        public final String name, hex;
        public final int min;

        Tier(String name, String hex, int min) {
            this.name = name;
            this.hex = hex;
            this.min = min;
        }

        public String colored() {
            return "<color:" + hex + "><bold>" + name + "</bold></color>";
        }
    }

    public static final int START = 1000;

    private final CookiesPlugin plugin;

    public Ranked(CookiesPlugin plugin) {
        this.plugin = plugin;
    }

    public static Tier tier(int elo) {
        Tier t = Tier.BRONZE;
        for (Tier x : Tier.values()) if (elo >= x.min) t = x;
        return t;
    }

    public static int season() {
        YearMonth ym = YearMonth.now();
        return ym.getYear() * 100 + ym.getMonthValue();
    }

    public static String seasonName(int id) {
        String[] m = {"Januar", "Februar", "März", "April", "Mai", "Juni", "Juli", "August", "September", "Oktober", "November", "Dezember"};
        int month = id % 100;
        return month >= 1 && month <= 12 ? m[month - 1] + " " + id / 100 : String.valueOf(id);
    }

    public static long daysLeft() {
        return ChronoUnit.DAYS.between(LocalDate.now(), YearMonth.now().atEndOfMonth()) + 1;
    }

    public int elo(UUID id) {
        return elo(id, "elo");
    }

    /** key: "elo" (Teams) oder "duel_elo" (Keks-Duell). */
    public int elo(UUID id, String key) {
        Stats.Entry e = plugin.stats().get(id);
        int v = e == null ? 0 : e.get(key);
        return v <= 0 ? START : v;
    }

    /** Saisonwechsel abrechnen (idempotent). */
    public void check(Player p) {
        if (!plugin.getConfig().getBoolean("ranked.enabled", true)) return;
        int now = season();
        Stats.Entry e = plugin.stats().get(p.getUniqueId());
        int last = e == null ? 0 : e.get("season");
        if (last == now) return;
        int elo = e == null ? 0 : e.get("elo");
        plugin.stats().set(p.getUniqueId(), p.getName(), "season", now);
        if (last == 0 || elo <= 0) {
            plugin.stats().set(p.getUniqueId(), p.getName(), "season_peak", elo(p.getUniqueId()));
            return;
        }
        int peak = Math.max(elo, e.get("season_peak"));
        Tier tier = tier(peak);
        int coins = plugin.getConfig().getInt("ranked.season-rewards." + tier.name().toLowerCase(), 0);
        int next = (int) Math.round(START + (elo - START) * plugin.getConfig().getDouble("ranked.reset-factor", 0.5));
        plugin.stats().set(p.getUniqueId(), p.getName(), "season_last", last);
        plugin.stats().set(p.getUniqueId(), p.getName(), "season_last_peak", peak);
        plugin.stats().set(p.getUniqueId(), p.getName(), "elo", next);
        plugin.stats().set(p.getUniqueId(), p.getName(), "season_peak", next);
        int duel = e.get("duel_elo");
        if (duel > 0) plugin.stats().set(p.getUniqueId(), p.getName(), "duel_elo",
                (int) Math.round(START + (duel - START) * plugin.getConfig().getDouble("ranked.reset-factor", 0.5)));
        if (coins > 0) plugin.coins().give(p, coins);
        Msg.send(p, "<acc><bold>Saison " + seasonName(last) + " vorbei!</bold> <mut>Höchster Rang: " + tier.colored()
                + " <dim>(" + peak + ")" + (coins > 0 ? " <ok>+" + coins + " Coins" : ""));
        p.showTitle(Title.title(Msg.mm("<acc><bold>Neue Saison!"), Msg.mm("<mut>Letzte Saison: " + tier.colored()),
                Title.Times.times(Duration.ofMillis(300), Duration.ofSeconds(3), Duration.ofMillis(600))));
        p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.8f, 1f);
    }

    /**
     * Elo nach einer Runde. placement: Teams in Reihenfolge (Platz 1 zuerst), jedes als Liste von Spielern.
     * Jedes Team spielt "gegen" jedes andere (besser platziert = gewonnen). Rückgabe: Elo-Änderung je Spieler.
     */
    public Map<UUID, Integer> apply(List<List<Player>> placement) {
        return apply(placement, "elo");
    }

    public Map<UUID, Integer> apply(List<List<Player>> placement, String key) {
        boolean main = key.equals("elo");
        Map<UUID, Integer> out = new HashMap<>();
        List<List<Player>> teams = new ArrayList<>();
        for (List<Player> t : placement) if (!t.isEmpty()) teams.add(t);
        int n = teams.size();
        if (n < 2 || !plugin.getConfig().getBoolean("ranked.enabled", true)) return out;
        double[] avg = new double[n];
        for (int i = 0; i < n; i++) {
            double s = 0;
            for (Player p : teams.get(i)) {
                check(p);
                s += elo(p.getUniqueId(), key);
            }
            avg[i] = s / teams.get(i).size();
        }
        double k = plugin.getConfig().getDouble("ranked.k-factor", 32);
        double[] delta = new double[n];
        for (int i = 0; i < n; i++)
            for (int j = i + 1; j < n; j++) {
                double ei = 1 / (1 + Math.pow(10, (avg[j] - avg[i]) / 400));
                double d = k * (1 - ei) / (n - 1);
                delta[i] += d;
                delta[j] -= d;
            }
        for (int i = 0; i < n; i++) {
            int d = (int) Math.round(delta[i]);
            for (Player p : teams.get(i)) {
                int next = Math.max(100, elo(p.getUniqueId(), key) + d);
                Tier before = tier(elo(p.getUniqueId(), key));
                plugin.stats().set(p.getUniqueId(), p.getName(), key, next);
                Stats.Entry e = plugin.stats().get(p.getUniqueId());
                if (main && next > (e == null ? 0 : e.get("season_peak"))) plugin.stats().set(p.getUniqueId(), p.getName(), "season_peak", next);
                out.put(p.getUniqueId(), d);
                Tier after = tier(next);
                if (after.ordinal() > before.ordinal())
                    Msg.send(p, "<acc><bold>Aufstieg!</bold> <mut>Neuer " + (main ? "" : "Duell-") + "Rang: " + after.colored());
            }
        }
        return out;
    }

    /** Top n der aktuellen Saison. */
    public List<Stats.Entry> top(int n) {
        return top(n, "elo");
    }

    public List<Stats.Entry> top(int n, String key) {
        int now = season();
        List<Stats.Entry> l = new ArrayList<>(plugin.stats().top(key, 500));
        l.removeIf(e -> e.get("season") != now);
        return l.subList(0, Math.min(n, l.size()));
    }
}
