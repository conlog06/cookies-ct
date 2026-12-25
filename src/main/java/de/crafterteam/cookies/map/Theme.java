package de.crafterteam.cookies.map;

import org.bukkit.Material;
import org.bukkit.block.Biome;

import java.util.List;
import java.util.Locale;

/** Map-Themen: Farbpalette der Bauten + Landschaft (Biom, Boden, Bäume, Pflanzen). */
public enum Theme {

    BAECKEREI("Sommerwiese", 6000, Material.SMOOTH_SANDSTONE, Material.CUT_SANDSTONE, Material.TERRACOTTA, Material.BROWN_CONCRETE,
            Material.BROWN_TERRACOTTA, Material.BRICKS, Material.SPRUCE_SLAB, Material.SPRUCE_FENCE,
            Biome.PLAINS, Material.GRASS_BLOCK, Material.DIRT, Material.DIRT_PATH, Material.OAK_LOG, Material.OAK_LEAVES,
            List.of(Material.SHORT_GRASS, Material.SHORT_GRASS, Material.SHORT_GRASS, Material.POPPY, Material.DANDELION, Material.CORNFLOWER),
            Material.WATER),
    CANDY("Kirschblütental", 1000, Material.WHITE_CONCRETE, Material.PINK_CONCRETE, Material.PINK_TERRACOTTA, Material.WHITE_CONCRETE,
            Material.MAGENTA_TERRACOTTA, Material.QUARTZ_BRICKS, Material.CHERRY_SLAB, Material.CHERRY_FENCE,
            Biome.CHERRY_GROVE, Material.GRASS_BLOCK, Material.DIRT, Material.DIRT_PATH, Material.CHERRY_LOG, Material.CHERRY_LEAVES,
            List.of(Material.PINK_PETALS, Material.PINK_PETALS, Material.SHORT_GRASS, Material.ALLIUM, Material.PINK_TULIP),
            Material.WATER),
    WINTER("Lebkuchendorf", 13500, Material.SNOW_BLOCK, Material.POLISHED_DIORITE, Material.BROWN_TERRACOTTA, Material.WHITE_CONCRETE,
            Material.PACKED_ICE, Material.SPRUCE_PLANKS, Material.DARK_OAK_SLAB, Material.DARK_OAK_FENCE,
            Biome.SNOWY_TAIGA, Material.SNOW_BLOCK, Material.DIRT, Material.GRAVEL, Material.SPRUCE_LOG, Material.SPRUCE_LEAVES,
            List.of(Material.SNOW, Material.SNOW, Material.SWEET_BERRY_BUSH, Material.FERN),
            Material.ICE);

    private final String displayName;
    private final long time;
    final Material floorA, floorB, cookie, chip, under, wall, slab, fence;
    final Biome biome;
    final Material top, soil, path, log, leaves, lake;
    final List<Material> flora;

    Theme(String displayName, long time, Material floorA, Material floorB, Material cookie, Material chip,
          Material under, Material wall, Material slab, Material fence,
          Biome biome, Material top, Material soil, Material path, Material log, Material leaves, List<Material> flora, Material lake) {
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
        this.biome = biome;
        this.top = top;
        this.soil = soil;
        this.path = path;
        this.log = log;
        this.leaves = leaves;
        this.flora = flora;
        this.lake = lake;
    }

    public String displayName() { return displayName; }
    public long time() { return time; }
    public Material icon() { return top == Material.GRASS_BLOCK && log == Material.CHERRY_LOG ? Material.CHERRY_LEAVES : top; }

    public static Theme parse(String s) {
        if (s == null) return BAECKEREI;
        String k = s.toUpperCase(Locale.ROOT).replace("Ä", "AE").replace("Ü", "UE");
        for (Theme t : values()) if (t.name().equals(k) || t.displayName.equalsIgnoreCase(s)) return t;
        return switch (k) {
            case "CANDYLAND", "ZUCKER", "ZUCKERLAND", "KIRSCHE", "KIRSCHBLUETE" -> CANDY;
            case "LEBKUCHEN", "SCHNEE", "WEIHNACHTEN" -> WINTER;
            default -> BAECKEREI;
        };
    }
}
