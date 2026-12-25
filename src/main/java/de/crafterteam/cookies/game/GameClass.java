package de.crafterteam.cookies.game;

import org.bukkit.Material;

/** Spezialisten-Klassen (Lobby-Auswahl, gilt die ganze Runde). Jede hat eine dauerhafte Fähigkeit. */
public enum GameClass {

    SAMMLER("Sammler", Material.HOPPER, "Keks-Magnet: zieht Kekse im Umkreis von 5 Blöcken an"),
    DIEB("Dieb", Material.LEATHER_BOOTS, "Klaut 50 % mehr aus fremden Maschinen, der Alarm kommt 3 s später"),
    BAUMEISTER("Baumeister", Material.BRICKS, "Alle 30 s 8 Teamwolle gratis (bis 64)"),
    WAECHTER("Wächter", Material.SHIELD, "Diebe in der Nähe eurer Maschinen bekommen nur die Hälfte, Resistenz an der eigenen Basis");

    private final String displayName;
    private final Material icon;
    private final String desc;

    GameClass(String displayName, Material icon, String desc) {
        this.displayName = displayName;
        this.icon = icon;
        this.desc = desc;
    }

    public String displayName() { return displayName; }
    public Material icon() { return icon; }
    public String desc() { return desc; }

    static GameClass byIndex(int i) {
        return i <= 0 || i > values().length ? null : values()[i - 1];
    }
}
