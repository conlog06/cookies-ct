package de.crafterteam.cookies.game;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/** Start-Kits (Auswahl in der Lobby, gilt für den ersten Spawn). */
public enum StartKit {

    BAUMEISTER("Baumeister", Material.BRICKS, "32 Teamwolle + Schere – sofort Brücken & Mauern"),
    KRIEGER("Krieger", Material.STONE_SWORD, "Steinschwert + Kettenrüstung ab Start"),
    GOLDGRAEBER("Goldgräber", Material.IRON_PICKAXE, "Eisen-Spitzhacke dauerhaft + Eile I für 2 Min."),
    HAENDLER("Händler", Material.COOKIE, "12 Kekse Startkapital"),
    LAEUFER("Läufer", Material.FEATHER, "Schnelligkeit II für 90 s + 2 Goldäpfel");

    private final String displayName;
    private final Material icon;
    private final String desc;

    StartKit(String displayName, Material icon, String desc) {
        this.displayName = displayName;
        this.icon = icon;
        this.desc = desc;
    }

    public String displayName() { return displayName; }
    public Material icon() { return icon; }
    public String desc() { return desc; }

    /** Nach dem ersten Spawn anwenden. */
    void apply(Game g, Player p, TeamState t) {
        switch (this) {
            case BAUMEISTER -> {
                Items.give(p, new ItemStack(t.color.wool(), 32));
                Items.give(p, Items.kit(Material.SHEARS, "<txt>Schere"));
            }
            case KRIEGER -> {
                for (ItemStack it : p.getInventory().getStorageContents())
                    if (it != null && it.getType().name().endsWith("_SWORD")) p.getInventory().remove(it);
                Items.give(p, Items.kit(Material.STONE_SWORD, "<txt>Steinschwert"));
                g.armorTier.computeIfAbsent(p.getUniqueId(), k -> new int[]{0, 0})[0] = 1;
                g.equipArmor(p, t);
                g.applyEnchants(p, t);
            }
            case GOLDGRAEBER -> {
                g.armorTier.computeIfAbsent(p.getUniqueId(), k -> new int[]{0, 0})[1] = 1;
                for (ItemStack it : p.getInventory().getStorageContents())
                    if (it != null && it.getType().name().endsWith("_PICKAXE")) p.getInventory().remove(it);
                Items.give(p, Items.kit(Material.IRON_PICKAXE, "<txt>Eisen-Spitzhacke"));
                p.addPotionEffect(new PotionEffect(PotionEffectType.HASTE, 20 * 120, 0, false, false, true));
            }
            case HAENDLER -> Items.giveCookies(p, 12);
            case LAEUFER -> {
                p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 20 * 90, 1, false, false, true));
                Items.give(p, new ItemStack(Material.GOLDEN_APPLE, 2));
            }
        }
    }
}
