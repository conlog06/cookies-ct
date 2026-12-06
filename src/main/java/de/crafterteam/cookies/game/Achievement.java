package de.crafterteam.cookies.game;

import org.bukkit.Material;

/** Fortschritte in der Runde – geben Kekse (Netherstern zeigt sie an). */
public enum Achievement {

    FIRST_GOLD("Erster Biss", "Sammle deinen ersten Keks an einer Keks-Quelle", Material.GOLD_NUGGET, 1, 4),
    GOLD_DIGGER("Krümelsammler", "Sammle 150 Kekse an den Keks-Quellen", Material.GOLD_BLOCK, 150, 24),
    FIRST_KILL("Krümelmonster", "Erziele deinen ersten Kill", Material.STONE_SWORD, 1, 4),
    HUNTER("Keksjäger", "Erziele 10 Kills", Material.DIAMOND_SWORD, 10, 32),
    FIRST_MACHINE("Fabrikant", "Stelle deine erste Maschine auf", Material.FURNACE, 1, 8),
    TYCOON("Keks-Tycoon", "Stelle 3 Maschinen auf", Material.BLAST_FURNACE, 3, 24),
    SAVER("Sparschwein", "Zahle 100 Kekse aufs Team-Konto ein", Material.CHEST, 100, 16),
    APPRENTICE("Backstube", "Gib dem Bäcker 50 Kekse", Material.BREAD, 50, 12),
    MASTER_BAKER("Meisterbäcker", "Gib dem Bäcker 250 Kekse", Material.CAKE, 250, 40),
    THIEF("Keksdieb", "Klaue aus einer gegnerischen Maschine", Material.LEATHER_BOOTS, 1, 12),
    SABOTEUR("Saboteur", "Zerstöre 10 Blöcke in fremden Cubes", Material.TNT, 10, 24),
    HALF("Halbe Miete", "Euer Cube ist zur Hälfte gefüllt", Material.CLOCK, 1, 16);

    private final String displayName, desc;
    private final Material icon;
    private final int goal, reward;

    Achievement(String displayName, String desc, Material icon, int goal, int reward) {
        this.displayName = displayName;
        this.desc = desc;
        this.icon = icon;
        this.goal = goal;
        this.reward = reward;
    }

    public String displayName() { return displayName; }
    public String desc() { return desc; }
    public Material icon() { return icon; }
    public int goal() { return goal; }
    public int reward() { return reward; }
}
