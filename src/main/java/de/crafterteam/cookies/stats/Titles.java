package de.crafterteam.cookies.stats;

import de.crafterteam.cookies.CookiesPlugin;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;

/** Titel vor dem Namen (Tab & Chat) – freigeschaltet über Statistiken, Battlepass oder Saison. */
public final class Titles {

    public enum Title {
        SIEGER("Sieger", "<ok>", Material.GOLD_INGOT, "wins", 10, "Gewinne 10 Runden"),
        LEGENDE("Keks-Legende", "<acc>", Material.GOLD_BLOCK, "wins", 100, "Gewinne 100 Runden"),
        VERNASCHER("Vernascher", "<bad>", Material.IRON_SWORD, "kills", 250, "Vernasche 250 Gegner"),
        DIEB("Keksdieb", "<mut>", Material.LEATHER_BOOTS, "stolen", 200, "Klaue 200 Kekse aus fremden Maschinen"),
        MEISTERDIEB("Meisterdieb", "<info>", Material.CHAINMAIL_BOOTS, "stolen", 1500, "Klaue 1500 Kekse aus fremden Maschinen"),
        SABOTEUR("Saboteur", "<bad>", Material.TNT, "sabotaged", 150, "Baue 150 gegnerische Cube-Blöcke ab"),
        JAEGER("Krümelmonster-Jäger", "<pri>", Material.RAVAGER_SPAWN_EGG, "boss_kills", 1, "Gib dem Krümelmonster den letzten Schlag"),
        FABRIKANT("Fabrikant", "<txt>", Material.BLAST_FURNACE, "machines_built", 50, "Stelle 50 Maschinen auf"),
        BAECKERMEISTER("Bäckermeister", "<pri>", Material.CAKE, "blocks", 2000, "Lass 2000 Cube-Blöcke bauen"),
        DUELLANT("Duellant", "<bad>", Material.GOLDEN_SWORD, "duel_wins", 25, "Gewinne 25 Keks-Duelle"),
        KOENIG("Keks-König", "<acc>", Material.GOLDEN_HELMET, "king_wins", 10, "Gewinne 10 Runden Keks-Königreich"),
        SAISONHELD("Saison-Held", "<acc>", Material.NETHER_STAR, "bp_hero", 1, "Erreiche Stufe 30 im Battlepass"),
        CHAMPION("Champion", "<#FF5E5B>", Material.DIAMOND, "season_peak", 1800, "Erreiche in einer Saison 1800 Elo");

        public final String displayName, color, stat, desc;
        public final Material icon;
        public final int goal;

        Title(String displayName, String color, Material icon, String stat, int goal, String desc) {
            this.displayName = displayName;
            this.color = color;
            this.icon = icon;
            this.stat = stat;
            this.goal = goal;
            this.desc = desc;
        }

        public String tag() {
            return color + displayName;
        }
    }

    private final CookiesPlugin plugin;

    public Titles(CookiesPlugin plugin) {
        this.plugin = plugin;
    }

    public int progress(Player p, Title t) {
        Stats.Entry e = plugin.stats().get(p.getUniqueId());
        return e == null ? 0 : e.get(t.stat);
    }

    public boolean unlocked(Player p, Title t) {
        if (p.hasPermission("cookies.title.all")) return true;
        return progress(p, t) >= t.goal;
    }

    public List<Title> unlocked(Player p) {
        List<Title> out = new ArrayList<>();
        for (Title t : Title.values()) if (unlocked(p, t)) out.add(t);
        return out;
    }

    public Title selected(Player p) {
        Stats.Entry e = plugin.stats().get(p.getUniqueId());
        int i = e == null ? 0 : e.get("title");
        if (i <= 0 || i > Title.values().length) return null;
        Title t = Title.values()[i - 1];
        return unlocked(p, t) ? t : null;
    }

    public void select(Player p, Title t) {
        plugin.stats().set(p.getUniqueId(), p.getName(), "title", t == null ? 0 : t.ordinal() + 1);
        plugin.levels().applyTabName(p);
    }
}
