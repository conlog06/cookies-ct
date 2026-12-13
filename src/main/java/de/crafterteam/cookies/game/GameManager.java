package de.crafterteam.cookies.game;

import de.crafterteam.cookies.CookiesPlugin;
import de.crafterteam.cookies.map.Theme;
import de.crafterteam.cookies.util.Msg;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.entity.Player;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/** Hält die aktuelle Runde; nach jeder Runde wird automatisch eine neue (neue Welt, neue Map) erstellt. */
public final class GameManager {

    private final CookiesPlugin plugin;
    private final List<Game> games = new ArrayList<>();
    private Game current;
    private int nextId = 1;
    private String lastVariant;

    public GameManager(CookiesPlugin plugin) {
        this.plugin = plugin;
    }

    public Game get(Player p) {
        for (Game g : games) if (g.contains(p)) return g;
        return null;
    }

    public Game get(World w) {
        for (Game g : games) if (g.world.equals(w)) return g;
        return null;
    }

    public Game current() {
        return current;
    }

    public List<Game.Variant> variants() {
        List<Game.Variant> out = new ArrayList<>();
        for (Map<?, ?> m : plugin.getConfig().getMapList("maps")) {
            try {
                String name = String.valueOf(m.get("name"));
                Theme theme = Theme.parse(String.valueOf(m.get("theme")));
                int teams = Math.max(2, Math.min(8, Integer.parseInt(String.valueOf(m.get("teams")))));
                int size = Math.max(1, Math.min(8, Integer.parseInt(String.valueOf(m.get("team-size")))));
                boolean rush = "rush".equalsIgnoreCase(String.valueOf(m.get("mode")));
                out.add(new Game.Variant(name, theme, teams, size, rush));
            } catch (RuntimeException ignored) {
                // fehlerhafter Eintrag
            }
        }
        if (out.isEmpty()) out.add(new Game.Variant("Sommerwiese 4x2", Theme.BAECKEREI, 4, 2, false));
        return out;
    }

    private Game.Variant pickVariant() {
        List<Game.Variant> all = variants();
        if (all.size() > 1) all.removeIf(v -> v.name().equals(lastVariant));
        Game.Variant v = all.get(ThreadLocalRandom.current().nextInt(all.size()));
        lastVariant = v.name();
        return v;
    }

    /** Aktuelle Lobby (erstellt bei Bedarf eine neue Runde). */
    public Game lobby() {
        if (current == null || current.state == Game.State.ENDING || current.state == Game.State.RUNNING) {
            long t = System.currentTimeMillis();
            current = Game.create(plugin, nextId++, pickVariant());
            games.add(current);
            plugin.getLogger().info("Neue Runde: " + current.variant.name() + " (" + (System.currentTimeMillis() - t) + " ms)");
        }
        return current;
    }

    /** Neue Runde für eine abgestimmte Variante (wird erst nach dem Umzug "current"). */
    Game createFor(Game.Variant v) {
        Game g = Game.create(plugin, nextId++, v);
        games.add(g);
        return g;
    }

    /** Abstimmung: alte Lobby durch die neue ersetzen. */
    void replaced(Game old, Game ng) {
        games.remove(old);
        if (current == old) current = ng;
        old.destroy();
    }

    public Game.Variant variant(String name) {
        for (Game.Variant v : variants()) if (v.name().equalsIgnoreCase(name)) return v;
        return null;
    }

    public List<Game> all() {
        return new ArrayList<>(games);
    }

    public void join(Player p) {
        Game g = get(p);
        if (g != null) {
            Msg.send(p, "<mut>Du bist schon in einer Runde.");
            return;
        }
        try {
            lobby().join(p);
        } catch (RuntimeException ex) {
            Msg.send(p, "<bad>Runde konnte nicht erstellt werden: " + Msg.esc(String.valueOf(ex.getMessage())));
            plugin.getLogger().log(java.util.logging.Level.SEVERE, "Runde konnte nicht erstellt werden", ex);
        }
    }

    public void spectate(Player p) {
        if (get(p) != null) return;
        for (Game g : games) {
            if (g.state == Game.State.RUNNING) {
                g.join(p);   // laufende Runde → Zuschauer
                return;
            }
        }
        join(p);
    }

    public void leave(Player p) {
        Game g = get(p);
        if (g == null) {
            Msg.send(p, "<mut>Du bist in keiner Runde.");
            return;
        }
        g.leave(p, true);
        Msg.send(p, "<mut>Du hast die Runde verlassen.");
        plugin.sendToLobbyServer(p);
    }

    /** Rejoin nach Verbindungsabbruch. */
    public boolean tryRejoin(Player p) {
        for (Game g : games) {
            if (g.canRejoin(p)) {
                g.rejoin(p);
                return true;
            }
        }
        return false;
    }

    /** Zuschauer → in die Wartelobby der nächsten Runde. */
    public void joinNext(Player p) {
        Game cur = get(p);
        Game next = lobby();
        if (cur == next) return;
        if (cur != null) cur.leave(p, !next.ready);
        next.join(p);
    }

    /** Runde vorbei: alle in die nächste Runde, alte Welt löschen. */
    void finished(Game g) {
        List<Player> players = g.players();
        boolean auto = plugin.getConfig().getBoolean("auto-join", true);
        Game next = null;
        if (auto && !players.isEmpty() && plugin.isEnabled()) next = lobby();
        for (Player p : players) {
            g.leave(p, next == null || !next.ready);
            if (next != null) next.join(p);
        }
        games.remove(g);
        if (current == g) current = null;
        g.destroy();
    }

    /** Letzter Spieler weg. */
    void gameEmpty(Game g) {
        if (g.state == Game.State.COUNTDOWN) g.state = Game.State.WAITING;
    }

    public void shutdownAll() {
        for (Game g : new ArrayList<>(games)) g.destroy();
        games.clear();
        current = null;
    }

    /** Übrig gebliebene Welten nach Absturz löschen. */
    public void cleanupLeftovers() {
        List<File> all = new ArrayList<>();
        File[] legacy = Bukkit.getWorldContainer().listFiles(f -> f.isDirectory() && f.getName().startsWith(Game.WORLD_PREFIX));
        if (legacy != null) all.addAll(List.of(legacy));
        File dimDir = Bukkit.getServer().getLevelDirectory().resolve("dimensions").resolve("minecraft").toFile();
        File[] dims = dimDir.listFiles(f -> f.isDirectory() && f.getName().startsWith(Game.WORLD_PREFIX));
        if (dims != null) all.addAll(List.of(dims));
        for (File d : all) {
            if (Bukkit.getWorld(d.getName()) != null) continue;
            plugin.getLogger().info("Lösche alte Spielwelt " + d.getName());
            Game.deleteFolder(d);
        }
    }
}
