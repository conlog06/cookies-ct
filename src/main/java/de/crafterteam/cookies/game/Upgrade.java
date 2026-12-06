package de.crafterteam.cookies.game;

import org.bukkit.Material;

/** Team-Upgrades bei der Hexe – drei Gruppen wie im Original: Bäcker, Allgemein, Wirtschaft. */
public enum Upgrade {

    // Bäcker
    BUILD_SPEED(Category.BAECKER, "Flinker Krümel", Material.SUGAR, new int[]{32, 72, 144}, "Der Lehrling setzt Cube-Blöcke schneller"),
    DISCOUNT(Category.BAECKER, "Teigrabatt", Material.WHEAT, new int[]{56, 128}, "Ein Cube-Block kostet 1 Keks weniger"),
    // Allgemein
    SHARPNESS(Category.ALLGEMEIN, "Scharfe Klingen", Material.IRON_SWORD, new int[]{48, 112}, "Schärfe auf allen Schwertern"),
    PROTECTION(Category.ALLGEMEIN, "Keks-Panzer", Material.IRON_CHESTPLATE, new int[]{40, 88, 176}, "Schutz auf der ganzen Rüstung"),
    HASTE(Category.ALLGEMEIN, "Eile", Material.GOLDEN_PICKAXE, new int[]{24, 64}, "Schneller abbauen (Gold!)"),
    SPEED(Category.ALLGEMEIN, "Zuckerschock", Material.SUGAR_CANE, new int[]{72}, "Dauerhaft Schnelligkeit I"),
    REGEN(Category.ALLGEMEIN, "Ofenwärme", Material.CAMPFIRE, new int[]{40}, "Regeneration auf der eigenen Insel"),
    // Wirtschaft
    MACHINE_SPEED(Category.WIRTSCHAFT, "Maschinenöl", Material.HONEY_BOTTLE, new int[]{48, 104, 176}, "Maschinen +25 % schneller pro Stufe"),
    GOLD_BONUS(Category.WIRTSCHAFT, "Keks-Magnet", Material.LODESTONE, new int[]{40, 96}, "Kekse in der Nähe fliegen zu euch (4 / 6 Blöcke)"),
    INTEREST(Category.WIRTSCHAFT, "Zinsen", Material.EMERALD, new int[]{96}, "Team-Konto +3 % pro Minute (max. 16)");

    public enum Category {
        BAECKER("Bäcker", "<pri>"), ALLGEMEIN("Allgemein", "<info>"), WIRTSCHAFT("Wirtschaft", "<ok>");
        private final String displayName, color;

        Category(String displayName, String color) {
            this.displayName = displayName;
            this.color = color;
        }

        public String displayName() { return displayName; }
        public String color() { return color; }
    }

    private final Category category;
    private final String displayName;
    private final Material icon;
    private final int[] costs;
    private final String desc;

    Upgrade(Category category, String displayName, Material icon, int[] costs, String desc) {
        this.category = category;
        this.displayName = displayName;
        this.icon = icon;
        this.costs = costs;
        this.desc = desc;
    }

    public Category category() { return category; }
    public String displayName() { return displayName; }
    public Material icon() { return icon; }
    public String desc() { return desc; }
    public int maxLevel() { return costs.length; }

    /** Preis der nächsten Stufe oder -1. */
    public int cost(int level) {
        return level >= costs.length ? -1 : costs[level];
    }
}
