package de.crafterteam.cookies.game;

import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Color;
import org.bukkit.Material;

/** Teamfarben (bis zu 8 Teams). */
public enum TeamColor {

    ROT("Rot", "#F87171", NamedTextColor.RED, Color.fromRGB(0xE53935), Material.RED_WOOL, Material.RED_CONCRETE, Material.RED_STAINED_GLASS, Material.RED_BANNER, Material.RED_TERRACOTTA),
    BLAU("Blau", "#60A5FA", NamedTextColor.BLUE, Color.fromRGB(0x1E88E5), Material.BLUE_WOOL, Material.BLUE_CONCRETE, Material.BLUE_STAINED_GLASS, Material.BLUE_BANNER, Material.BLUE_TERRACOTTA),
    GRUEN("Grün", "#4ADE80", NamedTextColor.GREEN, Color.fromRGB(0x43A047), Material.LIME_WOOL, Material.LIME_CONCRETE, Material.LIME_STAINED_GLASS, Material.LIME_BANNER, Material.LIME_TERRACOTTA),
    GELB("Gelb", "#FACC15", NamedTextColor.YELLOW, Color.fromRGB(0xFDD835), Material.YELLOW_WOOL, Material.YELLOW_CONCRETE, Material.YELLOW_STAINED_GLASS, Material.YELLOW_BANNER, Material.YELLOW_TERRACOTTA),
    TUERKIS("Türkis", "#22D3EE", NamedTextColor.AQUA, Color.fromRGB(0x00ACC1), Material.CYAN_WOOL, Material.CYAN_CONCRETE, Material.CYAN_STAINED_GLASS, Material.CYAN_BANNER, Material.CYAN_TERRACOTTA),
    PINK("Pink", "#F472B6", NamedTextColor.LIGHT_PURPLE, Color.fromRGB(0xEC407A), Material.PINK_WOOL, Material.PINK_CONCRETE, Material.PINK_STAINED_GLASS, Material.PINK_BANNER, Material.PINK_TERRACOTTA),
    LILA("Lila", "#A78BFA", NamedTextColor.DARK_PURPLE, Color.fromRGB(0x8E24AA), Material.PURPLE_WOOL, Material.PURPLE_CONCRETE, Material.PURPLE_STAINED_GLASS, Material.PURPLE_BANNER, Material.PURPLE_TERRACOTTA),
    ORANGE("Orange", "#FB923C", NamedTextColor.GOLD, Color.fromRGB(0xFB8C00), Material.ORANGE_WOOL, Material.ORANGE_CONCRETE, Material.ORANGE_STAINED_GLASS, Material.ORANGE_BANNER, Material.ORANGE_TERRACOTTA);

    private final String displayName;
    private final String hex;
    private final NamedTextColor named;
    private final Color armor;
    private final Material wool, concrete, glass, banner, terracotta;

    TeamColor(String displayName, String hex, NamedTextColor named, Color armor, Material wool, Material concrete,
              Material glass, Material banner, Material terracotta) {
        this.displayName = displayName;
        this.hex = hex;
        this.named = named;
        this.armor = armor;
        this.wool = wool;
        this.concrete = concrete;
        this.glass = glass;
        this.banner = banner;
        this.terracotta = terracotta;
    }

    public String displayName() { return displayName; }
    public String hex() { return hex; }
    public NamedTextColor named() { return named; }
    public Color armor() { return armor; }
    public Material wool() { return wool; }
    public Material concrete() { return concrete; }
    public Material glass() { return glass; }
    public Material banner() { return banner; }
    public Material terracotta() { return terracotta; }

    /** MiniMessage-Text in Teamfarbe. */
    public String colored() {
        return "<color:" + hex + "><bold>" + displayName + "</bold></color>";
    }

    public String tag() {
        return "<color:" + hex + ">";
    }
}
