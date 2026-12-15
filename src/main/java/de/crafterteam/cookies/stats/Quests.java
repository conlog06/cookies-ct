package de.crafterteam.cookies.stats;

import de.crafterteam.cookies.CookiesPlugin;
import de.crafterteam.cookies.util.Msg;
import de.crafterteam.cookies.util.Sfx;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

/**
 * Tägliche (3) und wöchentliche (2) Quests pro Spieler – feste Auswahl je Tag/Woche, Fortschritt in stats.yml,
 * Belohnung in Coins + XP sofort beim Abschluss.
 */
public final class Quests {

    public enum Type {
        COLLECT("Sammle %d Kekse", Material.COOKIE),
        DELIVER("Gib %d Cube-Blöcke beim Bäcker in Auftrag", Material.BROWN_GLAZED_TERRACOTTA),
        KILLS("Vernasche %d Gegner", Material.IRON_SWORD),
        WIN("Gewinne %d Runde(n)", Material.GOLD_BLOCK),
        PLAY("Spiele %d Runden", Material.CLOCK),
        STEAL("Klaue %d Kekse aus fremden Maschinen", Material.HOPPER),
        SABOTAGE("Baue %d gegnerische Cube-Blöcke ab", Material.IRON_PICKAXE),
        MACHINE("Stelle %d Maschinen auf", Material.BLAST_FURNACE),
        DUEL("Spiele %d Keks-Duelle", Material.GOLDEN_SWORD);

        public final String text;
        public final Material icon;

        Type(String text, Material icon) {
            this.text = text;
            this.icon = icon;
        }
    }

    public record Def(Type type, int goal, int coins, int xp) {
        public String text() {
            return String.format(type.text, goal);
        }
    }

    /** Eine Quest mit Fortschritt (für die GUI). */
    public record Entry(Def def, int progress, boolean done, boolean weekly) {}

    private static final List<Def> DAILY = List.of(
            new Def(Type.COLLECT, 150, 30, 20), new Def(Type.COLLECT, 300, 50, 35),
            new Def(Type.DELIVER, 30, 35, 25), new Def(Type.DELIVER, 60, 55, 40),
            new Def(Type.KILLS, 5, 30, 20), new Def(Type.KILLS, 12, 55, 40),
            new Def(Type.WIN, 1, 40, 30), new Def(Type.WIN, 2, 70, 50),
            new Def(Type.PLAY, 3, 30, 25), new Def(Type.STEAL, 30, 40, 30),
            new Def(Type.SABOTAGE, 10, 40, 30), new Def(Type.MACHINE, 3, 35, 25));

    private static final List<Def> WEEKLY = List.of(
            new Def(Type.COLLECT, 2500, 300, 200), new Def(Type.DELIVER, 400, 300, 200),
            new Def(Type.KILLS, 50, 300, 200), new Def(Type.WIN, 8, 400, 250),
            new Def(Type.PLAY, 20, 250, 180), new Def(Type.SABOTAGE, 80, 300, 200),
            new Def(Type.DUEL, 5, 250, 180), new Def(Type.MACHINE, 25, 250, 180));

    private final CookiesPlugin plugin;

    public Quests(CookiesPlugin plugin) {
        this.plugin = plugin;
    }

    private static long day() {
        return LocalDate.now().toEpochDay();
    }

    private static long week() {
        return Math.floorDiv(day() + 3, 7);   // Woche beginnt Montag
    }

    private static List<Def> pick(List<Def> pool, int n, long seed) {
        Random r = new Random(seed);
        List<Def> out = new ArrayList<>();
        List<Def> rest = new ArrayList<>(pool);
        while (out.size() < n && !rest.isEmpty()) {
            Def d = rest.remove(r.nextInt(rest.size()));
            if (out.stream().noneMatch(o -> o.type() == d.type())) out.add(d);
        }
        return out;
    }

    public static List<Def> daily(UUID id) {
        return pick(DAILY, 3, day() * 1_000_003L + id.hashCode());
    }

    public static List<Def> weekly(UUID id) {
        return pick(WEEKLY, 2, week() * 7_000_009L + id.getLeastSignificantBits());
    }

    private int get(UUID id, String k) {
        Stats.Entry e = plugin.stats().get(id);
        return e == null ? 0 : e.get(k);
    }

    /** Neuer Tag/neue Woche → Fortschritt zurücksetzen. */
    private void roll(Player p) {
        UUID id = p.getUniqueId();
        if (get(id, "qd_day") != (int) day()) {
            plugin.stats().set(id, p.getName(), "qd_day", (int) day());
            for (int i = 0; i < 3; i++) plugin.stats().set(id, p.getName(), "qd_" + i, 0);
            plugin.stats().set(id, p.getName(), "qd_done", 0);
        }
        if (get(id, "qw_week") != (int) week()) {
            plugin.stats().set(id, p.getName(), "qw_week", (int) week());
            for (int i = 0; i < 2; i++) plugin.stats().set(id, p.getName(), "qw_" + i, 0);
            plugin.stats().set(id, p.getName(), "qw_done", 0);
        }
    }

    public List<Entry> list(Player p) {
        roll(p);
        List<Entry> out = new ArrayList<>();
        UUID id = p.getUniqueId();
        List<Def> d = daily(id), w = weekly(id);
        for (int i = 0; i < d.size(); i++) out.add(new Entry(d.get(i), get(id, "qd_" + i), (get(id, "qd_done") & (1 << i)) != 0, false));
        for (int i = 0; i < w.size(); i++) out.add(new Entry(w.get(i), get(id, "qw_" + i), (get(id, "qw_done") & (1 << i)) != 0, true));
        return out;
    }

    /** Fortschritt melden (aus dem Spiel). */
    public void progress(Player p, Type type, int amount) {
        if (amount <= 0 || !plugin.getConfig().getBoolean("quests.enabled", true)) return;
        roll(p);
        UUID id = p.getUniqueId();
        advance(p, daily(id), "qd_", "qd_done", type, amount, false);
        advance(p, weekly(id), "qw_", "qw_done", type, amount, true);
    }

    private void advance(Player p, List<Def> defs, String prefix, String doneKey, Type type, int amount, boolean weekly) {
        UUID id = p.getUniqueId();
        int done = get(id, doneKey);
        for (int i = 0; i < defs.size(); i++) {
            Def d = defs.get(i);
            if (d.type() != type || (done & (1 << i)) != 0) continue;
            int now = Math.min(d.goal(), get(id, prefix + i) + amount);
            plugin.stats().set(id, p.getName(), prefix + i, now);
            if (now >= d.goal()) {
                done |= 1 << i;
                plugin.stats().set(id, p.getName(), doneKey, done);
                plugin.coins().give(p, d.coins());
                plugin.levels().xp(p, d.xp());
                Msg.send(p, "<acc><bold>" + (weekly ? "Wochen-Quest" : "Tages-Quest") + " geschafft!</bold> <txt>" + d.text()
                        + " <ok>+" + d.coins() + " Coins <dim>+" + d.xp() + " XP");
                Sfx.QUEST.play(p);
            }
        }
    }

    /** Für den Hinweis in der Lobby: offene Tagesquests. */
    public int openDaily(Player p) {
        int n = 0;
        for (Entry e : list(p)) if (!e.weekly() && !e.done()) n++;
        return n;
    }
}
