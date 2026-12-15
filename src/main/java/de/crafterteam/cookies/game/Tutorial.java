package de.crafterteam.cookies.game;

import de.crafterteam.cookies.util.Msg;
import de.crafterteam.cookies.util.Sfx;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import java.time.Duration;
import java.util.UUID;

/**
 * Geführte Tutorial-Runde: ein Spieler gegen einen passiven Bot, Schritt für Schritt durch alle NPCs.
 * Ein Partikel-Pfad zeigt immer zum nächsten Ziel.
 */
final class Tutorial {

    enum Step {
        COLLECT("Kekse sammeln", "Lauf in die <acc>Mitte<mut> – dort fallen Kekse von selbst. Sammle <acc>12 Kekse<mut>."),
        BAKER("Zum Bäcker", "Bring die Kekse zum <pri>Meister Bäcker<mut> in eurer Basis (Rechtsklick) – Krümel baut damit euren Cube."),
        BANK("Team-Konto", "Zahl Kekse beim <ok>Bankier<mut> ein. Dort sind sie sicher – im Inventar verlierst du sie beim Tod!"),
        MACHINE("Maschine bauen", "Kauf beim <acc>Händler<mut> eine <txt>Keks-Pflanze<mut> (Kategorie Maschinen) und stell sie per Rechtsklick auf den Boden."),
        WITCH("Team-Upgrade", "Kauf bei der <info>Hexe<mut> ein Upgrade – es gilt für euer ganzes Team."),
        RAID("Angriff!", "Lauf zum <bad>gegnerischen Cube<mut> und bau einen Keksblock ab. So bremst ihr die anderen Teams."),
        DONE("Geschafft", "");

        final String title, text;

        Step(String title, String text) {
            this.title = title;
            this.text = text;
        }
    }

    final Game g;
    final UUID player;
    Step step = Step.COLLECT;
    private final BossBar bar = BossBar.bossBar(Msg.mm(""), 0f, BossBar.Color.YELLOW, BossBar.Overlay.NOTCHED_6);
    private TeamState enemy;

    Tutorial(Game g, UUID player) {
        this.g = g;
        this.player = player;
    }

    Player p() {
        return Bukkit.getPlayer(player);
    }

    /** Nach dem Start: Gegner-Cube etwas füllen, ersten Schritt zeigen. */
    void begin() {
        Player p = p();
        if (p == null) return;
        for (TeamState t : g.teams.values()) if (t != g.team(p)) enemy = t;
        if (enemy != null) {
            int n = Math.min(15, enemy.cubeSize());
            for (int i = 0; i < n; i++) {
                int[] c = enemy.base.cubeCells.get(i);
                g.world.getBlockAt(c[0], c[1], c[2]).setType(Items.COOKIE_BLOCK, false);
            }
            enemy.filled = n;
            g.updateCubeLabel(enemy);
        }
        p.showBossBar(bar);
        Msg.send(p, "<acc><bold>Willkommen im Tutorial!</bold> <mut>Folge dem <acc>Partikel-Pfad<mut> – er zeigt immer zum nächsten Ziel.");
        show(p);
    }

    void stop() {
        Player p = p();
        if (p != null) p.hideBossBar(bar);
    }

    private void show(Player p) {
        int i = step.ordinal();
        bar.name(Msg.mm("<acc><bold>Tutorial " + (i + 1) + "/6</bold> <dim>| <txt>" + step.title));
        bar.progress(Math.min(1f, i / 6f));
        p.showTitle(Title.title(Msg.mm("<acc><bold>" + step.title), Msg.mm("<mut>Schritt " + (i + 1) + " von 6"),
                Title.Times.times(Duration.ofMillis(200), Duration.ofMillis(2200), Duration.ofMillis(400))));
        Msg.send(p, "<acc>" + (i + 1) + ". <mut>" + step.text);
        Sfx.QUEST.play(p);
        TeamState t = g.team(p);
        // Geschenke, damit jeder Schritt sofort machbar ist
        switch (step) {
            case BANK -> gift(p, 10);
            case MACHINE -> gift(p, MachineType.PFLANZE.price());
            case WITCH -> {
                int min = Integer.MAX_VALUE;
                for (Upgrade u : Upgrade.values()) if (u.cost(t == null ? 0 : t.level(u)) > 0) min = Math.min(min, u.cost(t == null ? 0 : t.level(u)));
                if (min != Integer.MAX_VALUE) gift(p, min);
            }
            default -> {
            }
        }
    }

