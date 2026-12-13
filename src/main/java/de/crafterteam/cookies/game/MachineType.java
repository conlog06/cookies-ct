package de.crafterteam.cookies.game;

import org.bukkit.Material;

import java.util.ArrayList;
import java.util.List;

/** Maschinen: bauen sich nach dem Aufstellen selbst auf und produzieren dann Kekse. */
public enum MachineType {

    PFLANZE("Keks-Pflanze", Material.FLOWERING_AZALEA, 16, 4, 8, 1, 0.02),
    OFEN("Keks-Ofen", Material.FURNACE, 40, 6, 5, 1, 0.03),
    FABRIK("Fabrik", Material.BLAST_FURNACE, 64, 8, 6, 2, 0.05),
    BOHRER("Bohrer", Material.PISTON, 104, 10, 6, 3, 0.06),
    SCHREIN("Schrein", Material.END_CRYSTAL, 208, 15, 5, 6, 0.10);

    /** Ein Bauteil relativ zur Mitte (x/z -1..1, y ab Boden+1). */
    public record Part(int x, int y, int z, Material m) {}

    private final String displayName;
    private final Material icon;
    private final int price, buildSeconds, interval, amount;
    private final double blockChance;

    MachineType(String displayName, Material icon, int price, int buildSeconds, int interval, int amount, double blockChance) {
        this.displayName = displayName;
        this.icon = icon;
        this.price = price;
        this.buildSeconds = buildSeconds;
        this.interval = interval;
        this.amount = amount;
        this.blockChance = blockChance;
    }

    public String displayName() { return displayName; }
    public Material icon() { return icon; }
    public int price() { return price; }
    public int buildSeconds() { return buildSeconds; }
    public int interval() { return interval; }
    public int amount() { return amount; }
    public double blockChance() { return blockChance; }

    public int height() {
        int h = 0;
        for (Part p : parts()) h = Math.max(h, p.y() + 1);
        return h;
    }

    /** Bauplan (unten → oben, damit der Aufbau schön wächst). */
    public List<Part> parts() {
        List<Part> l = new ArrayList<>();
        switch (this) {
            case PFLANZE -> {
                l.add(new Part(0, 0, 0, Material.MOSS_BLOCK));
                for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) l.add(new Part(d[0], 0, d[1], Material.MOSS_CARPET));
                l.add(new Part(0, 1, 0, Material.FLOWERING_AZALEA));
            }
            case OFEN -> {
                ring(l, 0, Material.STONE_BRICKS, Material.STONE_BRICKS);
                l.add(new Part(0, 0, 0, Material.FURNACE));
                ring(l, 1, Material.STONE_BRICK_WALL, Material.AIR);
                l.add(new Part(0, 1, 0, Material.STONE_BRICKS));
                l.add(new Part(0, 2, 0, Material.CAMPFIRE));
            }
            case FABRIK -> {
                ring(l, 0, Material.BRICKS, Material.BRICKS);
                l.add(new Part(0, 0, 0, Material.BLAST_FURNACE));
                ring(l, 1, Material.BRICKS, Material.ORANGE_STAINED_GLASS);
                l.add(new Part(0, 1, 0, Material.SMOKER));
                ring(l, 2, Material.BRICK_SLAB, Material.BRICK_SLAB);
                l.add(new Part(0, 2, 0, Material.BRICKS));
                l.add(new Part(0, 3, 0, Material.BRICKS));
                l.add(new Part(0, 4, 0, Material.CAMPFIRE));
            }
            case BOHRER -> {
                ring(l, 0, Material.IRON_BLOCK, Material.POLISHED_DEEPSLATE);
                l.add(new Part(0, 0, 0, Material.OBSERVER));
                ring(l, 1, Material.IRON_BARS, Material.AIR);
                l.add(new Part(0, 1, 0, Material.PISTON));
                l.add(new Part(0, 2, 0, Material.IRON_BLOCK));
                l.add(new Part(0, 3, 0, Material.LIGHTNING_ROD));
            }
            case SCHREIN -> {
                ring(l, 0, Material.PURPUR_PILLAR, Material.PURPUR_BLOCK);
                l.add(new Part(0, 0, 0, Material.CRYING_OBSIDIAN));
                ring(l, 1, Material.END_ROD, Material.PURPLE_STAINED_GLASS);
                l.add(new Part(0, 1, 0, Material.AMETHYST_BLOCK));
                ring(l, 2, Material.AIR, Material.AIR);
                l.add(new Part(0, 2, 0, Material.AMETHYST_CLUSTER));
            }
        }
        l.removeIf(p -> p.m() == Material.AIR);
        return l;
    }

    private static void ring(List<Part> l, int y, Material corner, Material side) {
        for (int x = -1; x <= 1; x++)
            for (int z = -1; z <= 1; z++) {
                if (x == 0 && z == 0) continue;
                l.add(new Part(x, y, z, x != 0 && z != 0 ? corner : side));
            }
    }
}
