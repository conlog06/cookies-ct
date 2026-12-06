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
        int before = level(p);
        plugin.stats().add(p.getUniqueId(), p.getName(), "xp", amount);
        int after = level(p);
        if (after > before) {
            p.showTitle(Title.title(Msg.mm("<acc><bold>Level " + after), Msg.mm("<mut>" + title(after)),
                    Title.Times.times(Duration.ofMillis(200), Duration.ofSeconds(2), Duration.ofMillis(500))));
            p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.2f);
            Msg.send(p, "<acc>Level-Up! <txt>Level " + after + " <dim>– " + title(after));
        }
    }

    /** "[12] Name" in der Tabliste. */
    public void applyTabName(Player p) {
        int lvl = level(p);
        p.playerListName(Msg.mm("<dim>[<acc>" + lvl + "<dim>] <txt>" + Msg.esc(p.getName())));
    }

    public String chatTag(Player p) {
        return "<dim>[<acc>" + level(p) + "<dim>]";
    }
}
