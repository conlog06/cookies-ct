package de.crafterteam.cookies.game;

import org.bukkit.Material;

/** Basis-Fallen (Hexe): lösen aus, wenn ein Gegner in eure Basis kommt. */
public enum Trap {
    ALARM("Alarmglocke", Material.BELL, 24, "Gegner leuchtet 15 s, euer Team wird gewarnt"),
    LAEHMUNG("Teigfalle", Material.COBWEB, 40, "Langsamkeit II + Abbaulähmung für 8 s"),
    BLINDHEIT("Puderzucker-Wolke", Material.SUGAR, 40, "Blindheit + Übelkeit für 6 s"),
    RUECKSTOSS("Keks-Katapult", Material.SLIME_BALL, 48, "Schleudert den Gegner aus der Basis");

    private final String displayName;
    private final Material icon;
    private final int price;
    private final String desc;

    Trap(String displayName, Material icon, int price, String desc) {
        this.displayName = displayName;
        this.icon = icon;
        this.price = price;
        this.desc = desc;
    }

    public String displayName() { return displayName; }
    public Material icon() { return icon; }
    public int price() { return price; }
    public String desc() { return desc; }
}
