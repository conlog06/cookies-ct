package de.crafterteam.cookies.game;

import de.crafterteam.cookies.CookiesPlugin;
import de.crafterteam.cookies.util.Msg;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;

/** Item-Helfer: Kekse zählen/abziehen, markierte Spezial-Items. */
public final class Items {

    public static final Material COOKIE = Material.COOKIE;
    public static final Material COOKIE_BLOCK = Material.BROWN_GLAZED_TERRACOTTA;

    private static NamespacedKey key;
    private static CookiesPlugin plugin;

    private Items() {
    }

    static void init(CookiesPlugin pl) {
        plugin = pl;
        key = new NamespacedKey(pl, "item");
    }

    public static ItemStack tagged(Material m, int amount, String id, String name, String... lore) {
        ItemStack it = new ItemStack(m, amount);
        it.editMeta(meta -> {
            meta.displayName(Msg.item(name));
            List<net.kyori.adventure.text.Component> l = new ArrayList<>();
            for (String s : lore) l.add(Msg.item(s));
            meta.lore(l);
            if (id != null) meta.getPersistentDataContainer().set(key, PersistentDataType.STRING, id);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP, ItemFlag.HIDE_UNBREAKABLE);
        });
        return it;
    }

    /** Eigenes Modell aus dem Cookies-Resourcepack. */
    public static ItemStack model(ItemStack it, String name) {
        return plugin == null || plugin.resourcePack() == null ? it : plugin.resourcePack().model(it, name);
    }

    public static String id(ItemStack it) {
        if (it == null || !it.hasItemMeta()) return null;
        return it.getItemMeta().getPersistentDataContainer().get(key, PersistentDataType.STRING);
    }

    /** Kit-Gegenstände: unzerstörbar & nicht droppbar. */
    public static ItemStack kit(Material m, String name) {
        ItemStack it = tagged(m, 1, "kit", name);
        it.editMeta(meta -> meta.setUnbreakable(true));
        return it;
    }

    public static ItemStack leather(Material m, TeamColor c) {
        ItemStack it = kit(m, c.tag() + c.displayName() + "-Rüstung");
        it.editMeta(LeatherArmorMeta.class, meta -> meta.setColor(c.armor()));
        return it;
    }

    public static ItemStack cookieBlock(int amount) {
        return tagged(COOKIE_BLOCK, Math.max(1, Math.min(64, amount)), "cookieblock", "<choc><bold>Keksblock",
                "<mut>Beim Händler 2 Kekse wert", "<mut>Abbauen = 1 Keks");
    }

    public static int count(Player p, Material m) {
        int n = 0;
        for (ItemStack it : p.getInventory().getStorageContents()) if (it != null && it.getType() == m) n += it.getAmount();
        return n;
    }

    public static int cookies(Player p) {
        return count(p, COOKIE);
    }

    /** Entfernt bis zu amount Stück; gibt die tatsächlich entfernte Menge zurück. */
    public static int take(Player p, Material m, int amount) {
        int left = amount;
        ItemStack[] inv = p.getInventory().getStorageContents();
        for (int i = 0; i < inv.length && left > 0; i++) {
            ItemStack it = inv[i];
            if (it == null || it.getType() != m) continue;
            int t = Math.min(left, it.getAmount());
            it.setAmount(it.getAmount() - t);
            left -= t;
            if (it.getAmount() <= 0) inv[i] = null;
        }
        p.getInventory().setStorageContents(inv);
        return amount - left;
    }

    /** Kekse geben; was nicht passt, fällt vor die Füße. */
    public static void giveCookies(Player p, int amount) {
        while (amount > 0) {
            int n = Math.min(64, amount);
            amount -= n;
            for (ItemStack rest : p.getInventory().addItem(new ItemStack(COOKIE, n)).values())
                p.getWorld().dropItem(p.getLocation(), rest);
        }
    }

    public static void give(Player p, ItemStack it) {
        for (ItemStack rest : p.getInventory().addItem(it).values()) p.getWorld().dropItem(p.getLocation(), rest);
    }
}
