package de.crafterteam.cookies.game;

import de.crafterteam.cookies.gui.Gui;
import de.crafterteam.cookies.util.Msg;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

/** Alle GUIs: Händler, Hexe, Bankier, Bäcker, Fortschritte, Teamwahl. */
public final class Menus {

    private Menus() {
    }

    // ── Bezahlen ─────────────────────────────────────────────────────

    /** Zahlt aus dem Inventar; reicht es nicht, optional den Rest vom Team-Konto (shop.use-team-account). */
    static boolean pay(Game g, Player p, int price) {
        int have = Items.cookies(p);
        TeamState t = g.team(p);
        boolean account = g.plugin.getConfig().getBoolean("shop.use-team-account", false) && t != null;
        if (have >= price) {
            Items.take(p, Items.COOKIE, price);
            return true;
        }
        if (account && have + t.account >= price) {
            Items.take(p, Items.COOKIE, have);
            t.account -= price - have;
            return true;
        }
        Msg.send(p, "<bad>Dir fehlen <txt>" + (price - have) + " Kekse<bad>.");
        p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1f);
        return false;
    }

    // ── Händler ──────────────────────────────────────────────────────

    private record Offer(Material icon, int amount, String name, int price, String desc, BiConsumer<Game, Player> give) {}

    private enum Cat {
        BLOECKE("Blöcke", Material.WHITE_WOOL), WAFFEN("Waffen", Material.IRON_SWORD), RUESTUNG("Rüstung", Material.IRON_CHESTPLATE),
        WERKZEUG("Werkzeuge", Material.IRON_PICKAXE), FERNKAMPF("Fernkampf", Material.BOW), SPEZIAL("Spezial", Material.FIRE_CHARGE),
        MASCHINEN("Maschinen", Material.BLAST_FURNACE), VERTEIDIGUNG("Verteidigung", Material.CARVED_PUMPKIN);
        final String name;
        final Material icon;

        Cat(String name, Material icon) {
            this.name = name;
            this.icon = icon;
        }
    }

    private static List<Offer> offers(Game g, Player p, Cat c) {
        TeamState t = g.team(p);
        List<Offer> l = new ArrayList<>();
        switch (c) {
            case BLOECKE -> {
                l.add(new Offer(t.color.wool(), 16, "Teamwolle", 4, "Schnell zum Brücken bauen", (gm, pl) -> Items.give(pl, new ItemStack(t.color.wool(), 16))));
                l.add(new Offer(Material.CUT_SANDSTONE, 16, "Sandstein", 12, "Stabiler als Wolle", (gm, pl) -> Items.give(pl, new ItemStack(Material.CUT_SANDSTONE, 16))));
                l.add(new Offer(Material.END_STONE, 12, "Endstein", 24, "Hält Explosionen besser aus", (gm, pl) -> Items.give(pl, new ItemStack(Material.END_STONE, 12))));
                l.add(new Offer(t.color.glass(), 4, "Panzerglas", 12, "Explosionsfest", (gm, pl) -> Items.give(pl, new ItemStack(t.color.glass(), 4))));
                l.add(new Offer(Material.OBSIDIAN, 2, "Obsidian", 48, "Fast unzerstörbar", (gm, pl) -> Items.give(pl, new ItemStack(Material.OBSIDIAN, 2))));
                l.add(new Offer(Material.LADDER, 8, "Leitern", 4, "", (gm, pl) -> Items.give(pl, new ItemStack(Material.LADDER, 8))));
            }
            case WAFFEN -> {
                l.add(sword(Material.STONE_SWORD, "Steinschwert", 12));
                l.add(sword(Material.IRON_SWORD, "Eisenschwert", 40));
                l.add(sword(Material.DIAMOND_SWORD, "Diamantschwert", 120));
                l.add(new Offer(Material.STICK, 1, "Rückstoß-Stock", 32, "Schubst Gegner ins Leere", (gm, pl) -> {
                    ItemStack it = Items.tagged(Material.STICK, 1, null, "<pri>Rückstoß-Stock");
                    it.addUnsafeEnchantment(org.bukkit.enchantments.Enchantment.KNOCKBACK, 2);
                    Items.give(pl, it);
                }));
            }
            case RUESTUNG -> {
                l.add(armor(1, Material.CHAINMAIL_BOOTS, "Kettenrüstung", 40));
                l.add(armor(2, Material.IRON_BOOTS, "Eisenrüstung", 100));
                l.add(armor(3, Material.DIAMOND_BOOTS, "Diamantrüstung", 240));
            }
            case WERKZEUG -> {
                l.add(pick(1, Material.IRON_PICKAXE, "Eisen-Spitzhacke", 24));
                l.add(pick(2, Material.DIAMOND_PICKAXE, "Diamant-Spitzhacke", 72));
                l.add(new Offer(Material.SHEARS, 1, "Schere", 16, "Wolle blitzschnell abbauen", (gm, pl) -> Items.give(pl, Items.kit(Material.SHEARS, "<txt>Schere"))));
                l.add(new Offer(Material.IRON_AXE, 1, "Axt", 20, "", (gm, pl) -> Items.give(pl, Items.kit(Material.IRON_AXE, "<txt>Axt"))));
            }
            case FERNKAMPF -> {
                l.add(new Offer(Material.BOW, 1, "Bogen", 48, "", (gm, pl) -> Items.give(pl, Items.kit(Material.BOW, "<txt>Bogen"))));
                l.add(new Offer(Material.ARROW, 8, "Pfeile", 8, "", (gm, pl) -> Items.give(pl, new ItemStack(Material.ARROW, 8))));
            }
            case SPEZIAL -> {
                l.add(new Offer(Material.GOLDEN_APPLE, 1, "Goldapfel", 12, "", (gm, pl) -> Items.give(pl, new ItemStack(Material.GOLDEN_APPLE))));
                l.add(new Offer(Material.ENDER_PEARL, 1, "Enderperle", 64, "", (gm, pl) -> Items.give(pl, new ItemStack(Material.ENDER_PEARL))));
                l.add(new Offer(Material.FIRE_CHARGE, 1, "Keks-Bombe", 24, "Rechtsklick: werfen (Feuerball)", (gm, pl) ->
                        Items.give(pl, Items.model(Items.tagged(Material.FIRE_CHARGE, 1, "fireball", "<pri><bold>Keks-Bombe", "<mut>Rechtsklick: werfen"), "cookie_bomb"))));
                l.add(new Offer(Material.EGG, 1, "Brücken-Ei", 40, "Wurf legt eine Brücke aus Teamwolle", (gm, pl) ->
                        Items.give(pl, Items.model(Items.tagged(Material.EGG, 1, "bridge_egg", "<acc><bold>Brücken-Ei", "<mut>Werfen: baut eine Wollbrücke"), "bridge_egg"))));
                l.add(new Offer(Material.BLAZE_ROD, 1, "Rettungsplattform", 40, "Rechtsklick: Schleim-Plattform unter dir (10 s)", (gm, pl) ->
                        Items.give(pl, Items.model(Items.tagged(Material.BLAZE_ROD, 1, "rescue", "<ok><bold>Rettungsplattform", "<mut>Rechtsklick: Plattform unter dir"), "rescue_platform"))));
                l.add(new Offer(Material.SPYGLASS, 1, "Spion-Fernrohr", 32, "Rechtsklick: Konto, Cube & Maschinen aller Teams", (gm, pl) ->
                        Items.give(pl, Items.kit(Material.SPYGLASS, "<info><bold>Spion-Fernrohr"))));
                l.add(new Offer(Material.TNT, 1, "TNT", 32, "Zündet beim Setzen", (gm, pl) -> Items.give(pl, new ItemStack(Material.TNT))));
                l.add(new Offer(Material.MILK_BUCKET, 1, "Milch", 8, "Entfernt Effekte", (gm, pl) -> Items.give(pl, new ItemStack(Material.MILK_BUCKET))));
            }
            case VERTEIDIGUNG -> {
                int turm = g.plugin.getConfig().getInt("guards.turret-price", 48), golem = g.plugin.getConfig().getInt("guards.golem-price", 96);
                l.add(new Offer(Material.CARVED_PUMPKIN, 1, "Keks-Turm", turm, "Steht still, wirft Schneebälle auf Gegner (Verlangsamung). Max. "
                        + g.plugin.getConfig().getInt("guards.max-turrets", 2) + " pro Team", (gm, pl) ->
                        Items.give(pl, Items.tagged(Material.CARVED_PUMPKIN, 1, "guard_turm", "<info><bold>Keks-Turm", "<mut>Rechtsklick auf den Boden in eurer Basis"))));
                l.add(new Offer(Material.IRON_BLOCK, 1, "Keks-Golem", golem, "Läuft in eurer Basis und verprügelt Eindringlinge. Max. "
                        + g.plugin.getConfig().getInt("guards.max-golems", 1) + " pro Team", (gm, pl) ->
                        Items.give(pl, Items.tagged(Material.IRON_BLOCK, 1, "guard_golem", "<info><bold>Keks-Golem", "<mut>Rechtsklick auf den Boden in eurer Basis"))));
            }
            case MASCHINEN -> {
                for (MachineType m : MachineType.values()) {
                    l.add(new Offer(m.icon(), 1, m.displayName(), m.price(),
                            m.amount() + " Keks" + (m.amount() > 1 ? "e" : "") + " alle " + m.interval() + " s · Aufbau " + m.buildSeconds() + " s",
                            (gm, pl) -> Items.give(pl, machineItem(m))));
                }
            }
        }
        return l;
    }

    static ItemStack machineItem(MachineType m) {
        String model = switch (m) {
            case PFLANZE -> "machine_plant";
            case OFEN -> "machine_oven";
            case FABRIK -> "machine_factory";
            case BOHRER -> "machine_drill";
            case SCHREIN -> "machine_shrine";
        };
        return Items.model(Items.tagged(m.icon(), 1, "machine:" + m.name(), "<acc><bold>" + m.displayName(),
                "<mut>Produziert <txt>" + m.amount() + " <mut>Keks" + (m.amount() > 1 ? "e" : "") + " alle " + m.interval() + " s",
                "<mut>Rechtsklick auf freien Boden nahe deiner Basis (3×3)",
                "<dim>Gegner können ausrauben – nicht zerstören"), model);
    }

    private static Offer sword(Material m, String name, int price) {
        return new Offer(m, 1, name, price, "Ersetzt dein Schwert", (g, p) -> {
            for (ItemStack it : p.getInventory().getStorageContents())
                if (it != null && it.getType().name().endsWith("_SWORD")) p.getInventory().remove(it);
            Items.give(p, Items.kit(m, "<txt>" + name));
            TeamState t = g.team(p);
            if (t != null) g.applyEnchants(p, t);
        });
    }

    private static Offer armor(int tier, Material icon, String name, int price) {
        return new Offer(icon, 1, name, price, "Dauerhaft (bleibt nach dem Tod)", (g, p) -> {
            int[] a = g.armorTier.computeIfAbsent(p.getUniqueId(), k -> new int[]{0, 0});
            a[0] = Math.max(a[0], tier);
            TeamState t = g.team(p);
            if (t != null) {
                g.equipArmor(p, t);
                g.applyEnchants(p, t);
            }
        });
    }

    private static Offer pick(int tier, Material m, String name, int price) {
        return new Offer(m, 1, name, price, "Dauerhaft · schneller Gold abbauen", (g, p) -> {
            int[] a = g.armorTier.computeIfAbsent(p.getUniqueId(), k -> new int[]{0, 0});
            a[1] = Math.max(a[1], tier);
            for (ItemStack it : p.getInventory().getStorageContents())
                if (it != null && it.getType().name().endsWith("_PICKAXE")) p.getInventory().remove(it);
            Items.give(p, Items.kit(m, "<txt>" + name));
        });
    }

    public static void shop(Game g, Player viewer, int catIndex) {
        Cat[] cats = Cat.values();
        Cat cat = cats[Math.max(0, Math.min(cats.length - 1, catIndex))];
        Gui gui = new Gui(6, "<dim>» <acc>Händler <dim>· <txt>" + cat.name).frame();
        for (int i = 0; i < cats.length; i++) {
            int idx = i;
            ItemStack it = Gui.item(cats[i].icon, (cats[i] == cat ? "<acc><bold>" : "<mut>") + cats[i].name);
            gui.set(1 + i, cats[i] == cat ? Gui.glow(it) : it, p -> shop(g, p, idx));
        }
        int[] slots = {19, 20, 21, 22, 23, 24, 25, 28, 29, 30, 31, 32, 33, 34};
        List<Offer> offers = offers(g, viewer, cat);
        int have = Items.cookies(viewer);
        for (int i = 0; i < offers.size() && i < slots.length; i++) {
            Offer o = offers.get(i);
            List<String> lore = new ArrayList<>();
            if (!o.desc().isEmpty()) lore.add("<mut>" + o.desc());
            lore.add("<mut>Preis: <acc>" + o.price() + " 🍪");
            lore.add(have >= o.price() ? "<ok>» Klick: kaufen" : "<bad>Zu wenig Kekse");
            gui.set(slots[i], Gui.item(new ItemStack(o.icon(), Math.max(1, Math.min(64, o.amount()))), "<txt><bold>" + o.name(), lore.toArray(String[]::new)), p -> {
                if (g.state != Game.State.RUNNING || g.team(p) == null) return;
                if (!pay(g, p, o.price())) return;
                o.give().accept(g, p);
                p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.4f);
                shop(g, p, catIndex);
            });
        }
        int blocks = Items.count(viewer, Items.COOKIE_BLOCK);
        gui.set(48, Gui.item(Items.COOKIE_BLOCK, "<choc><bold>Keksblöcke verkaufen", "<mut>Je Block <acc>2 🍪", "<mut>Du hast: <txt>" + blocks,
                "", blocks > 0 ? "<ok>» Klick: alle verkaufen" : "<dim>Keine Keksblöcke"), blocks > 0 ? p -> {
            int n = Items.take(p, Items.COOKIE_BLOCK, Integer.MAX_VALUE);
            Items.giveCookies(p, n * 2);
            g.earned(p, n * 2);
            shop(g, p, catIndex);
        } : null);
        gui.set(50, Gui.item(Material.COOKIE, "<acc><bold>" + have + " Kekse", "<mut>im Inventar"), null);
        gui.open(viewer);
    }

    // ── Hexe (Team-Upgrades) ─────────────────────────────────────────

    public static void witch(Game g, Player viewer) {
        TeamState t = g.team(viewer);
        if (t == null) return;
        Gui gui = new Gui(6, "<dim>» <info>Hexe <dim>· <txt>Team-Upgrades").frame();
        int[] rowStart = {10, 19, 28};
        int[] col = {0, 0, 0};
        for (Upgrade u : Upgrade.values()) {
            int row = u.category().ordinal();
            int slot = rowStart[row] + 1 + col[row]++;
            int lvl = t.level(u);
            int cost = u.cost(lvl);
            List<String> lore = new ArrayList<>();
            lore.add("<mut>" + u.desc());
            lore.add("<mut>Stufe: " + Msg.bar(lvl / (double) u.maxLevel(), u.maxLevel() * 3, "acc") + " <txt>" + lvl + "<dim>/" + u.maxLevel());
            lore.add("");
            lore.add(cost < 0 ? "<ok>✔ Voll ausgebaut" : "<mut>Kosten: <acc>" + cost + " 🍪 <dim>(Inventar)");
            ItemStack it = Gui.item(u.icon(), u.category().color() + "<bold>" + u.displayName(), lore.toArray(String[]::new));
            gui.set(slot, lvl > 0 ? Gui.glow(it) : it, cost < 0 ? null : p -> {
                if (g.state != Game.State.RUNNING || g.team(p) != t) return;
                int c = u.cost(t.level(u));
                if (c < 0 || !pay(g, p, c)) return;
                t.upgrades.put(u, t.level(u) + 1);
                for (Player m : g.members(t)) {
                    g.applyEnchants(m, t);
                    g.applyEffects(m, t);
                }
                g.teamMessage(t, "<info>" + Msg.esc(p.getName()) + " <mut>kauft <txt>" + u.displayName() + " " + t.level(u) + "<mut>.");
                if (g.tutorial != null) g.tutorial.event(p, Tutorial.Step.WITCH);
                p.playSound(p.getLocation(), Sound.BLOCK_BREWING_STAND_BREW, 0.8f, 1.3f);
                witch(g, p);
            });
        }
        for (Upgrade.Category c : Upgrade.Category.values()) {
            gui.set(rowStart[c.ordinal()], Gui.item(Material.PAPER, c.color() + "<bold>" + c.displayName()), null);
        }
        // Verteidigung: Fallen (Warteschlange, max. 3) + Zuckerguss-Schild
        gui.set(37, Gui.item(Material.PAPER, "<bad><bold>Verteidigung"), null);
        int slot = 38;
        for (Trap tr : Trap.values()) {
            gui.set(slot++, Gui.item(tr.icon(), "<bad><bold>" + tr.displayName(), "<mut>" + tr.desc(),
                    "<mut>Löst aus, wenn ein Gegner in eure Basis kommt", "", "<mut>Kosten: <acc>" + tr.price() + " 🍪",
                    "<mut>Aktiv: <txt>" + t.traps.size() + "<dim>/3"), p -> {
                if (g.state != Game.State.RUNNING || g.team(p) != t) return;
                if (t.traps.size() >= 3) {
                    Msg.send(p, "<bad>Es sind schon 3 Fallen aktiv.");
                    return;
                }
                if (!pay(g, p, tr.price())) return;
                t.traps.add(tr);
                g.teamMessage(t, "<bad>" + Msg.esc(p.getName()) + " <mut>stellt die Falle <txt>" + tr.displayName() + " <mut>auf.");
                witch(g, p);
            });
        }
        long now = System.currentTimeMillis();
        int shieldCost = g.plugin.getConfig().getInt("shield.cost", 48);
        boolean ready = now >= t.shieldReadyAt;
        gui.set(43, Gui.item(Material.WHITE_STAINED_GLASS, "<info><bold>Zuckerguss-Schild",
                "<mut>Euer Cube ist " + g.plugin.getConfig().getInt("shield.seconds", 60) + " s unzerstörbar",
                "<mut>Abklingzeit: " + g.plugin.getConfig().getInt("shield.cooldown-seconds", 300) / 60 + " Min.", "",
                ready ? "<mut>Kosten: <acc>" + shieldCost + " 🍪" : "<bad>Wieder bereit in " + (t.shieldReadyAt - now) / 1000 + " s"), ready ? p -> {
            if (g.state != Game.State.RUNNING || g.team(p) != t || System.currentTimeMillis() < t.shieldReadyAt) return;
            if (!pay(g, p, shieldCost)) return;
            long n = System.currentTimeMillis();
            t.shieldUntil = n + g.plugin.getConfig().getInt("shield.seconds", 60) * 1000L;
            t.shieldReadyAt = n + g.plugin.getConfig().getInt("shield.cooldown-seconds", 300) * 1000L;
            g.teamMessage(t, "<info><bold>Zuckerguss-Schild aktiv!</bold> <mut>Euer Cube ist geschützt.");
            p.closeInventory();
        } : null);
        gui.open(viewer);
    }

    // ── Bankier ──────────────────────────────────────────────────────

    public static void bank(Game g, Player viewer) {
        TeamState t = g.team(viewer);
        if (t == null) return;
        Gui gui = new Gui(4, "<dim>» <ok>Bankier <dim>· <txt>Team-Konto").frame();
        gui.set(4, Gui.item(Material.GOLD_INGOT, "<ok><bold>Team-Konto: " + t.account + " 🍪",
                "<mut>Sicher vor Gegnern – alle im Team", "<mut>können ein- und auszahlen.", "", "<mut>Im Inventar: <acc>" + Items.cookies(viewer)), null);
        int[] amounts = {10, 64, Integer.MAX_VALUE};
        String[] labels = {"10", "64", "Alle"};
        for (int i = 0; i < 3; i++) {
            int a = amounts[i];
            gui.set(10 + i, Gui.item(Material.LIME_DYE, "<ok><bold>Einzahlen: " + labels[i]), p -> {
                int n = Items.take(p, Items.COOKIE, Math.min(a, Items.cookies(p)));
                if (n <= 0) return;
                t.account += n;
                g.achieve(p, Achievement.SAVER, n);
                if (g.tutorial != null) g.tutorial.event(p, Tutorial.Step.BANK);
                p.playSound(p.getLocation(), Sound.BLOCK_CHAIN_PLACE, 0.8f, 1.4f);
                g.updateBar(t);
                bank(g, p);
            });
            gui.set(14 + i, Gui.item(Material.ORANGE_DYE, "<acc><bold>Abheben: " + labels[i]), p -> {
                int n = Math.min(a, t.account);
                if (n <= 0) return;
                t.account -= n;
                Items.giveCookies(p, n);
                p.playSound(p.getLocation(), Sound.BLOCK_CHAIN_BREAK, 0.8f, 1.4f);
                g.updateBar(t);
                bank(g, p);
            });
        }
        gui.set(31, Gui.item(Material.BARRIER, "<bad>Schließen"), org.bukkit.entity.HumanEntity::closeInventory);
        gui.open(viewer);
    }

    // ── Bäcker ───────────────────────────────────────────────────────

    public static void baker(Game g, Player viewer) {
        TeamState t = g.team(viewer);
        if (t == null) return;
        int cost = g.costPerBlock(t);
        int open = g.openSlots(t);
        Gui gui = new Gui(4, "<dim>» <pri>Meister Bäcker <dim>· <txt>Cube füllen").frame();
        gui.set(4, Gui.item(Items.COOKIE_BLOCK, t.color.tag() + "<bold>Euer Cube: " + t.percent() + "%",
                Msg.bar(t.progress(), 20, "acc"), "<mut>Gefüllt: <txt>" + t.filled + "<dim>/" + t.cubeSize(),
                "<mut>Krümel setzt noch: <pri>" + t.queue + " Blöcke", "<mut>Preis: <acc>" + cost + " 🍪 <mut>pro Block"), null);
        int[] blocks = {1, 10, Integer.MAX_VALUE};
        String[] labels = {"1 Block", "10 Blöcke", "So viele wie möglich"};
        for (int i = 0; i < 3; i++) {
            int want = blocks[i];
            gui.set(11 + i * 2, Gui.item(i == 2 ? Material.CAKE : Material.COOKIE, "<pri><bold>" + labels[i],
                    "<mut>aus dem Inventar", want == Integer.MAX_VALUE ? "" : "<mut>Kosten: <acc>" + want * cost + " 🍪"), p -> {
                int n = Math.min(Math.min(want, open), Items.cookies(p) / cost);
                if (n <= 0) {
                    Msg.send(p, open <= 0 ? "<mut>Der Cube ist schon voll bezahlt." : "<bad>Du brauchst mindestens " + cost + " Kekse.");
                    return;
                }
                Items.take(p, Items.COOKIE, n * cost);
                addToCube(g, t, p, n, n * cost);
                baker(g, p);
            });
        }
        int fromAccount = Math.min(open, t.account / cost);
        gui.set(22, Gui.item(Material.GOLD_INGOT, "<ok><bold>Vom Team-Konto bezahlen", "<mut>Konto: <ok>" + t.account + " 🍪",
                "<mut>Reicht für <txt>" + fromAccount + " <mut>Blöcke"), fromAccount <= 0 ? null : p -> {
            int n = Math.min(g.openSlots(t), t.account / cost);
            if (n <= 0) return;
            t.account -= n * cost;
            addToCube(g, t, p, n, n * cost);
            baker(g, p);
        });
        gui.set(31, Gui.item(Material.BARRIER, "<bad>Schließen"), org.bukkit.entity.HumanEntity::closeInventory);
        gui.open(viewer);
    }

    private static void addToCube(Game g, TeamState t, Player p, int blocks, int cookies) {
        t.queue += blocks;
        g.achieve(p, Achievement.APPRENTICE, cookies);
        g.achieve(p, Achievement.MASTER_BAKER, cookies);
        int[] rs = g.roundStats.get(p.getUniqueId());
        if (rs != null) rs[3] += blocks;
        g.plugin.stats().add(p.getUniqueId(), p.getName(), "blocks", blocks);
        g.quest(p, de.crafterteam.cookies.stats.Quests.Type.DELIVER, blocks);
        g.teamMessage(t, "<pri>" + Msg.esc(p.getName()) + " <mut>gibt dem Bäcker <acc>" + cookies + " 🍪 <dim>(+" + blocks + " Blöcke)");
        de.crafterteam.cookies.util.Sfx.DELIVER.play(p);
        if (g.tutorial != null) g.tutorial.event(p, Tutorial.Step.BAKER);
        g.updateCubeLabel(t);
        g.updateBar(t);
    }

    // ── Netherstern: Fortschritte & Übersicht ────────────────────────

    public static void info(Game g, Player viewer) {
        Gui gui = new Gui(5, "<logo> <dim>» <acc>Fortschritte").frame();
        int[] slots = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25};
        int i = 0;
        for (Achievement a : Achievement.values()) {
            int have = g.progressOf(viewer, a);
            boolean done = have >= a.goal();
            ItemStack it = Gui.item(a.icon(), (done ? "<ok><bold>✔ " : "<acc><bold>") + a.displayName(), "<mut>" + a.desc(),
                    Msg.bar(have / (double) a.goal(), 12, done ? "ok" : "acc") + " <txt>" + have + "<dim>/" + a.goal(), "<mut>Belohnung: <acc>" + a.reward() + " 🍪");
            gui.set(slots[i++], done ? Gui.glow(it) : it, null);
        }
        int col = 28;
        for (TeamState t : g.teams.values()) {
            if (col > 34) break;
            gui.set(col++, Gui.item(t.color.wool(), t.color.colored() + " <txt>" + t.percent() + "%",
                    Msg.bar(t.progress(), 16, "acc"), "<mut>Spieler: <txt>" + t.members.size(), "<mut>Maschinen: <txt>" + t.machines.size()), null);
        }
        gui.set(39, Gui.item(Material.WRITABLE_BOOK, "<acc><bold>Quests", "<mut>Tages- & Wochenaufgaben"), p -> quests(g.plugin, p));
        gui.set(41, Gui.item(Material.RED_BANNER, "<bad><bold>Spieler melden", "<mut>Cheater, Teaming, Beleidigung …",
                "<dim>Ein Replay der letzten 60 s geht ans Team"), p -> report(g, p));
        gui.open(viewer);
    }

    // ── Lobby ────────────────────────────────────────────────────────

    public static void teams(Game g, Player viewer) {
        int rows = g.teams.size() > 7 ? 4 : 3;
        Gui gui = new Gui(rows, "<dim>» <pri>Team wählen").frame();
        int slot = 10;
        for (TeamState t : g.teams.values()) {
            if (slot % 9 == 8) slot += 2;
            List<String> names = new ArrayList<>();
            g.chosen.forEach((id, c) -> {
                if (c == t.color) {
                    Player p = org.bukkit.Bukkit.getPlayer(id);
                    if (p != null) names.add("<txt>" + Msg.esc(p.getName()));
                }
            });
            names.add(0, "<mut>" + names.size() + "/" + g.variant.teamSize() + " Spieler");
            gui.set(slot++, Gui.item(t.color.wool(), t.color.colored(), names.toArray(String[]::new)), p -> {
                g.chooseTeam(p, t.color);
                p.closeInventory();
            });
        }
        gui.open(viewer);
    }

    public static void howTo(Player p) {
        String[] l = {
                "<dim>━━━━━━━━━━━━━━━━━━━━━━━━━━━━",
                "  <logo> <dim>| <mut>So geht's",
                "  <acc>1. <mut>In der Mitte & auf den Lichtungen fallen <acc>Kekse <mut>von selbst – hinlaufen & einsammeln",
                "  <acc>2. <mut>Kekse dem <pri>Meister Bäcker <mut>geben → Krümel füllt euren <pri>Cube",
                "  <acc>3. <mut>Wer den Cube zuerst <acc>komplett <mut>füllt, gewinnt",
                "  <ok>Bankier<mut>: Kekse sicher aufs Team-Konto (beim Tod verlierst du alle im Inventar!)",
                "  <acc>Händler<mut>: Waffen, Blöcke & <acc>Maschinen <mut>(produzieren Kekse – Gegner können klauen)",
                "  <info>Hexe<mut>: Team-Upgrades · <bad>Feinde können euren Cube abbauen!",
                "<dim>━━━━━━━━━━━━━━━━━━━━━━━━━━━━"};
        for (String s : l) p.sendMessage(Msg.mm(s));
    }

    static void open(Game g, Player p, Role r) {
        switch (r) {
            case HAENDLER -> shop(g, p, 0);
            case HEXE -> witch(g, p);
            case BANKIER -> bank(g, p);
            case BAECKER -> baker(g, p);
        }
    }

    // ── Start-Kits ───────────────────────────────────────────────────

    public static void kits(Game g, Player viewer) {
        Gui gui = new Gui(3, "<dim>» <acc>Start-Kit wählen").frame();
        int slot = 11;
        StartKit cur = g.kits.get(viewer.getUniqueId());
        for (StartKit k : StartKit.values()) {
            ItemStack it = Gui.item(k.icon(), (k == cur ? "<ok><bold>✔ " : "<acc><bold>") + k.displayName(), "<mut>" + k.desc(), "",
                    k == cur ? "<ok>Ausgewählt" : "<acc>» Wählen");
            gui.set(slot++, k == cur ? Gui.glow(it) : it, p -> {
                g.chooseKit(p, k);
                p.closeInventory();
            });
        }
        gui.open(viewer);
    }

    // ── Zuschauer ────────────────────────────────────────────────────

    public static void spectatorTeleporter(Game g, Player viewer) {
        Gui gui = new Gui(5, "<dim>» <acc>Teleporter").frame();
        int slot = 10;
        for (TeamState t : g.teams.values()) {
            for (Player p : g.members(t)) {
                if (slot > 34) break;
                if (slot % 9 == 8) slot += 2;
                gui.set(slot++, Gui.head(p, t.color.tag() + "<bold>" + Msg.esc(p.getName()),
                        "<mut>Team " + t.color.colored(), "<mut>Kekse: <acc>" + Items.cookies(p),
                        "<mut>Leben: <bad>" + (int) Math.ceil(p.getHealth()) + " ❤", "", "<acc>» Hinfliegen"), v -> {
                    v.closeInventory();
                    if (p.isOnline() && p.getWorld().equals(v.getWorld())) v.teleport(p.getLocation().add(0, 2, 0));
                });
            }
        }
        if (slot == 10) gui.set(22, Gui.item(Material.BARRIER, "<mut>Niemand im Spiel"), null);
        gui.open(viewer);
    }

    public static void spectatorTeams(Game g, Player viewer) {
        Gui gui = new Gui(3, "<dim>» <info>Basen & Cubes").frame();
        int slot = 10;
        for (TeamState t : g.teams.values()) {
            if (slot % 9 == 8) slot += 2;
            gui.set(slot++, Gui.item(t.color.wool(), t.color.colored() + " <txt>" + t.percent() + "%",
                    Msg.bar(t.progress(), 16, "acc"), "<mut>Spieler: <txt>" + t.members.size() + " <dim>| <mut>Maschinen: <txt>" + t.machines.size(),
                    "<mut>Konto: <ok>" + t.account, "", "<acc>» Zum Cube"), v -> {
                v.closeInventory();
                int[] c = t.base.cubeCells.get(t.base.cubeCells.size() / 2);
                org.bukkit.Location l = new org.bukkit.Location(g.world, c[0] + 0.5, c[1] + 6, c[2] - 6.5);
                l.setDirection(new org.bukkit.util.Vector(c[0] + 0.5, c[1], c[2] + 0.5).subtract(l.toVector()));
                v.teleport(l);
            });
        }
        gui.open(viewer);
    }

    // ── Statistiken ──────────────────────────────────────────────────

    public static void stats(de.crafterteam.cookies.CookiesPlugin plugin, Player viewer, org.bukkit.OfflinePlayer target) {
        de.crafterteam.cookies.stats.Stats.Entry e = plugin.stats().get(target.getUniqueId());
        int xp = e == null ? 0 : e.get("xp");
        int lvl = de.crafterteam.cookies.stats.Levels.level(xp);
        int from = de.crafterteam.cookies.stats.Levels.xpFor(lvl), to = de.crafterteam.cookies.stats.Levels.xpFor(lvl + 1);
        Gui gui = new Gui(4, "<dim>» <info>Stats <txt>" + Msg.esc(String.valueOf(target.getName()))).frame();
        gui.set(4, Gui.head(target, "<acc><bold>" + Msg.esc(String.valueOf(target.getName())),
                "<mut>Level <acc>" + lvl + " <dim>– " + de.crafterteam.cookies.stats.Levels.title(lvl),
                Msg.bar((xp - from) / (double) Math.max(1, to - from), 16, "acc") + " <txt>" + (xp - from) + "<dim>/" + (to - from) + " XP"), null);
        if (e == null) {
            gui.set(22, Gui.item(Material.BARRIER, "<mut>Noch keine Runden gespielt"), null);
            gui.open(viewer);
            return;
        }
        int games = Math.max(1, e.get("games"));
        Object[][] rows = {
                {Material.GOLD_BLOCK, "Siege", e.get("wins") + " <dim>(" + Math.round(e.get("wins") * 100.0 / games) + " %)"},
                {Material.CLOCK, "Runden", String.valueOf(e.get("games"))},
                {Material.IRON_SWORD, "Kills", String.valueOf(e.get("kills"))},
                {Material.SKELETON_SKULL, "Tode", String.valueOf(e.get("deaths"))},
                {Material.COOKIE, "Kekse gesammelt", String.valueOf(e.get("cookies"))},
                {Items.COOKIE_BLOCK, "Cube-Blöcke", String.valueOf(e.get("blocks"))},
                {Material.RAW_GOLD, "Kekse aus Quellen", String.valueOf(e.get("gold"))}};
        int[] slots = {19, 20, 21, 22, 23, 24, 25};
        for (int i = 0; i < rows.length; i++)
            gui.set(slots[i], Gui.item((Material) rows[i][0], "<mut>" + rows[i][1], "<txt><bold>" + rows[i][2]), null);
        gui.open(viewer);
    }

    // ── Maschinen-Ausbau ─────────────────────────────────────────────

    public static void machine(Game g, Player viewer, Machine m) {
        Gui gui = new Gui(3, "<dim>» <acc>" + m.type.displayName() + " <dim>Stufe " + m.level).frame();
        int cost = m.upgradeCost();
        int perRun = (int) Math.round(m.type.amount() * (1 + 0.5 * (m.level - 1)));
        gui.set(11, Gui.item(m.type.icon(), "<acc><bold>" + m.type.displayName() + " " + "★".repeat(m.level),
                "<mut>Produziert <txt>" + perRun + " <mut>Kekse alle " + m.type.interval() + " s",
                "<mut>Im Speicher: <acc>" + m.stored), null);
        gui.set(15, Gui.item(cost < 0 ? Material.NETHER_STAR : Material.ANVIL, cost < 0 ? "<ok><bold>Voll ausgebaut" : "<acc><bold>Ausbauen auf Stufe " + (m.level + 1),
                cost < 0 ? "<mut>Mehr geht nicht." : "<mut>+50 % Produktion", cost < 0 ? "" : "<mut>Kosten: <acc>" + cost + " 🍪"), cost < 0 ? null : p -> {
            if (g.state != Game.State.RUNNING || g.team(p) != m.owner || !m.built()) return;
            int c = m.upgradeCost();
            if (c < 0 || !pay(g, p, c)) return;
            m.level++;
            m.updateLabel();
            p.playSound(p.getLocation(), Sound.BLOCK_ANVIL_USE, 0.7f, 1.4f);
            g.teamMessage(m.owner, "<acc>" + Msg.esc(p.getName()) + " <mut>baut die " + m.type.displayName() + " auf <txt>Stufe " + m.level + " <mut>aus.");
            machine(g, p, m);
        });
        gui.open(viewer);
    }

    // ── Kartenabstimmung ─────────────────────────────────────────────

    public static void vote(Game g, Player viewer) {
        List<Game.Variant> all = g.plugin.games().variants();
        Gui gui = new Gui(all.size() > 7 ? 5 : 4, "<dim>» <acc>Map-Abstimmung").frame();
        int slot = 10;
        String mine = g.votes.get(viewer.getUniqueId());
        for (Game.Variant v : all) {
            if (slot > 34) break;
            if (slot % 9 == 8) slot += 2;
            boolean chosen = v.name().equals(mine);
            Material icon = switch (v.theme()) {
                case CANDY -> Material.CHERRY_SAPLING;
                case WINTER -> Material.SNOW_BLOCK;
                default -> Material.GRASS_BLOCK;
            };
            int votes = g.votesFor(v);
            ItemStack it = Gui.item(new ItemStack(icon, Math.max(1, Math.min(64, votes))), (chosen ? "<ok><bold>✔ " : "<acc><bold>") + v.label(),
                    "<mut>Landschaft: <txt>" + v.theme().displayName(),
                    "<mut>Teams: <txt>" + v.teams() + " × " + v.teamSize() + " Spieler",
                    v.mode() == Game.Mode.KING ? "<#FFD166>Königreich: haltet die Mitte!" : v.rush() ? "<acc>Keks-Rush: 15 Min., alles doppelt so schnell" : "<mut>Modus: <txt>Klassisch",
                    de.crafterteam.cookies.stats.MapRatings.stars(g.plugin.ratings().average(v.name())),
                    "", "<mut>Stimmen: <acc>" + votes, chosen ? "<ok>Deine Stimme" : "<acc>» Abstimmen");
            gui.set(slot++, chosen ? Gui.glow(it) : it, p -> {
                g.vote(p, v);
                vote(g, p);
            });
        }
        if (g.botVotingOpen()) {
            int last = (all.size() > 7 ? 5 : 4) * 9 - 9;
            Boolean mineBot = g.botVotes.get(viewer.getUniqueId());
            boolean on = g.botsEnabled();
            ItemStack yes = Gui.item(Material.ARMOR_STAND, (Boolean.TRUE.equals(mineBot) ? "<ok><bold>✔ " : "<ok><bold>") + "Mit Bots",
                    "<mut>Leere Teams werden mit Bots aufgefüllt,", "<mut>bei zu wenig Spielern startet es trotzdem.", "",
                    "<mut>Stimmen: <acc>" + g.botVotes(true), on ? "<ok>Aktuell: mit Bots" : "");
            ItemStack no = Gui.item(Material.BARRIER, (Boolean.FALSE.equals(mineBot) ? "<bad><bold>✔ " : "<bad><bold>") + "Ohne Bots",
                    "<mut>Nur echte Spieler.", "", "<mut>Stimmen: <acc>" + g.botVotes(false), on ? "" : "<bad>Aktuell: ohne Bots");
            gui.set(last + 3, Boolean.TRUE.equals(mineBot) ? Gui.glow(yes) : yes, p -> {
                g.voteBots(p, true);
                vote(g, p);
            });
            String lvl = g.botLevel();
            String[] levels = {"leicht", "mittel", "schwer"};
            String mineLvl = g.botLevelVotes.get(viewer.getUniqueId());
            int idx = java.util.Arrays.asList(levels).indexOf(mineLvl == null ? lvl : mineLvl);
            String nextLvl = levels[(Math.max(0, idx) + 1) % levels.length];
            gui.set(last + 4, Gui.item(lvl.equals("schwer") ? Material.NETHERITE_SWORD : lvl.equals("leicht") ? Material.WOODEN_SWORD : Material.IRON_SWORD,
                    "<acc><bold>Bot-Stärke: " + lvl, "<mut>Leicht: langsamer, weniger Schaden", "<mut>Schwer: schneller, greift öfter an",
                    "", "<mut>Deine Stimme: <txt>" + (mineLvl == null ? "–" : mineLvl), "<acc>» Klick: " + nextLvl), p -> {
                g.voteBotLevel(p, nextLvl);
                vote(g, p);
            });
            gui.set(last + 5, Boolean.FALSE.equals(mineBot) ? Gui.glow(no) : no, p -> {
                g.voteBots(p, false);
                vote(g, p);
            });
        }
        gui.open(viewer);
    }

    // ── Kosmetik-Shop ────────────────────────────────────────────────

    public static void cosmetics(de.crafterteam.cookies.CookiesPlugin plugin, Player viewer, Cosmetic.Category cat) {
        plugin.coins().balance(viewer, bal -> {
            if (!viewer.isOnline()) return;
            Gui gui = new Gui(5, "<dim>» <ok>Kosmetik <dim>· <txt>" + cat.name).frame();
            int i = 1;
            for (Cosmetic.Category c : Cosmetic.Category.values()) {
                ItemStack it = Gui.item(c.icon, (c == cat ? "<ok><bold>" : "<mut>") + c.name);
                gui.set(1 + (i++ - 1) * 2, c == cat ? Gui.glow(it) : it, p -> cosmetics(plugin, p, c));
            }
            Cosmetic sel = Cosmetic.selected(plugin, viewer, cat);
            int slot = 19;
            for (Cosmetic c : Cosmetic.values()) {
                if (c.category != cat) continue;
                boolean owned = c.owned(plugin, viewer);
                boolean active = c == sel;
                ItemStack it = Gui.item(c.icon, (active ? "<ok><bold>✔ " : owned ? "<txt><bold>" : "<acc><bold>") + c.displayName,
                        owned ? (active ? "<ok>Ausgewählt <dim>(Klick: ablegen)" : "<mut>Gekauft <dim>– Klick: auswählen")
                                : c.price < 0 ? "<pri>Nur im Battlepass" : "<mut>Preis: <acc>" + c.price + " Coins",
                        owned || c.price < 0 ? "" : bal >= c.price ? "<ok>» Klick: kaufen" : "<bad>Zu wenig Coins");
                gui.set(slot++, active ? Gui.glow(it) : it, p -> {
                    if (c.owned(plugin, p)) {
                        Cosmetic.select(plugin, p, cat, c == Cosmetic.selected(plugin, p, cat) ? null : c);
                        cosmetics(plugin, p, cat);
                        return;
                    }
                    if (c.price < 0) {
                        Msg.send(p, "<mut>Das gibt es nur im <acc>Battlepass<mut>.");
                        return;
                    }
                    plugin.coins().spend(p, c.price, ok -> {
                        if (!p.isOnline()) return;
                        if (!ok) {
                            Msg.send(p, "<bad>Nicht genug Coins.");
                            return;
                        }
                        c.unlock(plugin, p);
                        Cosmetic.select(plugin, p, cat, c);
                        Msg.send(p, "<ok>Gekauft: <txt>" + c.displayName);
                        p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.4f);
                        cosmetics(plugin, p, cat);
                    });
                });
            }
            gui.set(40, Gui.item(Material.SUNFLOWER, "<acc><bold>" + (bal < 0 ? "?" : bal) + " Coins",
                    plugin.coins().shared() ? "<mut>Gemeinsames Lobby-Guthaben" : "<mut>Cookies-Coins (Runden, Siege, Kills)"), null);
            gui.open(viewer);
        });
    }

    // ── Ranked & Saison ──────────────────────────────────────────────

    public static void ranked(de.crafterteam.cookies.CookiesPlugin plugin, Player viewer) {
        plugin.ranked().check(viewer);
        int elo = plugin.ranked().elo(viewer.getUniqueId());
        de.crafterteam.cookies.stats.Ranked.Tier tier = de.crafterteam.cookies.stats.Ranked.tier(elo);
        de.crafterteam.cookies.stats.Stats.Entry me = plugin.stats().get(viewer.getUniqueId());
        int season = de.crafterteam.cookies.stats.Ranked.season();
        Gui gui = new Gui(5, "<dim>» <acc>Ranked · Saison " + de.crafterteam.cookies.stats.Ranked.seasonName(season)).frame();
        gui.set(4, Gui.item(Material.CLOCK, "<acc><bold>Saison " + de.crafterteam.cookies.stats.Ranked.seasonName(season),
                "<mut>Endet in <txt>" + de.crafterteam.cookies.stats.Ranked.daysLeft() + " Tagen",
                "<mut>Belohnung nach höchstem Rang,", "<mut>danach rückt die Elo halb zur 1000 zurück."), null);
        gui.set(11, Gui.head(viewer, "<pri><bold>Dein Rang: " + tier.colored(), "<mut>Elo: <txt>" + elo,
                "<mut>Saison-Hoch: <txt>" + (me == null ? elo : Math.max(elo, me.get("season_peak"))),
                "<mut>Belohnung jetzt: <acc>" + plugin.getConfig().getInt("ranked.season-rewards." + tier.name().toLowerCase(), 0) + " Coins"), null);
        if (me != null && me.get("season_last") > 0) {
            gui.set(15, Gui.item(Material.BOOK, "<mut>Letzte Saison", "<txt>" + de.crafterteam.cookies.stats.Ranked.seasonName(me.get("season_last")),
                    "<mut>Höchster Rang: " + de.crafterteam.cookies.stats.Ranked.tier(me.get("season_last_peak")).colored()), null);
        }
        List<de.crafterteam.cookies.stats.Stats.Entry> top = plugin.ranked().top(10);
        int[] slots = {19, 20, 21, 22, 23, 24, 25, 28, 29, 30};
        for (int i = 0; i < top.size() && i < slots.length; i++) {
            de.crafterteam.cookies.stats.Stats.Entry e = top.get(i);
            gui.set(slots[i], Gui.head(org.bukkit.Bukkit.getOfflinePlayer(e.id()), "<acc>#" + (i + 1) + " <txt>" + Msg.esc(e.name()),
                    "<mut>Elo: <txt>" + e.get("elo"), de.crafterteam.cookies.stats.Ranked.tier(e.get("elo")).colored()), null);
        }
        List<String> rewards = new ArrayList<>();
        for (de.crafterteam.cookies.stats.Ranked.Tier t : de.crafterteam.cookies.stats.Ranked.Tier.values())
            rewards.add(t.colored() + " <dim>ab " + t.min + " <mut>→ <acc>" + plugin.getConfig().getInt("ranked.season-rewards." + t.name().toLowerCase(), 0) + " Coins");
        gui.set(32, Gui.item(Material.GOLD_INGOT, "<acc><bold>Ränge & Belohnungen", rewards.toArray(String[]::new)), null);
        gui.set(34, Gui.item(Material.PLAYER_HEAD, "<info><bold>Deine Statistiken"), p -> stats(plugin, p, p));
        gui.open(viewer);
    }

    // ── Quests ───────────────────────────────────────────────────────

    public static void quests(de.crafterteam.cookies.CookiesPlugin plugin, Player viewer) {
        List<de.crafterteam.cookies.stats.Quests.Entry> list = plugin.quests().list(viewer);
        Gui gui = new Gui(4, "<dim>» <acc>Quests").frame();
        gui.set(4, Gui.item(Material.CLOCK, "<acc><bold>Quests", "<mut>Tagesquests: neu ab Mitternacht",
                "<mut>Wochenquests: neu ab Montag", "<mut>Belohnung sofort beim Abschluss"), null);
        int[] daily = {11, 13, 15};
        int[] weekly = {21, 23};
        int d = 0, w = 0;
        for (de.crafterteam.cookies.stats.Quests.Entry e : list) {
            int slot = e.weekly() ? weekly[Math.min(w++, 1)] : daily[Math.min(d++, 2)];
            ItemStack it = Gui.item(e.def().type().icon, (e.done() ? "<ok><bold>✔ " : "<acc><bold>") + (e.weekly() ? "Woche: " : "Heute: ") + e.def().text(),
                    Msg.bar(e.progress() / (double) e.def().goal(), 14, e.done() ? "ok" : "acc") + " <txt>" + e.progress() + "<dim>/" + e.def().goal(),
                    "<mut>Belohnung: <acc>" + e.def().coins() + " Coins <dim>+ " + e.def().xp() + " XP", e.done() ? "<ok>Erledigt" : "");
            gui.set(slot, e.done() ? Gui.glow(it) : it, null);
        }
        gui.open(viewer);
    }

    // ── Clan-Kriege ──────────────────────────────────────────────────

    public static void clans(de.crafterteam.cookies.CookiesPlugin plugin, Player viewer) {
        Gui gui = new Gui(4, "<dim>» <bad>Clan-Kriege").frame();
        de.crafterteam.cookies.net.LobbyDb.Clan mine = plugin.lobbyDb().clan(viewer.getUniqueId());
        gui.set(4, Gui.item(Material.RED_BANNER, "<bad><bold>Clan-Kriege", "<mut>Spielen zwei Teams, die komplett aus",
                "<mut>verschiedenen Clans bestehen, gegeneinander,", "<mut>zählt die Runde für die Clan-Rangliste.", "",
                mine == null ? "<mut>Du bist in keinem Clan <dim>(/clan)" : "<mut>Dein Clan: <txt>[" + Msg.esc(mine.tag()) + "] " + Msg.esc(mine.name())), null);
        List<de.crafterteam.cookies.net.LobbyDb.ClanStat> top = plugin.lobbyDb().clanTop();
        int[] slots = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21};
        for (int i = 0; i < top.size() && i < slots.length; i++) {
            de.crafterteam.cookies.net.LobbyDb.ClanStat c = top.get(i);
            boolean own = mine != null && mine.id().equals(c.id());
            ItemStack it = Gui.item(i == 0 ? Material.GOLD_BLOCK : i == 1 ? Material.IRON_BLOCK : i == 2 ? Material.COPPER_BLOCK : Material.WHITE_BANNER,
                    "<acc>#" + (i + 1) + " <txt>[" + Msg.esc(c.tag()) + "] " + Msg.esc(c.name()), "<mut>Clan-Elo: <acc>" + c.elo(),
                    "<mut>Siege: <txt>" + c.wins() + " <dim>/ " + c.games() + " Kriege");
            gui.set(slots[i], own ? Gui.glow(it) : it, null);
        }
        if (top.isEmpty()) gui.set(22, Gui.item(Material.BARRIER, plugin.lobbyDb().clansAvailable() ? "<mut>Noch keine Clan-Kriege" : "<mut>Braucht die LobbySystem-Datenbank"), null);
        plugin.lobbyDb().refreshClanTop();
        gui.open(viewer);
    }

    // ── Melden ───────────────────────────────────────────────────────

    public static void report(Game g, Player viewer) {
        Gui gui = new Gui(5, "<dim>» <bad>Spieler melden").frame();
        int slot = 10;
        for (Player p : g.players()) {
            if (p.equals(viewer) || g.isSpectator(p)) continue;
            if (slot > 34) break;
            if (slot % 9 == 8) slot += 2;
            TeamState t = g.team(p);
            gui.set(slot++, Gui.head(p, (t == null ? "<txt>" : t.color.tag()) + "<bold>" + Msg.esc(p.getName()), "<bad>» Melden"), v -> reportReason(g, v, p));
        }
        if (slot == 10) gui.set(22, Gui.item(Material.BARRIER, "<mut>Niemand zum Melden"), null);
        gui.open(viewer);
    }

    public static void reportReason(Game g, Player viewer, Player target) {
        List<String> reasons = g.plugin.reports().reasons();
        Gui gui = new Gui(3, "<dim>» <bad>Grund: <txt>" + Msg.esc(target.getName())).frame();
        Material[] icons = {Material.DIAMOND_SWORD, Material.LEAD, Material.SPIDER_EYE, Material.PAPER, Material.BOOK, Material.OAK_SIGN, Material.BARRIER, Material.NAME_TAG};
        int slot = 10;
        for (int i = 0; i < reasons.size() && slot <= 16; i++) {
            String r = reasons.get(i);
            gui.set(slot++, Gui.item(icons[i % icons.length], "<bad><bold>" + Msg.esc(r), "<mut>Klick: " + Msg.esc(target.getName()) + " melden"), v -> {
                v.closeInventory();
                if (target.isOnline()) g.plugin.reports().submit(v, target, r);
            });
        }
        gui.open(viewer);
    }

    // ── Lobby-Menü (Netherstern) ─────────────────────────────────────

    public static void hub(Game g, Player viewer) {
        de.crafterteam.cookies.CookiesPlugin plugin = g.plugin;
        Gui gui = new Gui(5, "<dim>» <acc>Cookies-Menü").frame();
        de.crafterteam.cookies.stats.Stats.Entry se = plugin.stats().get(viewer.getUniqueId());
        int open = plugin.quests().openDaily(viewer);
        // Reihe 1: Fortschritt
        gui.set(10, Gui.head(viewer, "<info><bold>Statistiken & Rang", "<mut>Elo, Saison, Top 10"), p -> ranked(plugin, p));
        gui.set(12, Gui.item(Material.WRITABLE_BOOK, "<acc><bold>Quests", open > 0 ? "<acc>" + open + " Tagesquest" + (open > 1 ? "s" : "") + " offen" : "<ok>Heute alles erledigt",
                "<mut>Coins & XP"), p -> quests(plugin, p));
        gui.set(14, Gui.item(Material.EMERALD, "<ok><bold>Kosmetik-Shop", "<mut>Kill-Effekte, Spuren, Siegestänze"),
                p -> cosmetics(plugin, p, Cosmetic.Category.KILL));
        gui.set(16, Gui.item(Material.RED_BANNER, "<bad><bold>Clan-Kriege", "<mut>Clan-Rangliste"), p -> clans(plugin, p));
        // Reihe 2: Spielen & Hilfe
        gui.set(20, Gui.item(Material.GOLDEN_SWORD, "<bad><bold>Keks-Duell", "<mut>1 gegen 1 – Warteschlange", "<dim>Herausfordern: /cookies duell <Spieler>"), p -> {
            p.closeInventory();
            plugin.games().duelQueue(p);
        });
        boolean tutDone = se != null && se.get("tutorial_done") > 0;
        gui.set(22, Gui.item(Material.LIGHT, "<pri><bold>Tutorial", tutDone ? "<ok>Schon geschafft – nochmal üben" : "<acc>Geführte Proberunde"), p -> {
            p.closeInventory();
            plugin.games().tutorial(p);
        });
        gui.set(24, Gui.item(Material.BOOK, "<acc><bold>So geht Cookies", "<mut>Regeln & Tipps"), p -> howTo(p));
        // Reihe 3: Fortschritt & Runden
        gui.set(28, Gui.item(Material.NETHER_STAR, "<acc><bold>Battlepass", "<mut>Stufe <txt>" + plugin.battlepass().tier(viewer) + "<dim>/" + de.crafterteam.cookies.stats.Battlepass.TIERS),
                p -> battlepass(plugin, p, (plugin.battlepass().tier(p)) / 7));
        gui.set(30, Gui.item(Material.NAME_TAG, "<acc><bold>Titel", "<mut>Vor deinem Namen im Tab & Chat"), p -> titles(plugin, p));
        gui.set(32, Gui.item(Material.EXPERIENCE_BOTTLE, "<acc><bold>Prestige", "<mut>Ab Level " + plugin.levels().prestigeLevel()), p -> prestige(plugin, p));
        gui.set(34, Gui.item(Material.COMPASS, "<acc><bold>Runde wechseln", "<mut>" + plugin.games().lobbies().size() + " Lobbys offen"), p -> lobbies(plugin, p));
        boolean musicOff = se != null && se.get("music_off") > 0;
        gui.set(40, Gui.item(musicOff ? Material.MUSIC_DISC_11 : Material.MUSIC_DISC_CAT, "<info><bold>Lobby-Musik: " + (musicOff ? "<bad>aus" : "<ok>an"),
                "<mut>Klick: umschalten"), p -> {
            p.performCommand("cookies musik");
            hub(g, p);
        });
        gui.open(viewer);
    }

    // ── Klassen ──────────────────────────────────────────────────────

    public static void classes(Game g, Player viewer) {
        Gui gui = new Gui(3, "<dim>» <info>Klasse wählen").frame();
        GameClass cur = g.gameClass(viewer);
        int slot = 10;
        for (GameClass c : GameClass.values()) {
            ItemStack it = Gui.item(c.icon(), (c == cur ? "<ok><bold>✔ " : "<info><bold>") + c.displayName(), "<mut>" + c.desc(), "",
                    c == cur ? "<ok>Ausgewählt" : "<acc>» Klick: wählen");
            gui.set(slot, c == cur ? Gui.glow(it) : it, p -> {
                g.chooseClass(p, c);
                p.closeInventory();
            });
            slot += 2;
        }
        gui.open(viewer);
    }

    // ── Ping-Rad (Taste F) ───────────────────────────────────────────

    public static void pingWheel(Game g, Player viewer) {
        Gui gui = new Gui(1, "<dim>» <acc>Ping ans Team <dim>(dahin, wo du hinschaust)");
        Object[][] opts = {{1, Material.RED_CONCRETE, "<bad><bold>⚔ Angriff hier", "attack"}, {3, Material.YELLOW_CONCRETE, "<acc><bold>🆘 Hilfe!", "help"},
                {5, Material.COOKIE, "<pri><bold>🍪 Kekse hier", "cookies"}, {7, Material.BLUE_CONCRETE, "<info><bold>🛡 Verteidigen", "defend"}};
        for (Object[] o : opts) {
            String kind = (String) o[3];
            gui.set((Integer) o[0], Gui.item((Material) o[1], (String) o[2], "<mut>Klick: Marker fürs Team"), p -> {
                p.closeInventory();
                g.features.ping(p, kind);
            });
        }
        gui.open(viewer);
    }

    // ── Titel ────────────────────────────────────────────────────────

    public static void titles(de.crafterteam.cookies.CookiesPlugin plugin, Player viewer) {
        de.crafterteam.cookies.stats.Titles tt = plugin.titles();
        de.crafterteam.cookies.stats.Titles.Title sel = tt.selected(viewer);
        Gui gui = new Gui(4, "<dim>» <acc>Titel").frame();
        int[] slots = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25};
        int i = 0;
        for (de.crafterteam.cookies.stats.Titles.Title t : de.crafterteam.cookies.stats.Titles.Title.values()) {
            if (i >= slots.length) break;
            boolean ok = tt.unlocked(viewer, t);
            int prog = Math.min(t.goal, tt.progress(viewer, t));
            ItemStack it = Gui.item(ok ? t.icon : Material.GRAY_DYE, (t == sel ? "<ok><bold>✔ " : "") + t.tag(), "<mut>" + t.desc,
                    ok ? "" : Msg.bar(prog / (double) t.goal, 12, "acc") + " <txt>" + prog + "<dim>/" + t.goal,
                    ok ? (t == sel ? "<ok>Getragen <dim>(Klick: ablegen)" : "<acc>» Klick: tragen") : "<bad>Noch gesperrt");
            gui.set(slots[i++], t == sel ? Gui.glow(it) : it, p -> {
                if (!tt.unlocked(p, t)) return;
                tt.select(p, t == tt.selected(p) ? null : t);
                titles(plugin, p);
            });
        }
        gui.open(viewer);
    }

    // ── Battlepass ───────────────────────────────────────────────────

    public static void battlepass(de.crafterteam.cookies.CookiesPlugin plugin, Player viewer, int page) {
        de.crafterteam.cookies.stats.Battlepass bp = plugin.battlepass();
        int tier = bp.tier(viewer), xp = bp.xp(viewer), per = bp.xpPerTier();
        boolean prem = bp.premium(viewer);
        int pages = (de.crafterteam.cookies.stats.Battlepass.TIERS + 6) / 7;
        int pg = Math.max(0, Math.min(pages - 1, page));
        Gui gui = new Gui(5, "<dim>» <acc>Battlepass <dim>· Saison " + de.crafterteam.cookies.stats.Ranked.seasonName(de.crafterteam.cookies.stats.Ranked.season())).frame();
        gui.set(4, Gui.item(Material.NETHER_STAR, "<acc><bold>Stufe " + tier + "<dim>/" + de.crafterteam.cookies.stats.Battlepass.TIERS,
                tier >= de.crafterteam.cookies.stats.Battlepass.TIERS ? "<ok>Alles freigeschaltet!" : Msg.bar((xp % per) / (double) per, 14, "acc") + " <txt>" + (xp % per) + "<dim>/" + per + " XP",
                "<mut>XP gibt es für Runden, Siege, Kills & Quests", prem ? "<pri>Premium aktiv" : "<dim>Premium-Pfad: mit Rang"), null);
        gui.set(18, Gui.item(Material.LIME_DYE, "<ok>Kostenlos"), null);
        gui.set(27, Gui.item(prem ? Material.GOLD_INGOT : Material.GRAY_DYE, "<pri>Premium" + (prem ? "" : " <dim>(gesperrt)")), null);
        for (int i = 0; i < 7; i++) {
            int t = pg * 7 + i + 1;
            if (t > de.crafterteam.cookies.stats.Battlepass.TIERS) break;
            boolean reached = tier >= t;
            var f = de.crafterteam.cookies.stats.Battlepass.free(t);
            var pr = de.crafterteam.cookies.stats.Battlepass.premium(t);
            ItemStack fi = Gui.item(reached ? f.icon() : Material.GRAY_STAINED_GLASS_PANE, (reached ? "<ok>✔ " : "<mut>") + "Stufe " + t, f.text());
            ItemStack pi = Gui.item(reached && prem ? pr.icon() : Material.GRAY_STAINED_GLASS_PANE, (reached && prem ? "<ok>✔ " : "<mut>") + "Stufe " + t + " <pri>Premium", pr.text());
            gui.set(19 + i, reached ? Gui.glow(fi) : fi, null);
            gui.set(28 + i, reached && prem ? Gui.glow(pi) : pi, null);
        }
        if (pg > 0) gui.set(36, Gui.item(Material.ARROW, "<acc>« Zurück"), p -> battlepass(plugin, p, pg - 1));
        if (pg < pages - 1) gui.set(44, Gui.item(Material.ARROW, "<acc>Weiter »"), p -> battlepass(plugin, p, pg + 1));
        gui.set(40, Gui.item(Material.CLOCK, "<mut>Seite " + (pg + 1) + "/" + pages), null);
        gui.open(viewer);
    }

    // ── Prestige ─────────────────────────────────────────────────────

    public static void prestige(de.crafterteam.cookies.CookiesPlugin plugin, Player viewer) {
        var lv = plugin.levels();
        int level = lv.level(viewer), need = lv.prestigeLevel(), pr = lv.prestige(viewer);
        Gui gui = new Gui(3, "<dim>» <acc>Prestige").frame();
        gui.set(11, Gui.item(Material.EXPERIENCE_BOTTLE, "<acc><bold>Level " + level, "<mut>Prestige ab Level <txt>" + need,
                level >= need ? "<ok>Bereit!" : Msg.bar(level / (double) need, 14, "acc")), null);
        gui.set(13, Gui.item(Material.NETHER_STAR, pr > 0 ? de.crafterteam.cookies.stats.Levels.prestigeSymbol(pr) + " <acc><bold>Prestige " + pr : "<mut>Noch kein Prestige",
                "<mut>Nächstes Symbol: " + de.crafterteam.cookies.stats.Levels.prestigeSymbol(pr + 1)), null);
        if (level >= need) {
            gui.set(15, Gui.item(Material.LIME_CONCRETE, "<ok><bold>Prestige " + (pr + 1) + " aufsteigen", "<bad>Level wird auf 1 zurückgesetzt!",
                    "<mut>Belohnung: <acc>" + plugin.getConfig().getLong("prestige.reward-coins", 500) + " Coins <mut>+ Symbol", "", "<acc>» Klick: bestätigen"), p -> {
                p.closeInventory();
                plugin.levels().prestigeUp(p);
            });
        } else gui.set(15, Gui.item(Material.GRAY_CONCRETE, "<mut>Noch nicht bereit", "<mut>Erreiche Level " + need), null);
        gui.open(viewer);
    }

    // ── Lobby-Auswahl (mehrere Runden gleichzeitig) ──────────────────

    public static void lobbies(de.crafterteam.cookies.CookiesPlugin plugin, Player viewer) {
        List<Game> list = plugin.games().lobbies();
        Game mine = plugin.games().get(viewer);
        Gui gui = new Gui(3, "<dim>» <acc>Runde wählen").frame();
        int slot = 10;
        for (Game lg : list) {
            if (slot > 16) break;
            boolean here = lg == mine;
            String state = !lg.ready ? "<mut>Map wird gebaut …" : lg.state == Game.State.COUNTDOWN ? "<acc>Startet in " + lg.countdown() + " s" : "<mut>Wartet auf Spieler";
            double avg = plugin.ratings().average(lg.variant.name());
            ItemStack it = Gui.item(lg.variant.theme().icon(), (here ? "<ok><bold>✔ " : "<acc><bold>") + lg.variant.label(),
                    "<mut>Spieler: <txt>" + lg.playerCount() + "<dim>/" + lg.maxPlayers(), state, de.crafterteam.cookies.stats.MapRatings.stars(avg), "",
                    here ? "<ok>Du bist hier" : lg.playerCount() >= lg.maxPlayers() ? "<bad>Voll" : "<acc>» Klick: beitreten");
            gui.set(slot, here ? Gui.glow(it) : it, p -> {
                p.closeInventory();
                if (lg.playerCount() < lg.maxPlayers()) plugin.games().joinLobby(p, lg);
            });
            slot += 2;
        }
        gui.open(viewer);
    }
}
