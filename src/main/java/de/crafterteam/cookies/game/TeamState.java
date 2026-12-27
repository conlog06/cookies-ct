package de.crafterteam.cookies.game;

import de.crafterteam.cookies.map.MapGenerator;
import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.entity.TextDisplay;
import org.bukkit.entity.Villager;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Zustand eines Teams in der Runde. */
public final class TeamState {

    final TeamColor color;
    final MapGenerator.Base base;
    final Set<UUID> members = java.util.concurrent.ConcurrentHashMap.newKeySet();   // Chat liest asynchron
    final Map<Upgrade, Integer> upgrades = new EnumMap<>(Upgrade.class);
    final List<Machine> machines = new ArrayList<>();
    int account;          // Team-Konto (Bankier)
    int queue;            // bezahlte Cube-Blöcke, die der Lehrling noch setzen muss
    int filled;           // aktuell gefüllte Cube-Zellen
    int builderTicks;
    boolean halfAnnounced;
    long lastAttackWarn;
    BossBar bar;
    Villager helper;
    TextDisplay cubeLabel;
    final List<Trap> traps = new ArrayList<>();   // max. 3, die erste löst aus
    long trapReadyAt;                             // Cooldown zwischen zwei Fallen
    long shieldUntil;                             // Zuguss-Schild: Cube unverwundbar bis
    long shieldReadyAt;                           // Schild-Cooldown
    boolean bounty;                               // Kopfgeld (führendes Team)
    int comebackTicks;
    String lastBar, lastLabel;                    // zuletzt gesendete Texte (nur Änderungen senden)
    final List<int[]> history = new ArrayList<>();   // {Sekunde, Zelle, +1/-1} fürs Sieg-Replay
    final List<Bot> bots = new ArrayList<>();        // Bot-Mitspieler

    TeamState(TeamColor color, MapGenerator.Base base) {
        this.color = color;
        this.base = base;
    }

    public TeamColor color() { return color; }

    public int level(Upgrade u) {
        return upgrades.getOrDefault(u, 0);
    }

    public int cubeSize() {
        return base.cubeCells.size();
    }

    int kingPoints, kingGoal;   // Modus Keks-Königreich (kingGoal > 0)

    public double progress() {
        if (kingGoal > 0) return Math.min(1, kingPoints / (double) kingGoal);
        return cubeSize() == 0 ? 0 : filled / (double) cubeSize();
    }

    public int percent() {
        return (int) Math.floor(progress() * 100);
    }
}
