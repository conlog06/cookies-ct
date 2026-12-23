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
                String mode = String.valueOf(m.get("mode"));
                Game.Mode md = "rush".equalsIgnoreCase(mode) ? Game.Mode.RUSH : Game.Mode.CLASSIC;
                Object custom = m.get("custom");
                String c = custom == null || String.valueOf(custom).isBlank() ? null : String.valueOf(custom);
                if (c != null && !de.crafterteam.cookies.map.CustomMap.exists(plugin, c)) continue;   // Map-Datei fehlt
                out.add(new Game.Variant(name, theme, teams, size, md, c));
            } catch (RuntimeException ignored) {
                // fehlerhafter Eintrag
            }
        }
        if (out.isEmpty()) out.add(new Game.Variant("Sommerwiese 4x2", Theme.BAECKEREI, 4, 2, Game.Mode.CLASSIC, null));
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
        if (plugin.editor().editing(p)) return;
        Game g = get(p);
        if (g != null) {
            Msg.send(p, "<mut>Du bist schon in einer Runde.");
            return;
        }
        try {
            if (de.crafterteam.cookies.util.TurnierHook.shared()) plugin.resourcePack().send(p);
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
        // gemeinsamer Server: keine automatische nächste Runde, zurück in die Turnier-Lobby
        boolean shared = de.crafterteam.cookies.util.TurnierHook.shared();
        boolean auto = plugin.getConfig().getBoolean("auto-join", true) && !shared;
        Game next = null;
        if (auto && !players.isEmpty() && plugin.isEnabled()) next = lobby();
        for (Player p : players) {
            g.leave(p, next == null || !next.ready);
            if (next != null) next.join(p);
            else if (shared) de.crafterteam.cookies.util.TurnierHook.toLobby(p);
        }
        games.remove(g);
        if (current == g) current = null;
        g.destroy();
    }

    /** Letzter Spieler weg. */
    void gameEmpty(Game g) {
        if (g.privateGame && (g.state == Game.State.WAITING || g.state == Game.State.COUNTDOWN)) {
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (games.remove(g)) g.destroy();
            });
            return;
        }
        if (g.state == Game.State.COUNTDOWN) g.state = Game.State.WAITING;
    }

    // ── Keks-Duell ───────────────────────────────────────────────────

    private final List<java.util.UUID> duelQueue = new ArrayList<>();
    private final Map<java.util.UUID, java.util.UUID> challenges = new java.util.HashMap<>();   // Herausgeforderter → Herausforderer
    private final Map<java.util.UUID, Long> challengeAt = new java.util.HashMap<>();

    public Game.Variant duelVariant() {
        Theme t = Theme.parse(plugin.getConfig().getString("duel.theme", "candy"));
        return new Game.Variant("Keks-Duell", t, 2, 1, Game.Mode.DUEL, null);
    }

    private boolean busy(Player p) {
        Game g = get(p);
        if (g != null && (g.state == Game.State.RUNNING || g.state == Game.State.ENDING) && !g.isSpectator(p)) {
            Msg.send(p, "<bad>Du bist gerade in einer Runde.");
            return true;
        }
        if (plugin.editor().editing(p)) {
            Msg.send(p, "<bad>Verlass zuerst den Map-Editor.");
            return true;
        }
        return false;
    }

    /** Warteschlange: zwei Spieler → Duell. */
    public void duelQueue(Player p) {
        if (busy(p)) return;
        if (duelQueue.remove(p.getUniqueId())) {
            Msg.send(p, "<mut>Du hast die Duell-Warteschlange verlassen.");
            return;
        }
        duelQueue.removeIf(id -> Bukkit.getPlayer(id) == null);
        if (duelQueue.isEmpty()) {
            duelQueue.add(p.getUniqueId());
            Msg.send(p, "<acc>Duell-Warteschlange: <mut>Warte auf einen Gegner … <dim>(nochmal klicken = verlassen)");
            return;
        }
        Player other = Bukkit.getPlayer(duelQueue.removeFirst());
        if (other == null || busy(other)) {
            duelQueue.add(p.getUniqueId());
            return;
        }
        startDuel(other, p);
    }

    public void challenge(Player from, Player to) {
        if (from.equals(to) || busy(from)) return;
        challenges.put(to.getUniqueId(), from.getUniqueId());
        challengeAt.put(to.getUniqueId(), System.currentTimeMillis());
        Msg.send(from, "<mut>Duell-Anfrage an <txt>" + Msg.esc(to.getName()) + " <mut>geschickt.");
        to.sendMessage(Msg.prefixed("<bad><bold>⚔ " + Msg.esc(from.getName()) + "</bold> <mut>fordert dich zum <bad>Keks-Duell <mut>heraus! "
                + "<click:run_command:'/cookies duell annehmen " + from.getName() + "'><hover:show_text:'Annehmen'><ok><bold>[Annehmen]</bold></hover></click>"));
        to.playSound(to.getLocation(), org.bukkit.Sound.BLOCK_NOTE_BLOCK_PLING, 1f, 1.4f);
    }

    public void accept(Player to, String fromName) {
        java.util.UUID from = challenges.get(to.getUniqueId());
        Long at = challengeAt.get(to.getUniqueId());
        Player f = from == null ? null : Bukkit.getPlayer(from);
        if (f == null || at == null || System.currentTimeMillis() - at > 60_000 || (fromName != null && !f.getName().equalsIgnoreCase(fromName))) {
            Msg.send(to, "<bad>Keine offene Duell-Anfrage.");
            return;
        }
        challenges.remove(to.getUniqueId());
        challengeAt.remove(to.getUniqueId());
        if (busy(to) || busy(f)) return;
        startDuel(f, to);
    }

    private void startDuel(Player a, Player b) {
        duelQueue.remove(a.getUniqueId());
        duelQueue.remove(b.getUniqueId());
        Game g;
        try {
            g = Game.create(plugin, nextId++, duelVariant());
        } catch (RuntimeException ex) {
            plugin.getLogger().log(java.util.logging.Level.SEVERE, "Duell konnte nicht erstellt werden", ex);
            return;
        }
        g.privateGame = true;
        g.votingDone = true;
        g.invited.add(a.getUniqueId());
        g.invited.add(b.getUniqueId());
        games.add(g);
        for (Player p : List.of(a, b)) {
            Msg.send(p, "<bad><bold>⚔ Keks-Duell:</bold> <txt>" + Msg.esc(a.getName()) + " <mut>vs <txt>" + Msg.esc(b.getName()) + " <dim>– die Map wird generiert …");
            g.join(p);
        }
    }

    // ── Tutorial ─────────────────────────────────────────────────────

    public void tutorial(Player p) {
        if (busy(p)) return;
        Game g;
        try {
            g = Game.create(plugin, nextId++, new Game.Variant("Tutorial", Theme.BAECKEREI, 2, 1, Game.Mode.TUTORIAL, null));
        } catch (RuntimeException ex) {
            plugin.getLogger().log(java.util.logging.Level.SEVERE, "Tutorial konnte nicht erstellt werden", ex);
            return;
        }
        g.privateGame = true;
        g.votingDone = true;
        g.invited.add(p.getUniqueId());
        games.add(g);
        Msg.send(p, "<pri><bold>Tutorial</bold> <mut>wird vorbereitet …");
        g.join(p);
    }

    /** Tutorial geschafft → zurück in die normale Lobby. */
    void finishedTutorial(Game g) {
        if (!games.contains(g)) return;
        g.state = Game.State.ENDING;   // kein "verlassen"/Niederlage beim Rausgehen
        for (Bot b : g.bots) b.remove();
        finished(g);
    }

    /** Private Runde vor dem Start abbrechen (Gegner weg). */
    void cancelPrivate(Game g, String reason) {
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!games.contains(g)) return;
            for (Player p : g.players()) Msg.send(p, "<bad>Duell abgebrochen: <mut>" + reason);
            finished(g);
        });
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
