package de.crafterteam.cookies.map;

import org.bukkit.Material;

import java.util.Locale;

/** Map-Themen (Farbpalette der generierten Map). */
public enum Theme {

    BAECKEREI("Bäckerei", 6000, Material.SMOOTH_SANDSTONE, Material.CUT_SANDSTONE, Material.TERRACOTTA, Material.BROWN_CONCRETE,
            Material.BROWN_TERRACOTTA, Material.BRICKS, Material.SPRUCE_SLAB, Material.SPRUCE_FENCE),
    CANDY("Zuckerland", 1000, Material.WHITE_CONCRETE, Material.PINK_CONCRETE, Material.PINK_TERRACOTTA, Material.WHITE_CONCRETE,
            Material.MAGENTA_TERRACOTTA, Material.QUARTZ_BRICKS, Material.CHERRY_SLAB, Material.CHERRY_FENCE),
    WINTER("Lebkuchendorf", 13500, Material.SNOW_BLOCK, Material.POLISHED_DIORITE, Material.BROWN_TERRACOTTA, Material.WHITE_CONCRETE,
            Material.PACKED_ICE, Material.SPRUCE_PLANKS, Material.DARK_OAK_SLAB, Material.DARK_OAK_FENCE);

    private final String displayName;
    private final long time;
    final Material floorA, floorB, cookie, chip, under, wall, slab, fence;

    Theme(String displayName, long time, Material floorA, Material floorB, Material cookie, Material chip,
          Material under, Material wall, Material slab, Material fence) {
        this.displayName = displayName;
        this.time = time;
        this.floorA = floorA;
        this.floorB = floorB;
        this.cookie = cookie;
        this.chip = chip;
        this.under = under;
        this.wall = wall;
        this.slab = slab;
        this.fence = fence;
    }

    public String displayName() { return displayName; }
    public long time() { return time; }

    public static Theme parse(String s) {
        if (s == null) return BAECKEREI;
        String k = s.toUpperCase(Locale.ROOT).replace("Ä", "AE").replace("Ü", "UE");
        for (Theme t : values()) if (t.name().equals(k) || t.displayName.equalsIgnoreCase(s)) return t;
        return switch (k) {
            case "CANDYLAND", "ZUCKER", "ZUCKERLAND" -> CANDY;
            case "LEBKUCHEN", "SCHNEE", "WEIHNACHTEN" -> WINTER;
            default -> BAECKEREI;
        };
    }
}