    private void gift(Player p, int n) {
        Items.giveCookies(p, n);
        Msg.send(p, "<pri>Krümel <mut>schenkt dir <acc>" + n + " Kekse <mut>für diesen Schritt.");
    }

    /** Ein Spiel-Ereignis ist passiert (aus Menüs/Listener). */
    void event(Player p, Step s) {
        if (!p.getUniqueId().equals(player) || s != step) return;
        next(p);
    }

    private void next(Player p) {
        step = Step.values()[step.ordinal() + 1];
        if (step == Step.DONE) {
            finish(p);
            return;
        }
        show(p);
    }

    private void finish(Player p) {
        bar.progress(1f);
        bar.name(Msg.mm("<ok><bold>Tutorial geschafft!"));
        var e = g.plugin.stats().get(p.getUniqueId());
        boolean first = e == null || e.get("tutorial_done") <= 0;
        int reward = g.plugin.getConfig().getInt("tutorial.reward-coins", 100);
        p.showTitle(Title.title(Msg.mm("<ok><bold>Geschafft!"), Msg.mm("<mut>Du bist bereit für deine erste Runde"),
                Title.Times.times(Duration.ofMillis(300), Duration.ofSeconds(3), Duration.ofMillis(600))));
        Sfx.WIN.play(p);
        Msg.send(p, "<ok><bold>Tutorial abgeschlossen!</bold> <mut>Ziel im echten Spiel: euren Cube als Erste <acc>komplett <mut>füllen.");
        if (first) {
            g.plugin.stats().set(p.getUniqueId(), p.getName(), "tutorial_done", 1);
            g.plugin.coins().give(p, reward);
            if (reward > 0) Msg.send(p, "<acc>+" + reward + " Coins <mut>als Belohnung.");
        }
        Bukkit.getScheduler().runTaskLater(g.plugin, () -> {
            stop();
            if (g.state == Game.State.RUNNING) g.plugin.games().finishedTutorial(g);
        }, 100L);
    }

    /** Jede Sekunde: Ziel prüfen, Pfad zeigen. */
    void second() {
        Player p = p();
        if (p == null || step == Step.DONE) return;
        if (step == Step.COLLECT && Items.cookies(p) >= 12) {
            next(p);
            return;
        }
        Location target = target(p);
        if (target == null || g.respawning.contains(p.getUniqueId())) return;
        // Partikel-Pfad vom Spieler Richtung Ziel
        Location from = p.getLocation().add(0, 0.6, 0);
        Vector dir = target.toVector().subtract(from.toVector());
        double dist = dir.length();
        if (dist > 1.5) {
            dir.normalize();
            for (double d = 1.5; d < Math.min(dist, 14); d += 0.8)
                p.spawnParticle(Particle.WAX_ON, from.clone().add(dir.clone().multiply(d)), 1, 0, 0, 0, 0);
        }
        for (int y = 0; y < 6; y++) p.spawnParticle(Particle.END_ROD, target.clone().add(0, 0.5 + y * 0.6, 0), 1, 0.05, 0.05, 0.05, 0);
        p.sendActionBar(Msg.mm("<acc>" + step.title + " <dim>| <mut>Ziel: <txt>" + (int) dist + " Blöcke"));
    }

    private Location target(Player p) {
        TeamState t = g.team(p);
        if (t == null) return null;
        return switch (step) {
            case COLLECT -> g.centerSource();
            case BAKER -> t.base.npcs.get(Role.BAECKER);
            case BANK -> t.base.npcs.get(Role.BANKIER);
            case MACHINE -> hasMachineItem(p) ? t.base.spawn.clone().add(t.base.fx * 6, 0, t.base.fz * 6) : t.base.npcs.get(Role.HAENDLER);
            case WITCH -> t.base.npcs.get(Role.HEXE);
            case RAID -> {
                if (enemy == null) yield null;
                for (int i = enemy.base.cubeCells.size() - 1; i >= 0; i--) {
                    int[] c = enemy.base.cubeCells.get(i);
                    Block b = g.world.getBlockAt(c[0], c[1], c[2]);
                    if (b.getType() == Items.COOKIE_BLOCK) yield b.getLocation().add(0.5, 1, 0.5);
                }
                yield enemy.base.helper;
            }
            default -> null;
        };
    }

    private static boolean hasMachineItem(Player p) {
        for (org.bukkit.inventory.ItemStack it : p.getInventory().getStorageContents()) {
            String id = Items.id(it);
            if (id != null && id.startsWith("machine:")) return true;
        }
        return false;
    }

    static boolean isCookieBlock(Material m) {
        return m == Items.COOKIE_BLOCK;
    }
}
