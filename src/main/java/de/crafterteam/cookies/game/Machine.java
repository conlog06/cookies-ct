package de.crafterteam.cookies.game;

import de.crafterteam.cookies.util.Msg;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.entity.Display;
import org.bukkit.entity.TextDisplay;

import java.util.ArrayList;
import java.util.List;

/** Eine aufgestellte Maschine: baut sich auf, produziert Kekse in ihren Speicher. */
public final class Machine {

    final MachineType type;
    final TeamState owner;
    final Block origin;                  // Mitte, unterste Ebene
    final List<Block> blocks = new ArrayList<>();
    private final List<MachineType.Part> plan;
    private int placed;
    private double buildAcc;
    private double prodAcc;
    int stored;
    int storedBlocks;
    int level = 1;                       // Ausbau: Stufe 2 = +50 %, Stufe 3 = +100 %
    private TextDisplay label;
    private final java.util.Set<Block> blockSet = new java.util.HashSet<>();
    private String lastLabel;

    Machine(MachineType type, TeamState owner, Block origin) {
        this.type = type;
        this.owner = owner;
        this.origin = origin;
        this.plan = type.parts();
        for (MachineType.Part p : plan) blocks.add(origin.getRelative(p.x(), p.y(), p.z()));
        blockSet.addAll(blocks);
        Location l = origin.getLocation().add(0.5, type.height() + 0.6, 0.5);
        label = l.getWorld().spawn(l, TextDisplay.class, td -> {
            td.setBillboard(Display.Billboard.CENTER);
            td.setPersistent(false);
            td.text(Msg.mm("<mut>Baut auf …"));
        });
    }

    public boolean built() {
        return placed >= plan.size();
    }

    public boolean contains(Block b) {
        return blockSet.contains(b);
    }

    /** Pro Tick: Aufbau-Animation. */
    void tickBuild() {
        if (built()) return;
        buildAcc += plan.size() / (type.buildSeconds() * 20.0);
        while (buildAcc >= 1 && placed < plan.size()) {
            buildAcc -= 1;
            MachineType.Part p = plan.get(placed);
            Block b = blocks.get(placed);
            b.setType(p.m(), false);
            b.getWorld().spawnParticle(Particle.CLOUD, b.getLocation().add(0.5, 0.5, 0.5), 2, 0.2, 0.2, 0.2, 0.01);
            b.getWorld().playSound(b.getLocation(), Sound.BLOCK_STONE_PLACE, 0.4f, 1.4f);
            placed++;
        }
        if (built()) {
            origin.getWorld().playSound(origin.getLocation(), Sound.BLOCK_ANVIL_USE, 0.6f, 1.5f);
            updateLabel();
        } else {
            setLabel("<mut>" + type.displayName() + " <dim>baut auf … <txt>" + (placed * 100 / plan.size()) + "%");
        }
    }

    /** Pro Sekunde: produzieren. speed = 1 + Upgrade-Bonus. */
    int disabledUntil;   // Gewitter: bis zu dieser Spielsekunde keine Produktion

    void tickSecond(double speed, int cap, int now) {
        if (!built()) return;
        if (disabledUntil > now) {
            origin.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, origin.getLocation().add(0.5, type.height(), 0.5), 4, 0.4, 0.3, 0.4, 0);
            return;
        }
        prodAcc += speed;
        if (prodAcc < type.interval()) return;
        int amount = (int) Math.round(type.amount() * (1 + 0.5 * (level - 1)));
        while (prodAcc >= type.interval()) {   // schnelle Maschinen schaffen mehrere Durchgänge pro Sekunde
            prodAcc -= type.interval();
            if (stored < cap) stored = Math.min(cap, stored + amount);
            if (Math.random() < type.blockChance() && storedBlocks < 8) storedBlocks++;
        }
        origin.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, origin.getLocation().add(0.5, type.height(), 0.5), 4, 0.4, 0.3, 0.4, 0);
        updateLabel();
    }

    void updateLabel() {
        if (!built()) return;
        setLabel(owner.color.tag() + "<bold>" + type.displayName() + "</bold> <acc>" + "★".repeat(level) + "\n<acc>🍪 " + stored
                + (storedBlocks > 0 ? " <choc>▣ " + storedBlocks : "") + (stored == 0 ? "" : "\n<dim>Einsammeln: hinlaufen"));
    }

    private void setLabel(String text) {
        if (text.equals(lastLabel)) return;
        lastLabel = text;
        label.text(Msg.mm(text));
    }

    /** Preis für die nächste Ausbaustufe (-1 = max). */
    int upgradeCost() {
        return level >= 3 ? -1 : (int) Math.round(type.price() * (level == 1 ? 0.75 : 1.5));
    }

    Location center() {
        return origin.getLocation().add(0.5, 0, 0.5);
    }

    void remove() {
        if (label != null) label.remove();
    }
}
