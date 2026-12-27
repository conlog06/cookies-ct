package de.crafterteam.cookies.stats;

import de.crafterteam.cookies.CookiesPlugin;
import de.crafterteam.cookies.util.Msg;
import net.kyori.adventure.title.Title;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

import java.time.Duration;

/** Level-System: XP aus Runden, Siegen, Kills und Cube-Blöcken. Level steht in Tab & Chat. */
public final class Levels {

    private static final String[] TITLES = {"Teigling", "Krümel", "Keksbäcker", "Zuckerbäcker", "Konditor", "Backmeister", "Keks-Legende"};

    private final CookiesPlugin plugin;

    public Levels(CookiesPlugin plugin) {
        this.plugin = plugin;
    }

    public static int level(int xp) {
        return (int) Math.floor(Math.sqrt(Math.max(0, xp) / 30.0)) + 1;
    }

    public static int xpFor(int level) {
        return (level - 1) * (level - 1) * 30;
    }

    public static String title(int level) {
        return TITLES[Math.min(TITLES.length - 1, (level - 1) / 5)];
    }

    public int level(Player p) {
        Stats.Entry e = plugin.stats().get(p.getUniqueId());
        return level(e == null ? 0 : e.get("xp"));
    }

    public void xp(Player p, int amount) {
        if (amount <= 0) return;
        amount = (int) Math.round(amount * de.crafterteam.cookies.util.Weekend.xp(plugin.getConfig()));
        plugin.battlepass().addXp(p, amount);
        int before = level(p);
        plugin.stats().add(p.getUniqueId(), p.getName(), "xp", amount);
        int after = level(p);
        if (after > before) {
            p.showTitle(Title.title(Msg.mm("<acc><bold>Level " + after), Msg.mm("<mut>" + title(after)),
                    Title.Times.times(Duration.ofMillis(200), Duration.ofSeconds(2), Duration.ofMillis(500))));
            p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.2f);
            Msg.send(p, "<acc>Level-Up! <txt>Level " + after + " <dim>– " + title(after));
            if (plugin.games().get(p) != null) applyTabName(p);
        }
    }

    // ── Prestige ─────────────────────────────────────────────────────

    private static final String[] PRESTIGE_COLORS = {"<#FFD166>", "<#7FDBFF>", "<#FF8FAB>", "<#B8F2A0>", "<#C3A6FF>", "<#FF9F43>", "<#FF5E5B>"};

    public int prestige(Player p) {
        Stats.Entry e = plugin.stats().get(p.getUniqueId());
        return e == null ? 0 : e.get("prestige");
    }

    public int prestigeLevel() {
        return Math.max(10, plugin.getConfig().getInt("prestige.level", 50));
    }

    public static String prestigeSymbol(int prestige) {
        if (prestige <= 0) return "";
        return PRESTIGE_COLORS[(prestige - 1) % PRESTIGE_COLORS.length] + "✦" + prestige;
    }

    /** Level zurücksetzen, Prestige +1. */
    public boolean prestigeUp(Player p) {
        if (level(p) < prestigeLevel()) return false;
        int next = prestige(p) + 1;
        plugin.stats().set(p.getUniqueId(), p.getName(), "prestige", next);
        plugin.stats().set(p.getUniqueId(), p.getName(), "xp", 0);
        long coins = plugin.getConfig().getLong("prestige.reward-coins", 500);
        plugin.coins().give(p, coins);
        p.showTitle(Title.title(Msg.mm(prestigeSymbol(next) + " <acc><bold>Prestige " + next), Msg.mm("<mut>Zurück auf Level 1 – mit Stil"),
                Title.Times.times(Duration.ofMillis(300), Duration.ofSeconds(3), Duration.ofMillis(600))));
        p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 0.8f);
        plugin.getServer().broadcast(Msg.prefixed("<txt>" + Msg.esc(p.getName()) + " <mut>hat <acc>Prestige " + next + " <mut>erreicht! " + prestigeSymbol(next)));
        if (coins > 0) Msg.send(p, "<acc>+" + coins + " Coins");
        applyTabName(p);
        return true;
    }

    /** "[✦2 12] Titel Name" in der Tabliste. */
    public void applyTabName(Player p) {
        Titles.Title t = plugin.titles().selected(p);
        p.playerListName(Msg.mm(chatTag(p) + " " + (t == null ? "" : t.tag() + " ") + "<txt>" + Msg.esc(p.getName())));
    }

    public String chatTag(Player p) {
        int pr = prestige(p);
        return "<dim>[" + (pr > 0 ? prestigeSymbol(pr) + " " : "") + "<acc>" + level(p) + "<dim>]";
    }

    /** Level-Tag + Titel (für den Chat). */
    public String chatPrefix(Player p) {
        Titles.Title t = plugin.titles().selected(p);
        return chatTag(p) + (t == null ? "" : " " + t.tag());
    }
}
