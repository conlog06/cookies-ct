package de.crafterteam.cookies.game;

import de.crafterteam.cookies.CookiesPlugin;
import de.crafterteam.cookies.map.MapGenerator;
import de.crafterteam.cookies.map.Theme;
import de.crafterteam.cookies.map.TerrainGenerator;
import de.crafterteam.cookies.util.Msg;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Difficulty;
import org.bukkit.FireworkEffect;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.block.Block;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Display;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.entity.Villager;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Score;
import org.bukkit.scoreboard.Scoreboard;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

/** Eine Runde Cookies in einer eigenen, frisch generierten Welt. */
public final class Game {

    public static final String WORLD_PREFIX = "cookies_";

    public enum State { WAITING, COUNTDOWN, RUNNING, ENDING }

    /** Spielmodus einer Variante. */
    public enum Mode { CLASSIC, RUSH, DUEL, TUTORIAL, KING }

    /** Eine Map-Variante aus der config (Name, Thema, Teams, Spieler pro Team, Modus, eigene Map). */
    public record Variant(String name, Theme theme, int teams, int teamSize, Mode mode, String custom) {
        public boolean rush() {
            return mode == Mode.RUSH || mode == Mode.DUEL;
        }

        public String label() {
            return name + (mode == Mode.RUSH ? " <acc>[Rush]" : mode == Mode.DUEL ? " <bad>[Duell]" : mode == Mode.KING ? " <#FFD166>[Königreich]" : "") + (custom != null ? " <info>[Eigene Map]" : "");
        }
    }

    final CookiesPlugin plugin;
    final World world;
    final Variant variant;
    MapGenerator.Layout layout;                                  // null, solange die Map noch generiert wird
    boolean ready;
    final List<UUID> pending = new ArrayList<>();                // warten auf die fertige Map
    State state = State.WAITING;
    final Map<TeamColor, TeamState> teams = new LinkedHashMap<>();
    final Map<UUID, TeamColor> chosen = new HashMap<>();        // Teamwahl in der Lobby
    final Map<UUID, TeamColor> playerTeam = new java.util.concurrent.ConcurrentHashMap<>();    // im Spiel
    final Set<UUID> spectators = java.util.concurrent.ConcurrentHashMap.newKeySet();
    final Set<UUID> respawning = new HashSet<>();
    final Map<UUID, PlayerSnapshot> snapshots = new java.util.concurrent.ConcurrentHashMap<>();   // Chat liest asynchron
    final Map<UUID, int[]> armorTier = new HashMap<>();          // [rüstung, spitzhacke]
    final Map<UUID, Map<Achievement, Integer>> progress = new HashMap<>();
    final Map<UUID, int[]> roundStats = new HashMap<>();         // kills, deaths, cookies, blocks
    final Map<UUID, UUID> lastDamager = new HashMap<>();
    final Map<UUID, Long> lastDamageAt = new HashMap<>();
    final Set<Long> placed = new HashSet<>();                    // von Spielern gesetzte Blöcke
    final Map<UUID, Role> npcs = new HashMap<>();                // Villager-UUID → Rolle
    final Map<UUID, TeamColor> npcTeam = new HashMap<>();
    final Map<Long, Integer> goldRespawn = new HashMap<>();      // Goldblock → Sekunden bis Respawn
    private final List<org.bukkit.entity.Entity> holograms = new ArrayList<>();
    final Map<UUID, StartKit> kits = new HashMap<>();
    final Map<UUID, GameClass> classes = new HashMap<>();        // Spezialisten-Klasse
    final List<Guard> guards = new ArrayList<>();               // Türme & Golems
    final Map<UUID, String> botLevelVotes = new HashMap<>();    // Bot-Stärke: leicht/mittel/schwer
    private String fixedBotLevel;                               // Bot-Stärke, ab Rundenstart fest
    private final Map<UUID, Integer> rejoinToken = new HashMap<>();   // welcher Verbindungsabbruch gilt gerade
    private final Map<UUID, Location> trailAt = new HashMap<>();
    private long lastErrorLog;
    private int switchWait;                                     // Sekunden, die auf die abgestimmte Map gewartet wird
    private String[] boardLines = new String[0];
    final Map<UUID, ItemStack[]> rejoinInv = new HashMap<>();
    final Map<UUID, TeamColor> rejoinTeam = new HashMap<>();
    final Map<UUID, Long> pingCooldown = new HashMap<>();
    final RoundFeatures features = new RoundFeatures(this);
    private boolean leaveGrace;
    // Kartenabstimmung
    final Map<UUID, String> votes = new HashMap<>();
    final Map<UUID, Boolean> botVotes = new HashMap<>();   // Abstimmung: mit Bots spielen?
    private boolean botStart;                              // Countdown wurde wegen Bots gestartet
    boolean votingDone;
    String forcedVariant;
    Game switchTarget;          // neue Runde, in die nach der Abstimmung umgezogen wird
    Game switchFrom;            // (in der neuen Runde) Herkunft
    boolean paused;
    // Private Runden (Keks-Duell, Tutorial), Bots, eigene Maps, Clan-Kriege
    boolean privateGame;
    final Set<UUID> invited = new HashSet<>();
    Tutorial tutorial;
    final List<Bot> bots = new ArrayList<>();
    private final Map<UUID, Bot> botDamager = new HashMap<>();
    private final Map<UUID, Long> botDamageAt = new HashMap<>();
    de.crafterteam.cookies.map.CustomMap customMap;
    private int waitSeconds;
    private TextDisplay lobbyHolo;
    final Map<TeamColor, de.crafterteam.cookies.net.LobbyDb.Clan> clanTeams = new LinkedHashMap<>();
    private final List<String> sourceKinds = new ArrayList<>();
    private final Map<UUID, Integer> musicAt = new HashMap<>();
    private int replayTicks;
    private int countdown;
    private int seconds;
    private int ticks;
    private boolean forced;
    private TeamColor winner;
    boolean destroyed;
    private BukkitTask tickTask;
    private final Scoreboard board;
    private final Objective sidebar;
    private int lastLines;

    private Game(CookiesPlugin plugin, World world, Variant variant) {
        this.plugin = plugin;
        this.world = world;
        this.variant = variant;
        this.board = Bukkit.getScoreboardManager().getNewScoreboard();
        this.sidebar = board.registerNewObjective("cookies", org.bukkit.scoreboard.Criteria.DUMMY, Msg.mm(Msg.LOGO));
        sidebar.setDisplaySlot(org.bukkit.scoreboard.DisplaySlot.SIDEBAR);
        sidebar.numberFormat(io.papermc.paper.scoreboard.numbers.NumberFormat.blank());
    }

    /** Neue Welt (Landschaft) anlegen; Chunks werden asynchron geladen, danach Bauten & NPCs. */
    static Game create(CookiesPlugin plugin, int id, Variant v) {
        if (v.custom() != null) {
            de.crafterteam.cookies.map.CustomMap cm = de.crafterteam.cookies.map.CustomMap.load(plugin, v.custom());
            if (cm != null && de.crafterteam.cookies.map.CustomMap.exists(plugin, v.custom())) return createCustom(plugin, id, v, cm);
            plugin.getLogger().warning("Eigene Map " + v.custom() + " fehlt – generiere stattdessen eine Landschaft.");
        }
        String name = WORLD_PREFIX + id;
        TerrainGenerator gen = new TerrainGenerator(v.theme(), v.teams(), java.util.concurrent.ThreadLocalRandom.current().nextLong());
        World w = new WorldCreator(name).generator(gen).createWorld();
        if (w == null) throw new IllegalStateException("Welt konnte nicht erstellt werden");
        w.setAutoSave(false);
        w.setDifficulty(Difficulty.NORMAL);
        w.setGameRule(org.bukkit.GameRules.ADVANCE_TIME, false);
        w.setGameRule(org.bukkit.GameRules.ADVANCE_WEATHER, false);
        w.setGameRule(org.bukkit.GameRules.SPAWN_MOBS, false);
        w.setGameRule(org.bukkit.GameRules.SPAWN_MONSTERS, false);
        w.setGameRule(org.bukkit.GameRules.RANDOM_TICK_SPEED, 0);
        w.setGameRule(org.bukkit.GameRules.FIRE_SPREAD_RADIUS_AROUND_PLAYER, 0);
        w.setGameRule(org.bukkit.GameRules.SHOW_ADVANCEMENT_MESSAGES, false);
        w.setGameRule(org.bukkit.GameRules.IMMEDIATE_RESPAWN, true);
        w.setGameRule(org.bukkit.GameRules.NATURAL_HEALTH_REGENERATION, true);
        w.setGameRule(org.bukkit.GameRules.MOB_GRIEFING, false);
        w.setGameRule(org.bukkit.GameRules.BLOCK_DROPS, false);
        w.setTime(v.theme().time());
        w.setStorm(false);
        w.setSpawnLocation(0, MapGenerator.LOBBY_Y + 1, 0);
        int border = gen.borderRadius();
        w.getWorldBorder().setCenter(0.5, 0.5);
        w.getWorldBorder().setSize(border * 2.0);
        w.getWorldBorder().setWarningDistance(4);
        tune(plugin, w);
        Game g = new Game(plugin, w, v);
        g.tickTask = Bukkit.getScheduler().runTaskTimer(plugin, g::safeTick, 1L, 1L);
        // Alle Chunks der Map asynchron vorladen (keine Lags), dann bauen
        int cr = (border >> 4) + 1;
        List<java.util.concurrent.CompletableFuture<org.bukkit.Chunk>> fs = new ArrayList<>();
        for (int cx = -cr; cx <= cr; cx++)
            for (int cz = -cr; cz <= cr; cz++)
                fs.add(w.getChunkAtAsync(cx, cz, true).thenApply(c -> {
                    c.addPluginChunkTicket(plugin);
                    return c;
                }));
        java.util.concurrent.CompletableFuture.allOf(fs.toArray(java.util.concurrent.CompletableFuture[]::new))
                .whenComplete((ok, err) -> Bukkit.getScheduler().runTask(plugin, () -> {
                    if (err != null) plugin.getLogger().log(java.util.logging.Level.WARNING, "Chunks konnten nicht geladen werden", err);
                    g.build();
                }));
        return g;
    }

    /** Eigene Map aus dem Editor: leere Welt, Blöcke aus der .cmap einfügen, dann bauen. */
    private static Game createCustom(CookiesPlugin plugin, int id, Variant v, de.crafterteam.cookies.map.CustomMap cm) {
        World w = new WorldCreator(WORLD_PREFIX + id).generator(new de.crafterteam.cookies.map.VoidGenerator()).createWorld();
        if (w == null) throw new IllegalStateException("Welt konnte nicht erstellt werden");
        w.setAutoSave(false);
        w.setDifficulty(Difficulty.NORMAL);
        w.setGameRule(org.bukkit.GameRules.ADVANCE_TIME, false);
        w.setGameRule(org.bukkit.GameRules.ADVANCE_WEATHER, false);
        w.setGameRule(org.bukkit.GameRules.SPAWN_MOBS, false);
        w.setGameRule(org.bukkit.GameRules.SPAWN_MONSTERS, false);
        w.setGameRule(org.bukkit.GameRules.RANDOM_TICK_SPEED, 0);
        w.setGameRule(org.bukkit.GameRules.FIRE_SPREAD_RADIUS_AROUND_PLAYER, 0);
        w.setGameRule(org.bukkit.GameRules.SHOW_ADVANCEMENT_MESSAGES, false);
        w.setGameRule(org.bukkit.GameRules.IMMEDIATE_RESPAWN, true);
        w.setGameRule(org.bukkit.GameRules.NATURAL_HEALTH_REGENERATION, true);
        w.setGameRule(org.bukkit.GameRules.MOB_GRIEFING, false);
        w.setGameRule(org.bukkit.GameRules.BLOCK_DROPS, false);
        w.setTime(cm.theme.time());
        w.setStorm(false);
        int border = cm.radius();
        w.getWorldBorder().setCenter(0.5, 0.5);
        w.getWorldBorder().setSize(border * 2.0);
        w.getWorldBorder().setWarningDistance(4);
        tune(plugin, w);
        Game g = new Game(plugin, w, v);
        g.customMap = cm;
        g.tickTask = Bukkit.getScheduler().runTaskTimer(plugin, g::safeTick, 1L, 1L);
        int cr = (border >> 4) + 1;
        List<java.util.concurrent.CompletableFuture<org.bukkit.Chunk>> fs = new ArrayList<>();
        for (int cx = -cr; cx <= cr; cx++)
            for (int cz = -cr; cz <= cr; cz++)
                fs.add(w.getChunkAtAsync(cx, cz, true).thenApply(c -> {
                    c.addPluginChunkTicket(plugin);
                    return c;
                }));
        java.util.concurrent.CompletableFuture.allOf(fs.toArray(java.util.concurrent.CompletableFuture[]::new))
                .whenComplete((ok, err) -> Bukkit.getScheduler().runTask(plugin, () -> {
                    if (g.destroyed) return;
                    de.crafterteam.cookies.map.Schematic.paste(plugin, w, de.crafterteam.cookies.map.CustomMap.blocks(plugin, cm.name), g::build);
                }));
        return g;
    }

    /** Kleinere Sicht-/Simulationsweite: außerhalb der Map muss nichts generiert oder getickt werden. */
    private static void tune(CookiesPlugin plugin, World w) {
        int view = Math.max(3, Math.min(32, plugin.getConfig().getInt("performance.view-distance", 8)));
        int sim = Math.max(2, Math.min(32, plugin.getConfig().getInt("performance.simulation-distance", 5)));
        if (w.getViewDistance() > view) w.setViewDistance(view);
        if (w.getSimulationDistance() > sim) w.setSimulationDistance(sim);
    }

    /** Bauen mit Absicherung: schlägt es fehl, hängt niemand in einer Runde fest, die nie startet. */
    private void build() {
        try {
            finishBuild();
        } catch (RuntimeException ex) {
            plugin.getLogger().log(java.util.logging.Level.SEVERE, "Map " + variant.name() + " konnte nicht gebaut werden", ex);
            if (ready || destroyed) return;
            if (switchFrom != null) switchFrom.switchFailed();
            switchFrom = null;
            plugin.games().buildFailed(this);
        }
    }

    private void finishBuild() {
        if (destroyed || ready) return;
        long t0 = System.currentTimeMillis();
        List<TeamColor> colors = new ArrayList<>(List.of(TeamColor.values()).subList(0, Math.min(variant.teams(), TeamColor.values().length)));
        layout = customMap != null ? customMap.toLayout(world, colors) : MapGenerator.build(world, variant.theme(), colors);
        // Art jeder Keks-Quelle (Mitte nur einmal als große Quelle)
        boolean center = false;
        for (int i = 0; i < layout.gold.size(); i++) {
            if (layout.custom) {
                sourceKinds.add(i < layout.goldKind.size() ? layout.goldKind.get(i) : "glade");
                continue;
            }
            int[] gp = layout.gold.get(i);
            double r = Math.sqrt((double) gp[0] * gp[0] + (double) gp[2] * gp[2]);
            String kind = r < 2 ? "center" : r < 8 ? "ring" : "glade";
            if (kind.equals("center")) {
                if (center) kind = "skip";
                center = true;
            }
            sourceKinds.add(kind);
        }
        for (MapGenerator.Base b : layout.bases) {
            TeamState ts = new TeamState(b.color, b);
            ts.bar = BossBar.bossBar(Component.empty(), 0f, BossBar.Color.YELLOW, BossBar.Overlay.NOTCHED_10);
            teams.put(b.color, ts);
            org.bukkit.scoreboard.Team st = board.registerNewTeam(b.color.name());
            st.color(b.color.named());
            st.prefix(Msg.mm(b.color.tag() + "■ "));
            st.setAllowFriendlyFire(false);
        }
        buildIndex();
        spawnNpcs();
        if (plugin.getConfig().getBoolean("holograms.waiting-lobby", true) && !privateGame) {
            Location l = lobbyLocation().add(0, 2.8, -6);
            lobbyHolo = de.crafterteam.cookies.lobby.Holograms.spawn(l);
            lobbyHolo.text(plugin.holograms().cycleText());
        }
        ready = true;
        plugin.getLogger().info("Map fertig: " + variant.name() + " (" + (System.currentTimeMillis() - t0) + " ms Bauzeit)");
        for (UUID id : new ArrayList<>(pending)) {
            Player p = Bukkit.getPlayer(id);
            if (p == null) continue;
            Game other = plugin.games().get(p);
            // Eingeladene (Duell/Tutorial) verlassen dafür ihre Wartelobby
            if (other != null && other != this && invited.contains(id) && (other.state == State.WAITING || other.state == State.COUNTDOWN)) {
                other.leave(p, false);
                other = null;
            }
            if (other == null) join(p);
        }
        pending.clear();
        if (switchFrom != null) {
            Game from = switchFrom;
            switchFrom = null;
            from.transferTo(this);
        }
    }

    // ── Keks-Rush ────────────────────────────────────────────────────

    public boolean rush() {
        return variant.rush();
    }

    int timeLimitSeconds() {
        if (tutorial()) return 0;
        if (duel()) return plugin.getConfig().getInt("duel.time-limit-minutes", 10) * 60;
        return (rush() ? plugin.getConfig().getInt("rush.time-limit-minutes", 15) : plugin.getConfig().getInt("time-limit-minutes", 30)) * 60;
    }

    int ticks() {
        return ticks;
    }

    public boolean duel() {
        return variant.mode() == Mode.DUEL;
    }

    public boolean king() {
        return variant.mode() == Mode.KING;
    }

    /** Bot-Stärke dieser Runde (Abstimmung, sonst bots.difficulty). */
    public String botLevel() {
        if (fixedBotLevel != null) return fixedBotLevel;
        Map<String, Integer> c = new HashMap<>();
        for (Map.Entry<UUID, String> e : botLevelVotes.entrySet()) if (snapshots.containsKey(e.getKey())) c.merge(e.getValue(), 1, Integer::sum);
        String def = plugin.getConfig().getString("bots.difficulty", "mittel");
        String best = def;
        int bc = 0;
        for (Map.Entry<String, Integer> e : c.entrySet()) if (e.getValue() > bc) {
            best = e.getKey();
            bc = e.getValue();
        }
        return best;
    }

    public void voteBotLevel(Player p, String level) {
        if (!botVotingOpen()) return;
        botLevelVotes.put(p.getUniqueId(), level);
        Msg.send(p, "<mut>Bot-Stärke: <txt>" + level + " <dim>(aktuell: " + botLevel() + ")");
    }

    public GameClass gameClass(Player p) {
        return classes.get(p.getUniqueId());
    }

    public void chooseClass(Player p, GameClass c) {
        if (state != State.WAITING && state != State.COUNTDOWN) return;
        classes.put(p.getUniqueId(), c);
        plugin.stats().set(p.getUniqueId(), p.getName(), "class", c.ordinal() + 1);
        Msg.send(p, "<mut>Klasse: <acc>" + c.displayName() + " <dim>– " + c.desc());
        lobbyItems(p);
    }

    public boolean tutorial() {
        return variant.mode() == Mode.TUTORIAL;
    }

    public boolean isPrivate() {
        return privateGame;
    }

    /** Mitte der großen Keks-Quelle (für Bots & Tutorial). */
    Location centerSource() {
        if (layout == null) return lobbyLocation();
        if (!layout.custom) return new Location(world, 0.5, MapGenerator.Y + 3, 0.5);
        for (int i = 0; i < layout.gold.size(); i++) {
            int[] gp = layout.gold.get(i);
            if (i < sourceKinds.size() && sourceKinds.get(i).equals("center")) return new Location(world, gp[0] + 0.5, gp[1] + 1, gp[2] + 0.5);
        }
        int[] gp = layout.gold.isEmpty() ? new int[]{0, MapGenerator.Y, 0} : layout.gold.getFirst();
        return new Location(world, gp[0] + 0.5, gp[1] + 1, gp[2] + 0.5);
    }

    /** Scoreboard-Team-Eintrag (Spieler-Name oder Entity-UUID). */
    void teamEntry(TeamColor c, String entry, boolean add) {
        org.bukkit.scoreboard.Team st = board.getTeam(c.name());
        if (st == null) return;
        if (add) st.addEntry(entry);
        else st.removeEntry(entry);
    }

    // ── Kartenabstimmung ─────────────────────────────────────────────

    public void vote(Player p, Variant v) {
        if (votingDone || (state != State.WAITING && state != State.COUNTDOWN)) {
            Msg.send(p, "<mut>Die Abstimmung ist schon vorbei.");
            return;
        }
        votes.put(p.getUniqueId(), v.name());
        Msg.send(p, "<mut>Deine Stimme: <acc>" + Msg.esc(v.name()));
    }

    public int votesFor(Variant v) {
        int n = 0;
        for (String s : votes.values()) if (s.equals(v.name())) n++;
        return n;
    }

    private void resolveVote() {
        votingDone = true;
        if (privateGame) return;
        List<Variant> all = plugin.games().variants();
        Variant best = variant;
        if (forcedVariant != null) {
            for (Variant v : all) if (v.name().equalsIgnoreCase(forcedVariant)) best = v;
        } else {
            int bestVotes = votesFor(variant);
            for (Variant v : all) {
                if (v.teams() * v.teamSize() < playerCount()) continue;   // passen nicht alle rein
                int n = votesFor(v);
                if (n > bestVotes) {
                    best = v;
                    bestVotes = n;
                }
            }
        }
        if (best.name().equals(variant.name())) {
            broadcast("<mut>Gespielt wird: <acc><bold>" + Msg.esc(variant.name()) + "</bold> <dim>(" + variant.theme().displayName() + ", "
                    + variant.teams() + "×" + variant.teamSize() + (rush() ? ", Rush" : "") + ")");
            return;
        }
        broadcast("<acc><bold>" + Msg.esc(best.name()) + "</bold> <mut>gewinnt die Abstimmung – die Map wird generiert …");
        switchWait = 0;
        try {
            switchTarget = plugin.games().createFor(best);
            switchTarget.switchFrom = this;
        } catch (RuntimeException ex) {
            plugin.getLogger().log(java.util.logging.Level.SEVERE, "Abgestimmte Map konnte nicht erstellt werden", ex);
            switchFailed();
        }
    }

    /** Die abgestimmte Map gibt es nicht → auf der aktuellen weiterspielen. */
    void switchFailed() {
        switchTarget = null;
        switchWait = 0;
        broadcast("<bad>Die gewählte Map konnte nicht geladen werden <mut>– es geht hier weiter: <txt>" + Msg.esc(variant.name()));
    }

    /** Lobby ist (fast) leer oder der Start wurde abgebrochen → alles auf Anfang, auch die Abstimmung. */
    void resetLobby() {
        if (state != State.WAITING && state != State.COUNTDOWN) return;
        state = State.WAITING;
        if (privateGame) return;
        forced = false;
        botStart = false;
        waitSeconds = 0;
        if (switchTarget != null || !votingDone) return;
        votingDone = false;
        for (Player p : players()) if (!isSpectator(p)) lobbyItems(p);
    }

    /** Alle Wartenden in die neue (abgestimmte) Runde umziehen. */
    void transferTo(Game ng) {
        if (destroyed) return;
        int left = Math.max(countdown, 10);
        boolean wasForced = forced, wasBotStart = botStart;   // leave() setzt die leere Lobby zurück
        ng.votingDone = true;   // vor dem Umzug, damit das Abstimmungs-Item nicht mehr erscheint
        for (Player p : players()) {
            TeamColor c = chosen.get(p.getUniqueId());
            StartKit k = kits.get(p.getUniqueId());
            Boolean bv = botVotes.get(p.getUniqueId());
            String lv = botLevelVotes.get(p.getUniqueId());
            leaveGrace = true;
            try {
                leave(p, false);
            } finally {
                leaveGrace = false;
            }
            ng.join(p);
            if (bv != null) ng.botVotes.put(p.getUniqueId(), bv);
            if (lv != null) ng.botLevelVotes.put(p.getUniqueId(), lv);
            if (c != null && ng.teams.containsKey(c)) ng.chosen.put(p.getUniqueId(), c);
            if (k != null) ng.kits.put(p.getUniqueId(), k);
            if (ng.contains(p) && !ng.isSpectator(p)) ng.lobbyItems(p);
        }
        if (ng.playerCount() > 0) {
            ng.forced = wasForced;
            ng.botStart = wasBotStart;
            ng.state = State.COUNTDOWN;
            ng.countdown = left;
        } else {
            ng.votingDone = false;   // inzwischen alle weg → normale leere Lobby
        }
        plugin.games().replaced(this, ng);
    }

    // ── Admin ────────────────────────────────────────────────────────

    public void forceVariant(String name) {
        forcedVariant = name;
        if (votingDone) return;
        broadcast("<acc>Map festgelegt: <txt>" + Msg.esc(name));
    }

    public boolean togglePause() {
        paused = !paused;
        broadcast(paused ? "<bad><bold>Runde pausiert.</bold>" : "<ok><bold>Weiter geht's!</bold>");
        return paused;
    }

    public void setTeam(Player p, TeamColor c) {
        if (!teams.containsKey(c)) return;
        if (state == State.WAITING || state == State.COUNTDOWN) {
            chosen.put(p.getUniqueId(), c);
            lobbyItems(p);
            Msg.send(p, "<mut>Ein Admin hat dich in Team " + c.colored() + " <mut>gesetzt.");
            return;
        }
        if (state != State.RUNNING) return;
        TeamState old = team(p);
        if (old != null) {
            old.members.remove(p.getUniqueId());
            p.hideBossBar(old.bar);
            org.bukkit.scoreboard.Team st = board.getTeam(old.color.name());
            if (st != null) st.removeEntry(p.getName());
        }
        if (spectators.remove(p.getUniqueId())) unSpectate(p);
        TeamState t = teams.get(c);
        assign(p, t);
        respawning.remove(p.getUniqueId());
        spawn(p, t);
        p.showBossBar(t.bar);
        broadcast(t.color.tag() + Msg.esc(p.getName()) + " <mut>wechselt zu Team " + t.color.colored());
    }

    public List<String> debug() {
        List<String> l = new ArrayList<>();
        l.add("<mut>Welt <txt>" + world.getName() + " <dim>| <mut>Status <txt>" + state + (paused ? " <bad>(pausiert)" : "") + " <dim>| <mut>bereit <txt>" + ready);
        l.add("<mut>Variante <txt>" + Msg.esc(variant.name()) + " <dim>| <mut>Zeit <txt>" + seconds + " s <dim>| <mut>Countdown <txt>" + countdown);
        l.add("<mut>Spieler <txt>" + players().size() + " <dim>| <mut>Zuschauer <txt>" + spectators.size() + " <dim>| <mut>Rejoin-Plätze <txt>" + rejoinTeam.size());
        l.add("<mut>Entities <txt>" + world.getEntities().size() + " <dim>| <mut>Chunks <txt>" + world.getLoadedChunks().length
                + " <dim>| <mut>MSPT <txt>" + String.format(java.util.Locale.ROOT, "%.1f", Bukkit.getAverageTickTime()));
        for (TeamState t : teams.values())
            l.add("  " + t.color.colored() + " <txt>" + t.percent() + "% <dim>| <mut>Queue " + t.queue + " | Konto " + t.account
                    + " | Maschinen " + t.machines.size() + " | Fallen " + t.traps.size() + " | Spieler " + t.members.size());
        return l;
    }

    public Location lobbyLocation() {
        if (layout != null && layout.lobby != null) return layout.lobby.clone();
        return new Location(world, 0.5, MapGenerator.LOBBY_Y + 1, 0.5);
    }

    // ── Getter ───────────────────────────────────────────────────────

    public World world() { return world; }
    public State state() { return state; }
    public Variant variant() { return variant; }
    /** Spieler + alle, die noch auf die fertige Map warten. */
    int expected() {
        if (ready) return playerCount();
        int n = playerCount();
        for (UUID id : pending) if (Bukkit.getPlayer(id) != null) n++;
        return n;
    }

    public int maxPlayers() { return variant.teams() * variant.teamSize(); }

    public int playerCount() {
        return state == State.RUNNING || state == State.ENDING ? playerTeam.size() : snapshots.size() - spectators.size();
    }

    public TeamState team(Player p) {
        TeamColor c = playerTeam.get(p.getUniqueId());
        return c == null ? null : teams.get(c);
    }

    public boolean contains(Player p) {
        return snapshots.containsKey(p.getUniqueId());
    }

    public List<Player> players() {
        List<Player> l = new ArrayList<>();
        for (UUID id : snapshots.keySet()) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) l.add(p);
        }
        return l;
    }

    List<Player> members(TeamState t) {
        List<Player> l = new ArrayList<>();
        for (UUID id : t.members) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) l.add(p);
        }
        return l;
    }

    public void broadcast(String text) {
        Component c = Msg.prefixed(text);
        for (Player p : players()) p.sendMessage(c);
    }

    void teamMessage(TeamState t, String text) {
        Component c = Msg.prefixed(text);
        for (Player p : members(t)) p.sendMessage(c);
    }

    static long key(Block b) {
        return key(b.getX(), b.getY(), b.getZ());
    }

    static long key(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (y & 0xFFF);
    }

    // ── Geometrie-Abfragen ───────────────────────────────────────────

    /** Cube-Zellen aller Teams als Schlüssel (für schnelle Abfragen). */
    private final Map<Long, TeamColor> cubeIndex = new HashMap<>();
    private final Set<Long> goldIndex = new HashSet<>();

    private void buildIndex() {
        for (TeamState t : teams.values()) for (int[] c : t.base.cubeCells) cubeIndex.put(key(c[0], c[1], c[2]), t.color);
        for (int[] g : layout.gold) goldIndex.add(key(g[0], g[1], g[2]));
    }

    public boolean isCube(Block b) {
        return cubeIndex.containsKey(key(b));
    }

    public TeamState cubeOwner(Block b) {
        TeamColor c = cubeIndex.get(key(b));
        return c == null ? null : teams.get(c);
    }

    public boolean isGold(Block b) {
        return goldIndex.contains(key(b));
    }

    public Machine machineAt(Block b) {
        for (TeamState t : teams.values()) for (Machine m : t.machines) if (m.contains(b)) return m;
        return null;
    }

    /** Nähe zu Spawns, NPCs oder dem Lehrling (dort darf nicht gebaut werden). */
    public boolean nearProtected(Location l, double radius) {
        double r2 = radius * radius;
        for (TeamState t : teams.values()) {
            if (t.base.spawn.distanceSquared(l) < r2 || t.base.helper.distanceSquared(l) < r2) return true;
            for (Location n : t.base.npcs.values()) if (n.distanceSquared(l) < r2) return true;
        }
        return false;
    }

    // ── NPCs & Hologramme ────────────────────────────────────────────

    private void spawnNpcs() {
        for (TeamState t : teams.values()) {
            for (Map.Entry<Role, Location> e : t.base.npcs.entrySet()) {
                Role r = e.getKey();
                Villager v = world.spawn(e.getValue(), Villager.class, vi -> {
                    vi.setAI(false);
                    vi.setInvulnerable(true);
                    vi.setSilent(true);
                    vi.setPersistent(false);
                    vi.setCollidable(false);
                    vi.setProfession(r.profession());
                    vi.setVillagerType(Villager.Type.PLAINS);
                    vi.setRemoveWhenFarAway(false);
                });
                npcs.put(v.getUniqueId(), r);
                npcTeam.put(v.getUniqueId(), t.color);
                holograms.add(label(e.getValue().clone().add(0, 2.35, 0), t.color.tag() + "<bold>" + r.displayName() + "\n" + r.subtitle()));
            }
            Villager helper = world.spawn(t.base.helper, Villager.class, vi -> {
                vi.setAI(false);
                vi.setInvulnerable(true);
                vi.setSilent(true);
                vi.setPersistent(false);
                vi.setBaby();
                vi.setAgeLock(true);
                vi.setProfession(Villager.Profession.NONE);
            });
            t.helper = helper;
            holograms.add(label(t.base.helper.clone().add(0, 1.4, 0), "<pri><bold>Krümel</bold>\n<mut>Bäckerlehrling"));
            int[] c0 = t.base.cubeCells.get(0);
            int[] cl = t.base.cubeCells.get(t.base.cubeCells.size() - 1);
            Location cubeTop = new Location(world, (c0[0] + cl[0]) / 2.0 + 0.5, cl[1] + 2.6, (c0[2] + cl[2]) / 2.0 + 0.5);
            t.cubeLabel = label(cubeTop, "");
            holograms.add(t.cubeLabel);
            updateCubeLabel(t);
        }
    }

    private TextDisplay label(Location l, String text) {
        return world.spawn(l, TextDisplay.class, td -> {
            td.text(Msg.mm(text));
            td.setBillboard(Display.Billboard.CENTER);
            td.setPersistent(false);
            td.setShadowed(true);
        });
    }

    void updateCubeLabel(TeamState t) {
        if (t.cubeLabel == null) return;
        String text = t.color.tag() + "<bold>Cube " + t.color.displayName() + "</bold>\n"
                + Msg.bar(t.filled / (double) t.cubeSize(), 20, "acc") + " <txt>" + t.filled * 100 / t.cubeSize() + "%"
                + (t.queue > 0 ? "\n<mut>In Arbeit: <pri>" + t.queue + " Blöcke" : "");
        if (text.equals(t.lastLabel)) return;
        t.lastLabel = text;
        t.cubeLabel.text(Msg.mm(text));
    }

    // ── Beitreten / Verlassen ────────────────────────────────────────

    public void join(Player p) {
        if (contains(p)) return;
        if (!ready) {
            if (!pending.contains(p.getUniqueId())) pending.add(p.getUniqueId());
            Msg.send(p, "<mut>Die Map wird gerade generiert – du kommst gleich rein …");
            return;
        }
        snapshots.put(p.getUniqueId(), PlayerSnapshot.capture(p));
        PlayerSnapshot.reset(p);
        p.setScoreboard(board);
        if (state == State.RUNNING || state == State.ENDING || playerCount() > maxPlayers() || (privateGame && !invited.contains(p.getUniqueId()))) {
            spectate(p);
            return;
        }
        p.setGameMode(GameMode.ADVENTURE);
        p.teleport(lobbyLocation());
        de.crafterteam.cookies.stats.Stats.Entry ce = plugin.stats().get(p.getUniqueId());
        GameClass last = ce == null ? null : GameClass.byIndex(ce.get("class"));
        if (last != null && !tutorial()) classes.put(p.getUniqueId(), last);
        lobbyItems(p);
        hideSpectatorsFrom(p);
        if (!privateGame && de.crafterteam.cookies.util.Weekend.active(plugin.getConfig()))
            Msg.send(p, "<acc><bold>Wochenend-Bonus!</bold> <mut>" + plugin.getConfig().getDouble("weekend.coins-multiplier", 2) + "× Coins, "
                    + plugin.getConfig().getDouble("weekend.xp-multiplier", 1.5) + "× XP" + " <dim>& öfter Rush-Maps");
        plugin.levels().applyTabName(p);
        broadcast("<txt>" + Msg.esc(p.getName()) + " <mut>ist beigetreten <dim>(" + playerCount() + "/" + maxPlayers() + ")");
        if (!privateGame) {
            int open = plugin.quests().openDaily(p);
            if (open > 0) Msg.send(p, "<acc>" + open + " Tagesquest" + (open > 1 ? "s" : "") + " offen <dim>– <mut>Netherstern → Quests");
            de.crafterteam.cookies.stats.Stats.Entry se = plugin.stats().get(p.getUniqueId());
            if (se == null || (se.get("games") == 0 && se.get("tutorial_done") == 0))
                Msg.send(p, "<pri>Neu bei Cookies? <click:run_command:'/cookies tutorial'><hover:show_text:'Tutorial starten'><acc><bold>[Tutorial starten]</bold></hover></click> <mut>– in 3 Minuten alles gelernt.");
        }
        updateBoard();
    }

    // ── Zuschauermodus ───────────────────────────────────────────────

    /** Zuschauer: unsichtbar fliegen, Teleporter, Team-Ansichten, Tempo, nächste Runde. */
    void spectate(Player p) {
        spectators.add(p.getUniqueId());
        p.setGameMode(GameMode.ADVENTURE);
        p.setAllowFlight(true);
        p.setFlying(true);
        p.setInvisible(true);
        p.setInvulnerable(true);
        p.setCollidable(false);
        p.setCanPickupItems(false);
        p.addPotionEffect(new PotionEffect(PotionEffectType.NIGHT_VISION, PotionEffect.INFINITE_DURATION, 0, false, false, false));
        for (Player o : players()) {
            if (o.equals(p)) continue;
            if (spectators.contains(o.getUniqueId())) {
                o.showPlayer(plugin, p);
                p.showPlayer(plugin, o);
            } else {
                o.hidePlayer(plugin, p);
            }
        }
        spectatorItems(p);
        features.showBossBar(p);
        p.teleport(new Location(world, 0.5, MapGenerator.Y + 18, 0.5));
        Msg.send(p, "<mut>Du schaust zu. <txt>Kompass<mut> = Spieler, <txt>Auge<mut> = Basen, <txt>Feder<mut> = Tempo. <dim>Die nächste Runde startet danach automatisch.");
    }

    void spectatorItems(Player p) {
        PlayerInventory inv = p.getInventory();
        inv.clear();
        inv.setItem(0, Items.tagged(Material.COMPASS, 1, "spec_tp", "<acc><bold>Teleporter", "<mut>Zu einem Spieler fliegen"));
        inv.setItem(1, Items.tagged(Material.ENDER_EYE, 1, "spec_teams", "<info><bold>Basen & Cubes", "<mut>Zu einer Team-Basis"));
        inv.setItem(4, Items.tagged(Material.FEATHER, 1, "spec_speed", "<pri><bold>Flug-Tempo", "<mut>Rechtsklick: 1× / 2× / 3×"));
        inv.setItem(7, Items.tagged(Material.CLOCK, 1, "spec_next", "<ok><bold>Nächste Runde", "<mut>In die Wartelobby der nächsten Runde"));
        inv.setItem(8, Items.tagged(Material.RED_BED, 1, "leave", "<bad><bold>Verlassen"));
    }

    void hideSpectatorsFrom(Player viewer) {
        for (UUID id : spectators) {
            Player s = Bukkit.getPlayer(id);
            if (s != null && !s.equals(viewer)) viewer.hidePlayer(plugin, s);
        }
    }

    private void unSpectate(Player p) {
        p.setInvisible(false);
        p.setInvulnerable(false);
        p.setCollidable(true);
        p.setCanPickupItems(true);
        p.removePotionEffect(PotionEffectType.NIGHT_VISION);
        p.setFlySpeed(0.1f);
        for (Player o : Bukkit.getOnlinePlayers()) o.showPlayer(plugin, p);
    }

    public boolean isSpectator(Player p) {
        return spectators.contains(p.getUniqueId());
    }

    // ── Rejoin ───────────────────────────────────────────────────────

    /** Verbindung verloren: in laufender Runde Platz + Inventar für rejoin-seconds freihalten. */
    void disconnect(Player p) {
        TeamState t = team(p);
        int secs = plugin.getConfig().getInt("rejoin-seconds", 90);
        if (state != State.RUNNING || t == null || secs <= 0 || tutorial()) {
            leave(p, false);
            return;
        }
        UUID id = p.getUniqueId();
        ItemStack[] inv = p.getInventory().getContents();
        for (int i = 0; i < inv.length; i++) if (inv[i] != null) inv[i] = inv[i].clone();
        // Kekse im Inventar fallen trotzdem (sonst wäre Ausloggen ein sicherer Tresor)
        for (int i = 0; i < inv.length; i++) if (inv[i] != null && inv[i].getType() == Items.COOKIE) inv[i] = null;
        int cookies = Items.cookies(p);
        for (int left = cookies; left > 0; left -= 64) world.dropItemNaturally(p.getLocation(), new ItemStack(Items.COOKIE, Math.min(64, left)));
        rejoinInv.put(id, inv);
        rejoinTeam.put(id, t.color);
        int token = rejoinToken.merge(id, 1, Integer::sum);
        leaveGrace = true;
        try {
            leave(p, false);
        } finally {
            leaveGrace = false;
        }
        broadcast(t.color.tag() + Msg.esc(p.getName()) + " <mut>hat die Verbindung verloren <dim>(" + secs + " s zum Zurückkommen)");
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            // zwischendurch zurück und wieder weg → der neuere Abbruch hat seine eigene Frist
            if (rejoinToken.getOrDefault(id, 0) == token && rejoinTeam.remove(id) != null) {
                rejoinInv.remove(id);
                if (state == State.RUNNING) checkTeamsLeft();
            }
        }, secs * 20L);
    }

    public boolean canRejoin(Player p) {
        return state == State.RUNNING && rejoinTeam.containsKey(p.getUniqueId());
    }

    public void rejoin(Player p) {
        TeamColor c = rejoinTeam.remove(p.getUniqueId());
        ItemStack[] inv = rejoinInv.remove(p.getUniqueId());
        if (c == null || state != State.RUNNING) return;
        TeamState t = teams.get(c);
        snapshots.put(p.getUniqueId(), PlayerSnapshot.capture(p));
        p.setScoreboard(board);
        assign(p, t);
        spawn(p, t);
        if (inv != null) p.getInventory().setContents(inv);
        equipArmor(p, t);
        applyEnchants(p, t);
        p.showBossBar(t.bar);
        hideSpectatorsFrom(p);
        features.showBossBar(p);
        plugin.levels().applyTabName(p);
        broadcast(t.color.tag() + Msg.esc(p.getName()) + " <ok>ist zurück!");
    }

    public void leave(Player p, boolean teleport) {
        UUID id = p.getUniqueId();
        if (!snapshots.containsKey(id)) return;
        p.closeInventory();   // offene Menüs dürfen nach der Runde nichts mehr auslösen
        PlayerSnapshot snap = snapshots.remove(id);
        if (snap == null) return;
        votes.remove(id);
        botVotes.remove(id);
        botLevelVotes.remove(id);
        trailAt.remove(id);
        TeamColor c = playerTeam.remove(id);
        chosen.remove(id);
        respawning.remove(id);
        kits.remove(id);
        if (c != null) {
            TeamState t = teams.get(c);
            t.members.remove(id);
            p.hideBossBar(t.bar);
            org.bukkit.scoreboard.Team st = board.getTeam(c.name());
            if (st != null) st.removeEntry(p.getName());
            if (state == State.RUNNING && !leaveGrace && !tutorial()) {
                plugin.stats().add(id, p.getName(), "losses", 1);
                broadcast(c.tag() + Msg.esc(p.getName()) + " <mut>hat die Runde verlassen.");
            }
        }
        boolean wasSpectator = spectators.contains(id) || p.isInvisible();
        if (wasSpectator) unSpectate(p);
        features.hideBossBar(p);
        if (musicAt.remove(id) != null) de.crafterteam.cookies.util.Sfx.stopMusic(p);
        if (tutorial != null && tutorial.player.equals(id)) tutorial.stop();
        p.playerListName(null);
        if (teleport) snap.restore(p, plugin.lobby());
        else snap.restoreHere(p);
        if (state == State.RUNNING && !leaveGrace) checkTeamsLeft();
        spectators.remove(id);
        if (snapshots.isEmpty() && state != State.ENDING && !destroyed) plugin.games().gameEmpty(this);
        else if (privateGame && !leaveGrace && (state == State.WAITING || state == State.COUNTDOWN) && invited.contains(id) && !destroyed)
            plugin.games().cancelPrivate(this, Msg.esc(p.getName()) + " hat das Duell verlassen.");
        updateBoard();
    }

    /**
     * Lobby-Hotbar, aufgeräumt in drei Gruppen:
     * 0–3 diese Runde (Team, Kit, Abstimmung, Klasse) · 4 Cookies-Menü (alles andere) · 6 Tutorial (nur neue Spieler) · 8 Verlassen.
     */
    void lobbyItems(Player p) {
        PlayerInventory inv = p.getInventory();
        inv.clear();
        // ── Diese Runde ──
        TeamColor c = chosen.get(p.getUniqueId());
        inv.setItem(0, Items.tagged(c == null ? Material.WHITE_WOOL : c.wool(), 1, "team",
                "<pri><bold>Team wählen <dim>(Rechtsklick)", "<mut>Aktuell: " + (c == null ? "<txt>zufällig" : c.colored())));
        StartKit k = kits.get(p.getUniqueId());
        inv.setItem(1, Items.tagged(k == null ? Material.CHEST : k.icon(), 1, "kit", "<acc><bold>Start-Kit <dim>(Rechtsklick)",
                "<mut>Aktuell: <txt>" + (k == null ? "keins" : k.displayName())));
        GameClass gc = classes.get(p.getUniqueId());
        inv.setItem(3, Items.tagged(gc == null ? Material.IRON_HELMET : gc.icon(), 1, "class", "<info><bold>Klasse <dim>(Rechtsklick)",
                "<mut>Aktuell: <txt>" + (gc == null ? "keine" : gc.displayName())));
        if (!votingDone) inv.setItem(2, Items.tagged(Material.FILLED_MAP, 1, "vote", "<acc><bold>Map-Abstimmung <dim>(Rechtsklick)",
                "<mut>Landschaft, Teamgröße, Modus" + (botVotingOpen() ? " & Bots" : "")));
        // ── Alles andere gebündelt ──
        inv.setItem(4, Items.tagged(Material.NETHER_STAR, 1, "hub", "<logo> <txt><bold>Menü <dim>(Rechtsklick)",
                "<mut>Statistiken & Rang, Quests, Kosmetik,", "<mut>Keks-Duell, Clans, Regeln, Musik"));
        if (!privateGame) {
            de.crafterteam.cookies.stats.Stats.Entry se = plugin.stats().get(p.getUniqueId());
            if (se == null || se.get("tutorial_done") == 0)
                inv.setItem(6, Items.tagged(Material.LIGHT, 1, "tutorial", "<pri><bold>Tutorial <dim>(Rechtsklick)", "<mut>Geführte Proberunde – neu hier?"));
        }
        // ── Raus ──
        inv.setItem(8, Items.tagged(Material.RED_BED, 1, "leave", "<bad><bold>Verlassen <dim>(Rechtsklick)"));
    }

    public void chooseKit(Player p, StartKit k) {
        if (state != State.WAITING && state != State.COUNTDOWN) return;
        kits.put(p.getUniqueId(), k);
        Msg.send(p, "<mut>Start-Kit: <acc>" + k.displayName());
        lobbyItems(p);
    }

    public void chooseTeam(Player p, TeamColor c) {
        if (state != State.WAITING && state != State.COUNTDOWN) return;
        long count = chosen.values().stream().filter(x -> x == c).count();
        if (chosen.get(p.getUniqueId()) != c && count >= variant.teamSize()) {
            Msg.send(p, "<bad>Team " + c.colored() + " <bad>ist voll.");
            return;
        }
        chosen.put(p.getUniqueId(), c);
        Msg.send(p, "<mut>Du bist in Team " + c.colored() + "<mut>.");
        lobbyItems(p);
    }

    public void forceStart(Player by) {
        if (state != State.WAITING && state != State.COUNTDOWN) return;
        if (playerCount() < 1) return;
        forced = true;
        state = State.COUNTDOWN;
        countdown = Math.min(countdown <= 0 ? 6 : countdown, 6);
        broadcast("<acc>" + Msg.esc(by.getName()) + " <mut>startet die Runde!");
    }

    // ── Tick ─────────────────────────────────────────────────────────

    private void safeTick() {
        try {
            tick();
        } catch (Throwable t) {
            long now = System.currentTimeMillis();
            if (now - lastErrorLog < 10_000) return;   // sofort melden, aber nicht jeden Tick
            lastErrorLog = now;
            plugin.getLogger().log(java.util.logging.Level.SEVERE, "Fehler in der Runde", t);
        }
    }

    private void tick() {
        ticks++;
        if (paused) {
            if (ticks % 20 == 0) {
                actionbarAll("<bad><bold>Pausiert</bold> <mut>– ein Admin hat die Runde angehalten");
                updateBoard();
            }
            return;
        }
        if (state == State.RUNNING && ticks % 4 == 0 && plugin.getConfig().getBoolean("cosmetics.trails", true) && !tutorial()) {
            for (Player p : players()) {
                if (Cosmetic.selected(plugin, p, Cosmetic.Category.TRAIL) == null || team(p) == null || respawning.contains(p.getUniqueId())) continue;
                Location now = p.getLocation(), before = trailAt.put(p.getUniqueId(), now);
                if (before != null && before.getWorld() == now.getWorld() && before.distanceSquared(now) > 0.02) Cosmetic.playTrail(plugin, p);
            }
        }
        if (state == State.RUNNING) {
            for (TeamState t : teams.values()) {
                tickBuilder(t);
                for (Machine m : t.machines) m.tickBuild();
            }
            for (Bot b : new ArrayList<>(bots)) b.tick(ticks);
            features.tickBossMove();
            guards.removeIf(gd -> !gd.alive());
            for (Guard gd : new ArrayList<>(guards)) gd.tick(ticks);
            if (ticks % 5 == 0) tickMagnet();
        }
        if (ticks % 20 != 0) return;
        if (state == State.WAITING || state == State.COUNTDOWN) {
            tickMusic();
            if (lobbyHolo != null && ticks % 200 == 0 && lobbyHolo.isValid()) lobbyHolo.text(plugin.holograms().cycleText());
        }
        switch (state) {
            case WAITING -> {
                if (privateGame) {
                    long here = invited.stream().filter(id -> snapshots.containsKey(id)).count();
                    if (here >= invited.size() && here > 0) {
                        state = State.COUNTDOWN;
                        votingDone = true;
                        forced = true;
                        countdown = tutorial() ? 3 : plugin.getConfig().getInt("duel.countdown", 10);
                    } else if (ready && ++waitSeconds > 40) {   // Gegner offline oder in einer anderen Runde
                        waitSeconds = Integer.MIN_VALUE;
                        plugin.games().cancelPrivate(this, "Dein Gegner ist nicht gekommen.");
                    }
                    actionbarAll("<mut>Warte auf deinen Gegner …");
                    break;
                }
                int min = Math.max(1, plugin.getConfig().getInt("players.min", 2));
                if (playerCount() >= min) {
                    state = State.COUNTDOWN;
                    countdown = plugin.getConfig().getInt("countdown.normal", 60);
                    waitSeconds = 0;
                    broadcast("<ok>Genug Spieler! <mut>Start in <acc>" + countdown + " s<mut>.");
                } else if (botsEnabled() && playerCount() >= 1) {
                    int need = plugin.getConfig().getInt("bots.wait-seconds", 45);
                    if (++waitSeconds >= need) {
                        state = State.COUNTDOWN;
                        forced = true;
                        botStart = true;
                        countdown = Math.max(plugin.getConfig().getInt("voting.end-at", 20) + 5, 25);
                        waitSeconds = 0;
                        broadcast("<acc>Zu wenige Spieler – <txt>Bots <acc>füllen die leeren Teams auf! <mut>Start in " + countdown + " s.");
                    } else {
                        actionbarAll("<mut>Warte auf Spieler <txt>" + playerCount() + "<dim>/" + min + " <dim>| <mut>Bots kommen in <acc>" + (need - waitSeconds) + " s");
                        break;
                    }
                } else waitSeconds = 0;
                actionbarAll("<mut>Warte auf Spieler <txt>" + playerCount() + "<dim>/" + min);
            }
            case COUNTDOWN -> tickCountdown();
            case RUNNING -> tickRunning();
            default -> {
            }
        }
        updateBoard();
    }

    private void actionbarAll(String text) {
        Component c = Msg.mm(text);
        for (Player p : players()) p.sendActionBar(c);
    }

    private void tickCountdown() {
        int min = Math.max(1, plugin.getConfig().getInt("players.min", 2));
        if (playerCount() <= 0) {
            resetLobby();
            return;
        }
        if (botStart && playerCount() < min && !botsEnabled()) {
            resetLobby();
            broadcast("<mut>Ohne Bots – warte auf weitere Spieler.");
            return;
        }
        if (!forced && playerCount() < min) {
            resetLobby();
            broadcast("<bad>Zu wenige Spieler – Start abgebrochen.");
            return;
        }
        if (playerCount() >= maxPlayers()) countdown = Math.min(countdown, plugin.getConfig().getInt("countdown.full", 10));
        if (!votingDone && countdown <= plugin.getConfig().getInt("voting.end-at", 20)) resolveVote();
        if (switchTarget != null && countdown <= 5) {
            actionbarAll("<mut>Die gewählte Map wird generiert …");
            if (++switchWait > 90) {
                plugin.games().discard(switchTarget);
                switchFailed();
            }
            return;   // warten, bis die neue Map fertig ist
        }
        countdown--;
        if (countdown <= 0) {
            start();
            return;
        }
        for (Player p : players()) {
            p.setLevel(countdown);
            if (countdown <= 5 || countdown % 10 == 0) {
                p.showTitle(Title.title(Msg.mm("<acc><bold>" + countdown), Msg.mm("<mut>" + Msg.esc(variant.name())),
                        Title.Times.times(Duration.ZERO, Duration.ofMillis(900), Duration.ofMillis(200))));
                de.crafterteam.cookies.util.Sfx.TICK.play(p);
            }
        }
        actionbarAll("<mut>Start in <acc>" + countdown + " s <dim>| <txt>" + Msg.esc(variant.name()));
    }

    // ── Start ────────────────────────────────────────────────────────

    private void start() {
        state = State.RUNNING;
        // Teams auffüllen: gewählte zuerst, Rest auf die kleinsten Teams
        List<Player> all = players();
        all.removeIf(p -> spectators.contains(p.getUniqueId()));
        java.util.Collections.shuffle(all);
        fixedBotLevel = botLevel();
        boolean fillBots = tutorial() || (botsEnabled() && !duel() && plugin.getConfig().getBoolean("bots.fill-empty-teams", true));
        // Alle im selben Team und keine Bots? Dann gäbe es keinen Gegner → einer wechselt
        Set<TeamColor> wanted = new HashSet<>();
        for (Player p : all) wanted.add(chosen.get(p.getUniqueId()));
        Player moved = !fillBots && all.size() > 1 && wanted.size() == 1 && !wanted.contains(null) ? all.getLast() : null;
        for (Player p : all) {
            p.closeInventory();
            TeamColor c = chosen.get(p.getUniqueId());
            TeamState t = c == null ? null : teams.get(c);
            if (t != null && p != moved && t.members.size() < variant.teamSize()) assign(p, t);
        }
        if (moved != null) {
            assign(moved, teams.values().stream().min(Comparator.comparingInt(t -> t.members.size())).orElseThrow());
            Msg.send(moved, "<mut>Alle wollten ins selbe Team – du spielst für " + team(moved).color.colored() + "<mut>.");
        }
        for (Player p : all) {
            if (playerTeam.containsKey(p.getUniqueId())) continue;
            // Party-Teams: Mitglieder derselben Proxy-Party zusammen, solange Platz ist
            TeamState target = null;
            String party = plugin.getConfig().getBoolean("party-teams.enabled", true) ? plugin.lobbyDb().party(p.getUniqueId()) : null;
            if (party != null) {
                for (Player o : all) {
                    if (o.equals(p) || !party.equals(plugin.lobbyDb().party(o.getUniqueId()))) continue;
                    TeamState ot = team(o);
                    if (ot != null && ot.members.size() < variant.teamSize()) {
                        target = ot;
                        break;
                    }
                }
            }
            // Clan-Teams: Clan-Mitglieder zusammen, solange Platz ist
            de.crafterteam.cookies.net.LobbyDb.Clan clan = plugin.getConfig().getBoolean("clan-wars.enabled", true) ? plugin.lobbyDb().clan(p.getUniqueId()) : null;
            if (target == null && clan != null) {
                for (Player o : all) {
                    de.crafterteam.cookies.net.LobbyDb.Clan oc = plugin.lobbyDb().clan(o.getUniqueId());
                    if (o.equals(p) || oc == null || !oc.id().equals(clan.id())) continue;
                    TeamState ot = team(o);
                    if (ot != null && ot.members.size() < variant.teamSize()) {
                        target = ot;
                        break;
                    }
                }
            }
            if (target == null) target = teams.values().stream().min(Comparator.comparingInt(t -> t.members.size())).orElseThrow();
            assign(p, target);
        }
        if (customMap == null) MapGenerator.removeLobby(world);
        if (lobbyHolo != null) lobbyHolo.remove();
        lobbyHolo = null;
        detectClanWar();
        if (king()) {
            for (TeamState t : teams.values()) t.kingGoal = kingGoal();
            broadcast("<#FFD166><bold>👑 Keks-Königreich:</bold> <mut>Steht allein in der Mitte (" + (int) plugin.getConfig().getDouble("king.radius", 6)
                    + " Blöcke) – " + kingGoal() + " Punkte gewinnen. Cube-Blöcke geben Bonuspunkte.");
        }
        // Bots füllen leere Teams (Tutorial: ein passiver Gegner)
        if (tutorial()) {
            for (TeamState t : teams.values()) if (t.members.isEmpty()) addBot(t, true);
        } else if (botsEnabled() && !duel() && plugin.getConfig().getBoolean("bots.fill-empty-teams", true)) {
            int max = plugin.getConfig().getInt("bots.max", 4), added = 0;
            for (TeamState t : teams.values()) {
                if (added >= max) break;
                if (!t.members.isEmpty()) continue;
                addBot(t, false);
                added++;
            }
            if (added > 0) broadcast("<mut>" + added + " Bot" + (added > 1 ? "s spielen" : " spielt") + " mit. <dim>(Bot-Runden zählen nicht fürs Ranked)");
        }
        for (Player p : all) {
            TeamState t = team(p);
            p.setLevel(0);
            spawn(p, t);
            if (musicAt.remove(p.getUniqueId()) != null) de.crafterteam.cookies.util.Sfx.stopMusic(p);
            p.showTitle(Title.title(Msg.mm(tutorial() ? "<pri><bold>Tutorial" : duel() ? "<bad><bold>Keks-Duell" : "<logo>"),
                    Msg.mm("<mut>Fülle euren Cube als Erste mit Keksen!"),
                    Title.Times.times(Duration.ofMillis(300), Duration.ofSeconds(3), Duration.ofMillis(600))));
            de.crafterteam.cookies.util.Sfx.START.play(p);
            p.showBossBar(t.bar);
            if (tutorial()) continue;
            plugin.stats().add(p.getUniqueId(), p.getName(), "games", 1);
            plugin.levels().xp(p, 10);
            plugin.ranked().check(p);
            plugin.coins().earn(p, plugin.getConfig().getLong("coins.game", 10));
            plugin.quests().progress(p, de.crafterteam.cookies.stats.Quests.Type.PLAY, 1);
            if (duel()) {
                plugin.stats().add(p.getUniqueId(), p.getName(), "duels", 1);
                plugin.quests().progress(p, de.crafterteam.cookies.stats.Quests.Type.DUEL, 1);
            }
        }
        if (tutorial()) {
            Player tp = all.isEmpty() ? null : all.getFirst();
            if (tp != null) {
                tutorial = new Tutorial(this, tp.getUniqueId());
                tutorial.begin();
            }
            for (TeamState t : teams.values()) updateBar(t);
            return;
        }
        features.start();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (plugin.isEnabled()) plugin.games().lobby();   // nächste Wartelobby schon vorbereiten
        }, 20L * 20);
        broadcast("<acc><bold>Los geht's!</bold> <mut>In der Mitte fallen Kekse → einsammeln → beim <pri>Bäcker <mut>abgeben → euer Cube füllt sich.");
        broadcast("<mut>Kekse beim <ok>Bankier <mut>sichern, beim <acc>Händler <mut>Maschinen kaufen. Feinde können euren Cube zerstören!");
        for (TeamState t : teams.values()) updateBar(t);
    }

    private void assign(Player p, TeamState t) {
        t.members.add(p.getUniqueId());
        playerTeam.put(p.getUniqueId(), t.color);
        org.bukkit.scoreboard.Team st = board.getTeam(t.color.name());
        if (st != null) st.addEntry(p.getName());
        armorTier.putIfAbsent(p.getUniqueId(), new int[]{0, 0});
        roundStats.putIfAbsent(p.getUniqueId(), new int[4]);
    }

    /** (Wieder-)Einstieg an der eigenen Basis mit Kit. */
    void spawn(Player p, TeamState t) {
        boolean respawn = respawning.remove(p.getUniqueId());
        if (respawn) {
            // Gekaufte Items bleiben nach dem Tod (nur Kekse fallen) – nur Zustand zurücksetzen
            for (org.bukkit.potion.PotionEffect e : p.getActivePotionEffects()) p.removePotionEffect(e.getType());
            p.setHealth(PlayerSnapshot.maxHealth(p));
            p.setFoodLevel(20);
            p.setFireTicks(0);
            p.setFallDistance(0f);
        } else {
            PlayerSnapshot.reset(p);
        }
        p.setGameMode(GameMode.SURVIVAL);
        p.teleport(t.base.spawn);
        giveKit(p, t);
        applyEffects(p, t);
        p.setNoDamageTicks(60);
        if (!respawn) {
            StartKit k = kits.get(p.getUniqueId());
            if (k != null) k.apply(this, p, t);
        }
    }

    void giveKit(Player p, TeamState t) {
        PlayerInventory inv = p.getInventory();
        int[] tier = armorTier.getOrDefault(p.getUniqueId(), new int[]{0, 0});
        if (!hasSword(p)) inv.addItem(Items.kit(Material.WOODEN_SWORD, "<txt>Holzschwert"));
        Material pick = switch (tier[1]) {
            case 1 -> Material.IRON_PICKAXE;
            case 2 -> Material.DIAMOND_PICKAXE;
            default -> Material.STONE_PICKAXE;
        };
        boolean hasPick = false;
        for (ItemStack it : inv.getStorageContents()) if (it != null && it.getType().name().endsWith("_PICKAXE")) hasPick = true;
        if (!hasPick) inv.addItem(Items.kit(pick, "<txt>Spitzhacke"));
        inv.setItem(8, Items.model(Items.tagged(Material.NETHER_STAR, 1, "menu", "<acc><bold>Fortschritte & Info", "<mut>Rechtsklick"), "golden_cookie"));
        if (!hasTagged(p, "tracker"))
            inv.setItem(7, Items.tagged(Material.COMPASS, 1, "tracker", "<info><bold>Team-Kompass",
                    "<mut>Zeigt auf den nächsten Gegner", "<mut>Rechtsklick: <txt>Ping <mut>an dein Team (Blickpunkt)"));
        equipArmor(p, t);
        applyEnchants(p, t);
    }

    boolean hasTagged(Player p, String id) {
        for (ItemStack it : p.getInventory().getStorageContents()) if (id.equals(Items.id(it))) return true;
        return false;
    }

    boolean hasSword(Player p) {
        for (ItemStack it : p.getInventory().getStorageContents()) if (it != null && it.getType().name().endsWith("_SWORD")) return true;
        return false;
    }

    void equipArmor(Player p, TeamState t) {
        int tier = armorTier.getOrDefault(p.getUniqueId(), new int[]{0, 0})[0];
        PlayerInventory inv = p.getInventory();
        inv.setHelmet(Items.leather(Material.LEATHER_HELMET, t.color));
        inv.setChestplate(Items.leather(Material.LEATHER_CHESTPLATE, t.color));
        Material legs = switch (tier) {
            case 1 -> Material.CHAINMAIL_LEGGINGS;
            case 2 -> Material.IRON_LEGGINGS;
            case 3 -> Material.DIAMOND_LEGGINGS;
            default -> Material.LEATHER_LEGGINGS;
        };
        Material boots = switch (tier) {
            case 1 -> Material.CHAINMAIL_BOOTS;
            case 2 -> Material.IRON_BOOTS;
            case 3 -> Material.DIAMOND_BOOTS;
            default -> Material.LEATHER_BOOTS;
        };
        inv.setLeggings(tier == 0 ? Items.leather(legs, t.color) : Items.kit(legs, "<txt>Hose"));
        inv.setBoots(tier == 0 ? Items.leather(boots, t.color) : Items.kit(boots, "<txt>Schuhe"));
    }

    /** Team-Upgrades auf Schwerter & Rüstung legen. */
    void applyEnchants(Player p, TeamState t) {
        int sharp = t.level(Upgrade.SHARPNESS), prot = t.level(Upgrade.PROTECTION);
        PlayerInventory inv = p.getInventory();
        for (ItemStack it : inv.getStorageContents()) {
            if (it != null && it.getType().name().endsWith("_SWORD") && sharp > 0) it.addUnsafeEnchantment(Enchantment.SHARPNESS, sharp);
        }
        for (ItemStack it : inv.getArmorContents()) {
            if (it != null && prot > 0) it.addUnsafeEnchantment(Enchantment.PROTECTION, prot);
        }
    }

    void applyEffects(Player p, TeamState t) {
        int haste = t.level(Upgrade.HASTE);
        if (haste > 0) p.addPotionEffect(new PotionEffect(PotionEffectType.HASTE, PotionEffect.INFINITE_DURATION, haste - 1, false, false, true));
        if (t.level(Upgrade.SPEED) > 0) p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, PotionEffect.INFINITE_DURATION, 0, false, false, true));
    }

    // ── Laufende Runde ───────────────────────────────────────────────

    private void tickRunning() {
        seconds++;
        int limit = timeLimitSeconds();
        tickSpawners();
        int cap = plugin.getConfig().getInt("machines.storage", 96);
        if (tutorial != null) tutorial.second();
        else features.second();
        if (state != State.RUNNING) return;
        for (TeamState t : teams.values()) {
            double speed = (1 + 0.25 * t.level(Upgrade.MACHINE_SPEED)) * features.machineBoost * (rush() ? 2 : 1);
            for (Machine m : t.machines) m.tickSecond(speed, cap, seconds);
            if (seconds % 60 == 0 && t.level(Upgrade.INTEREST) > 0 && t.account > 0) {
                int gain = Math.min(16, Math.max(1, t.account * 3 / 100));
                t.account += gain;
                teamMessage(t, "<ok>Zinsen: <acc>+" + gain + " Kekse <mut>aufs Team-Konto.");
            }
            updateBar(t);
        }
        collectMachines();
        if (king()) {
            tickKing();
            if (state != State.RUNNING) return;
        }
        for (Player p : players()) {
            GameClass gc = classes.get(p.getUniqueId());
            TeamState t = team(p);
            if (gc == null || t == null || respawning.contains(p.getUniqueId())) continue;
            if (gc == GameClass.BAUMEISTER && seconds % 30 == 0) {
                int have = 0;
                for (ItemStack it : p.getInventory().getStorageContents()) if (it != null && it.getType() == t.color.wool()) have += it.getAmount();
                if (have < 64) Items.give(p, new ItemStack(t.color.wool(), Math.min(8, 64 - have)));
            }
            if (gc == GameClass.WAECHTER && seconds % 5 == 0
                    && p.getLocation().distanceSquared(new Location(world, t.base.cx, p.getLocation().getY(), t.base.cz)) < 16 * 16)
                p.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 120, 0, false, false, true));
        }
        // Regeneration auf der eigenen Insel
        for (Player p : players()) {
            TeamState t = team(p);
            if (t == null || respawning.contains(p.getUniqueId())) continue;
            if (t.level(Upgrade.REGEN) > 0 && p.getLocation().distanceSquared(new Location(world, t.base.cx, MapGenerator.Y, t.base.cz)) < 15 * 15)
                p.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 60, 0, false, false, true));
            Player near = nearestEnemy(p);
            if (near != null) p.setCompassTarget(near.getLocation());
            if (tutorial != null) continue;   // dort zeigt die Leiste das nächste Ziel
            p.sendActionBar(Msg.mm("<acc>🍪 " + Items.cookies(p) + " <dim>| <ok>Konto " + t.account + " <dim>| "
                    + t.color.tag() + (king() ? "Punkte " : "Cube ") + t.percent() + "%" + (t.queue > 0 ? " <dim>(+" + t.queue + ")" : "")));
        }
        if (limit > 0) {
            int left = limit - seconds;
            if (left == 300 || left == 60 || left == 10) broadcast("<acc>Noch " + (left >= 60 ? left / 60 + " Minute" + (left >= 120 ? "n" : "") : left + " Sekunden") + "!");
            if (left <= 0) {
                TeamState best = teams.values().stream().filter(x -> !x.members.isEmpty() || !x.bots.isEmpty())
                        .max(Comparator.comparingInt(this::score).thenComparingInt(x -> x.account)).orElse(null);
                end(best, king() ? "<mut>Zeit abgelaufen – die meisten Punkte gewinnen." : "<mut>Zeit abgelaufen – der vollste Cube gewinnt.");
            }
        }
    }

    // ── Keks-Quellen (Mitte, Ring, Lichtungen) ───────────────────────

    private org.bukkit.NamespacedKey spawnerKey;

    /** Kekse fallen von selbst auf die Goldblöcke – Mitte am meisten, Lichtungen am wenigsten. */
    private void tickSpawners() {
        if (spawnerKey == null) spawnerKey = new org.bukkit.NamespacedKey(plugin, "spawner");
        int speed = features.spawnerBoost * (rush() ? 2 : 1);
        for (int gi = 0; gi < layout.gold.size(); gi++) {
            int[] gp = layout.gold.get(gi);
            String kind = gi < sourceKinds.size() ? sourceKinds.get(gi) : "glade";
            if (kind.equals("skip")) continue;   // die 3×3-Mitte ist eine große Quelle
            int interval = Math.max(1, plugin.getConfig().getInt("spawners." + kind + ".interval", kind.equals("center") ? 3 : kind.equals("ring") ? 5 : 8) / speed);
            if (seconds % interval != 0) continue;
            int amount = plugin.getConfig().getInt("spawners." + kind + ".amount", kind.equals("center") ? 3 : 1);
            Location at = kind.equals("center") && !layout.custom ? new Location(world, 0.5, MapGenerator.Y + 3.1, 0.5)
                    : new Location(world, gp[0] + 0.5, gp[1] + 1.1, gp[2] + 0.5);
            // Nicht endlos stapeln: max. 64 liegende Kekse pro Quelle
            int lying = 0;
            for (org.bukkit.entity.Item it : world.getNearbyEntitiesByType(org.bukkit.entity.Item.class, at, 2.5))
                if (it.getItemStack().getType() == Items.COOKIE) lying += it.getItemStack().getAmount();
            if (lying >= plugin.getConfig().getInt("spawners.max-lying", 64)) continue;
            org.bukkit.entity.Item drop = world.dropItem(at, new ItemStack(Items.COOKIE, amount));
            drop.setVelocity(new org.bukkit.util.Vector(0, 0.05, 0));
            drop.getPersistentDataContainer().set(spawnerKey, org.bukkit.persistence.PersistentDataType.BYTE, (byte) 1);
            world.spawnParticle(Particle.WAX_OFF, at, 4, 0.3, 0.2, 0.3, 0);
        }
        // Keks-Magnet (Upgrade): Kekse in der Nähe fliegen zum Spieler
        for (TeamState t : teams.values()) {
            int lvl = t.level(Upgrade.GOLD_BONUS);
            if (lvl <= 0) continue;
            for (Player p : members(t)) {
                if (respawning.contains(p.getUniqueId())) continue;
                for (org.bukkit.entity.Item it : world.getNearbyEntitiesByType(org.bukkit.entity.Item.class, p.getLocation(), 2.0 + lvl * 2)) {
                    if (it.getItemStack().getType() == Items.COOKIE && it.getPickupDelay() <= 0) it.teleport(p.getLocation());
                }
            }
        }
    }

    /** Aufgesammelt: Kekse aus einer Quelle zählen für Fortschritte & Statistik. */
    void pickedUp(Player p, org.bukkit.entity.Item item) {
        if (spawnerKey == null || !item.getPersistentDataContainer().has(spawnerKey)) return;
        int n = item.getItemStack().getAmount();
        de.crafterteam.cookies.util.Sfx.PICKUP.play(p);
        earned(p, n);
        achieve(p, Achievement.FIRST_GOLD, 1);
        achieve(p, Achievement.GOLD_DIGGER, n);
        plugin.stats().add(p.getUniqueId(), p.getName(), "gold", n);
    }

    Player nearestEnemy(Player p) {
        TeamState own = team(p);
        Player best = null;
        double bd = Double.MAX_VALUE;
        for (TeamState t : teams.values()) {
            if (t == own) continue;
            for (Player o : members(t)) {
                if (respawning.contains(o.getUniqueId()) || !o.getWorld().equals(p.getWorld())) continue;
                double d = o.getLocation().distanceSquared(p.getLocation());
                if (d < bd) {
                    bd = d;
                    best = o;
                }
            }
        }
        return best;
    }

    void updateBar(TeamState t) {
        String text = king()
                ? "<#FFD166><bold>👑 Königreich</bold> <txt>" + t.kingPoints + "/" + kingGoal() + " <dim>| " + kingNote + " <dim>| <mut>Konto: <ok>" + t.account
                : t.color.tag() + "<bold>Euer Cube</bold> <txt>" + t.percent() + "% <dim>| <mut>In Arbeit: <pri>" + t.queue + " <dim>| <mut>Konto: <ok>" + t.account;
        if (!text.equals(t.lastBar)) {   // nur neu parsen & senden, wenn sich etwas geändert hat
            t.lastBar = text;
            t.bar.name(Msg.mm(text));
        }
        t.bar.progress((float) Math.max(0, Math.min(1, t.progress())));
    }

    /** Maschinen leeren, wenn jemand daneben steht (auch Gegner → Diebstahl!). */
    private void collectMachines() {
        for (Player p : players()) {
            TeamState pt = team(p);
            if (pt == null || p.getGameMode() != GameMode.SURVIVAL) continue;
            Location pl = p.getLocation();
            for (TeamState t : teams.values()) {
                for (Machine m : t.machines) {
                    if (!m.built() || (m.stored == 0 && m.storedBlocks == 0)) continue;
                    Location c = m.center();
                    double dx = c.getX() - pl.getX(), dz = c.getZ() - pl.getZ(), dy = pl.getY() - c.getY();
                    if (dx * dx + dz * dz > 2.6 * 2.6 || dy < -1 || dy > m.type.height() + 1) continue;
                    int got = m.stored, blocks = m.storedBlocks;
                    if (t != pt) {
                        if (classes.get(p.getUniqueId()) == GameClass.DIEB) got = (int) Math.round(got * 1.5);
                        if (guardedBy(t, c)) {
                            got /= 2;
                            blocks /= 2;
                            Msg.send(p, "<bad>Ein Wächter passt auf – du bekommst nur die Hälfte!");
                        }
                    }
                    m.stored = 0;
                    m.storedBlocks = 0;
                    m.updateLabel();
                    Items.giveCookies(p, got);
                    if (blocks > 0) Items.give(p, Items.cookieBlock(blocks));
                    de.crafterteam.cookies.util.Sfx.PICKUP.play(p);
                    earned(p, got);
                    if (t != pt) {
                        plugin.stats().add(p.getUniqueId(), p.getName(), "stolen", got);
                        String warn = "<bad>⚠ " + pt.color.tag() + Msg.esc(p.getName()) + " <bad>klaut aus eurer " + m.type.displayName() + "! <dim>(" + got + " Kekse)";
                        if (classes.get(p.getUniqueId()) == GameClass.DIEB) {
                            TeamState victim = t;
                            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                                if (state != State.RUNNING) return;
                                teamMessage(victim, warn);
                                for (Player o : members(victim)) de.crafterteam.cookies.util.Sfx.STEAL.play(o);
                            }, 60L);
                        } else {
                            teamMessage(t, warn);
                            for (Player o : members(t)) de.crafterteam.cookies.util.Sfx.STEAL.play(o);
                        }
                        achieve(p, Achievement.THIEF, 1);
                        quest(p, de.crafterteam.cookies.stats.Quests.Type.STEAL, got);
                    }
                }
            }
        }
    }

    /** Klasse Sammler: Kekse im Umkreis anziehen. */
    private void tickMagnet() {
        double r = plugin.getConfig().getDouble("classes.magnet-radius", 5);
        for (Player p : players()) {
            if (classes.get(p.getUniqueId()) != GameClass.SAMMLER || team(p) == null || respawning.contains(p.getUniqueId())) continue;
            for (org.bukkit.entity.Item it : world.getNearbyEntitiesByType(org.bukkit.entity.Item.class, p.getLocation(), r)) {
                if (it.getItemStack().getType() != Items.COOKIE) continue;
                org.bukkit.util.Vector v = p.getLocation().add(0, 0.5, 0).toVector().subtract(it.getLocation().toVector());
                if (v.lengthSquared() < 0.5) continue;
                it.setVelocity(v.normalize().multiply(0.35).setY(0.12));
            }
        }
    }

    /** Wächter-Klasse in der Nähe einer Maschine? */
    private boolean guardedBy(TeamState t, Location at) {
        for (Player o : members(t))
            if (classes.get(o.getUniqueId()) == GameClass.WAECHTER && !respawning.contains(o.getUniqueId())
                    && o.getWorld().equals(world) && o.getLocation().distanceSquared(at) < 8 * 8) return true;
        return false;
    }

    // ── Basis-Verteidigung ───────────────────────────────────────────

    /** Turm/Golem aufstellen (Item vom Händler). */
    boolean placeGuard(Player p, Guard.Type type, Location at) {
        TeamState t = team(p);
        if (t == null) return false;
        int max = plugin.getConfig().getInt(type == Guard.Type.TURM ? "guards.max-turrets" : "guards.max-golems", type == Guard.Type.TURM ? 2 : 1);
        long have = guards.stream().filter(gd -> gd.team == t && gd.type == type && gd.alive()).count();
        if (have >= max) {
            Msg.send(p, "<bad>Euer Team hat schon " + max + "× " + type.displayName + ".");
            return false;
        }
        Location base = new Location(world, t.base.cx + 0.5, at.getY(), t.base.cz + 0.5);
        double radius = plugin.getConfig().getDouble("guards.base-radius", 18);
        if (at.distanceSquared(base) > radius * radius) {
            Msg.send(p, "<bad>Nur in eurer Basis (" + (int) radius + " Blöcke um den Spawn).");
            return false;
        }
        guards.add(new Guard(this, t, type, at));
        teamMessage(t, "<ok>" + Msg.esc(p.getName()) + " <mut>hat einen <txt>" + type.displayName + " <mut>aufgestellt.");
        return true;
    }

    Guard guard(org.bukkit.entity.Entity e) {
        for (Guard gd : guards) if (gd.body.getUniqueId().equals(e.getUniqueId())) return gd;
        return null;
    }

    // ── Keks-Königreich ──────────────────────────────────────────────

    int kingGoal() {
        return Math.max(50, plugin.getConfig().getInt("king.goal", 300));
    }

    /** Jede Sekunde: wer allein in der Mitte steht, bekommt Punkte. */
    private void tickKing() {
        Location hill = centerSource();
        double r = plugin.getConfig().getDouble("king.radius", 6);
        java.util.Set<TeamState> inside = new java.util.HashSet<>();
        for (Player p : players()) {
            TeamState t = team(p);
            if (t == null || respawning.contains(p.getUniqueId()) || p.getGameMode() != GameMode.SURVIVAL) continue;
            Location l = p.getLocation();
            double dx = l.getX() - hill.getX(), dz = l.getZ() - hill.getZ();
            if (dx * dx + dz * dz <= r * r && Math.abs(l.getY() - hill.getY()) < 6) inside.add(t);
        }
        for (Bot b : bots) if (b.alive() && b.body.getLocation().distanceSquared(hill) <= r * r) inside.add(b.team);
        // Ring sichtbar machen
        for (int i = 0; i < 24; i++) {
            double a = Math.PI * 2 * i / 24;
            world.spawnParticle(Particle.DUST, hill.clone().add(Math.cos(a) * r, 0.3, Math.sin(a) * r), 1, 0, 0, 0, 0,
                    new Particle.DustOptions(inside.size() == 1 ? org.bukkit.Color.fromRGB(0xFFD166) : org.bukkit.Color.fromRGB(0xFF5E5B), 1.4f));
        }
        if (inside.size() == 1) {
            TeamState t = inside.iterator().next();
            t.kingPoints += plugin.getConfig().getInt("king.points-per-second", 2);
            kingNote = t.color.colored() + " <mut>hält die Mitte";
        } else kingNote = inside.isEmpty() ? "<mut>Die Mitte ist frei!" : "<bad>⚔ Mitte umkämpft!";
        for (TeamState t : teams.values()) updateBar(t);
        // Ziel auch prüfen, wenn die letzten Punkte aus Cube-Blöcken kamen
        TeamState best = teams.values().stream().max(Comparator.comparingInt(this::score)).orElse(null);
        if (best != null && best.kingPoints >= kingGoal() && state == State.RUNNING) end(best, best.color.colored() + " <mut>regiert das <#FFD166>Keks-Königreich<mut>!");
    }

    private String kingNote = "<mut>Haltet die Mitte!";

    /** Wertung für Platzierung & Bestenliste: im Königreich die Punkte, sonst gefüllte Cube-Blöcke. */
    int score(TeamState t) {
        return king() ? t.kingPoints : t.filled;
    }

    /** Pro Tick: der Lehrling setzt bezahlte Blöcke in den Cube. */
    private void tickBuilder(TeamState t) {
        if (t.queue <= 0) return;
        int interval = switch (t.level(Upgrade.BUILD_SPEED)) {
            case 1 -> 14;
            case 2 -> 9;
            case 3 -> 5;
            default -> 20;
        };
        if (++t.builderTicks < interval) return;
        t.builderTicks = 0;
        for (int i = 0; i < t.base.cubeCells.size(); i++) {
            int[] c = t.base.cubeCells.get(i);
            Block b = world.getBlockAt(c[0], c[1], c[2]);
            if (b.getType() == Items.COOKIE_BLOCK) continue;
            b.setType(Items.COOKIE_BLOCK, false);
            if (king()) t.kingPoints += plugin.getConfig().getInt("king.points-per-block", 1);
            t.history.add(new int[]{seconds, i, 1});
            t.queue--;
            t.filled++;
            world.spawnParticle(Particle.ITEM, b.getLocation().add(0.5, 0.5, 0.5), 6, 0.3, 0.3, 0.3, 0.05, new ItemStack(Material.COOKIE));
            de.crafterteam.cookies.util.Sfx.CUBE.play(world, b.getLocation());
            if (t.helper != null) t.helper.swingMainHand();
            cubeChanged(t);
            return;
        }
        // Cube voll → Sieg
        t.queue = 0;
        cubeChanged(t);
    }

    void cubeChanged(TeamState t) {
        updateCubeLabel(t);
        updateBar(t);
        if (!t.halfAnnounced && t.progress() >= 0.5) {
            t.halfAnnounced = true;
            broadcast(t.color.colored() + (king() ? " <mut>hat schon <acc>die Hälfte <mut>der Punkte!" : " <mut>hat den Cube schon <acc>zur Hälfte <mut>gefüllt!"));
            for (Player p : members(t)) achieve(p, Achievement.HALF, 1);
        }
        if (t.filled >= t.cubeSize() && state == State.RUNNING) end(t, t.color.colored() + " <mut>hat den Cube komplett gefüllt!");
    }

    /** Bäcker: Kekse für n Cube-Blöcke bezahlen. */
    int costPerBlock(TeamState t) {
        int base = duel() ? plugin.getConfig().getInt("duel.cost-per-block", 2)
                : rush() ? plugin.getConfig().getInt("rush.cost-per-block", 2) : plugin.getConfig().getInt("cube.cost-per-block", 4);
        return Math.max(1, base - t.level(Upgrade.DISCOUNT) - features.cubeDiscount);
    }

    /** Wie viele Blöcke noch sinnvoll sind (Cube-Platz minus Warteschlange). */
    int openSlots(TeamState t) {
        return Math.max(0, t.cubeSize() - t.filled - t.queue);
    }

    void earned(Player p, int cookies) {
        if (cookies <= 0) return;
        int[] rs = roundStats.get(p.getUniqueId());
        if (rs != null) rs[2] += cookies;
        plugin.stats().add(p.getUniqueId(), p.getName(), "cookies", cookies);
        quest(p, de.crafterteam.cookies.stats.Quests.Type.COLLECT, cookies);
    }

    /** Quest-Fortschritt (nicht im Tutorial). */
    void quest(Player p, de.crafterteam.cookies.stats.Quests.Type type, int amount) {
        if (!tutorial()) plugin.quests().progress(p, type, amount);
    }

    // ── Fortschritte ─────────────────────────────────────────────────

    public int progressOf(Player p, Achievement a) {
        return progress.getOrDefault(p.getUniqueId(), Map.of()).getOrDefault(a, 0);
    }

    void achieve(Player p, Achievement a, int amount) {
        Map<Achievement, Integer> m = progress.computeIfAbsent(p.getUniqueId(), k -> new EnumMap<>(Achievement.class));
        int before = m.getOrDefault(a, 0);
        if (before >= a.goal()) return;
        int now = Math.min(a.goal(), before + amount);
        m.put(a, now);
        if (now >= a.goal()) {
            Items.giveCookies(p, a.reward());
            earned(p, a.reward());
            Msg.send(p, "<acc>★ Fortschritt: <txt>" + a.displayName() + " <ok>+" + a.reward() + " Kekse");
            p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.6f, 1.4f);
        }
    }

    // ── Kämpfe & Tod ─────────────────────────────────────────────────

    void damaged(Player victim, Player by) {
        if (by == null || by.equals(victim)) return;
        lastDamager.put(victim.getUniqueId(), by.getUniqueId());
        lastDamageAt.put(victim.getUniqueId(), System.currentTimeMillis());
    }

    /** Eigener Tod ohne Todesbildschirm: Kekse fallen, 5 s Zuschauer, dann Respawn. */
    void kill(Player p, boolean voidDeath) {
        TeamState t = team(p);
        if (t == null || respawning.contains(p.getUniqueId())) return;
        respawning.add(p.getUniqueId());
        p.closeInventory();   // Kekse am Mauszeiger zählen mit, kein Einkaufen als Toter
        Player killer = null;
        Long at = lastDamageAt.remove(p.getUniqueId());
        UUID killerId = lastDamager.remove(p.getUniqueId());
        if (at != null && killerId != null && System.currentTimeMillis() - at < 12_000) killer = Bukkit.getPlayer(killerId);
        Bot botKiller = null;
        Long bAt = botDamageAt.remove(p.getUniqueId());
        Bot bk = botDamager.remove(p.getUniqueId());
        if (killer == null && bAt != null && bk != null && System.currentTimeMillis() - bAt < 8_000) botKiller = bk;
        int cookies = Items.take(p, Items.COOKIE, Integer.MAX_VALUE);
        int blocks = Items.take(p, Items.COOKIE_BLOCK, Integer.MAX_VALUE);
        Location deathLoc = p.getLocation();
        if (killer != null && team(killer) != null) {
            // Killer bekommt Belohnung; bei Void-Tod direkt auch die Beute
            int reward = plugin.getConfig().getInt("kill-reward", 3) + (t.bounty ? plugin.getConfig().getInt("bounty.reward", 5) : 0);
            if (t.bounty) Msg.send(killer, "<acc>Kopfgeld! <mut>+" + plugin.getConfig().getInt("bounty.reward", 5) + " Extra-Kekse");
            plugin.levels().xp(killer, 3);
            Items.giveCookies(killer, reward + (voidDeath ? cookies : 0));
            if (voidDeath && blocks > 0) Items.give(killer, Items.cookieBlock(blocks));
            earned(killer, reward);
            de.crafterteam.cookies.util.Sfx.KILL.play(killer);
            quest(killer, de.crafterteam.cookies.stats.Quests.Type.KILLS, 1);
            Cosmetic.playKill(plugin, killer, deathLoc);
            plugin.coins().earn(killer, plugin.getConfig().getLong("coins.kill", 2));
            int[] ks = roundStats.get(killer.getUniqueId());
            if (ks != null) ks[0]++;
            plugin.stats().add(killer.getUniqueId(), killer.getName(), "kills", 1);
            achieve(killer, Achievement.FIRST_KILL, 1);
            achieve(killer, Achievement.HUNTER, 1);
            broadcast(t.color.tag() + Msg.esc(p.getName()) + " <mut>wurde von " + team(killer).color.tag() + Msg.esc(killer.getName())
                    + " <mut>" + (voidDeath ? "ins Leere gestoßen" : "vernascht") + (cookies > 0 ? " <dim>(" + cookies + " 🍪)" : "") + "<mut>.");
        } else if (botKiller != null) {
            if (voidDeath) botKiller.carried += cookies;
            broadcast(t.color.tag() + Msg.esc(p.getName()) + " <mut>wurde von " + botKiller.display() + " <mut>" + (voidDeath ? "ins Leere gestoßen" : "vernascht") + ".");
        } else {
            broadcast(t.color.tag() + Msg.esc(p.getName()) + " <mut>" + (voidDeath ? "ist ins Leere gefallen" : "ist gestorben") + ".");
        }
        if (!voidDeath) {
            for (int left = cookies; left > 0; left -= 64) world.dropItemNaturally(deathLoc, new ItemStack(Items.COOKIE, Math.min(64, left)));
            if (blocks > 0) world.dropItemNaturally(deathLoc, Items.cookieBlock(blocks));
        }
        int[] vs = roundStats.get(p.getUniqueId());
        if (vs != null) vs[1]++;
        plugin.stats().add(p.getUniqueId(), p.getName(), "deaths", 1);
        p.setGameMode(GameMode.SPECTATOR);
        p.setHealth(PlayerSnapshot.maxHealth(p));
        p.setFireTicks(0);
        if (voidDeath || deathLoc.getY() < MapGenerator.Y - 10) p.teleport(new Location(world, t.base.cx + 0.5, MapGenerator.Y + 15, t.base.cz + 0.5));
        int delay = plugin.getConfig().getInt("respawn-seconds", 5);
        for (int i = delay; i >= 1; i--) {
            int s = i;
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (respawning.contains(p.getUniqueId()) && p.isOnline())
                    p.showTitle(Title.title(Msg.mm("<bad>Vernascht!"), Msg.mm("<mut>Respawn in <txt>" + s),
                            Title.Times.times(Duration.ZERO, Duration.ofMillis(1100), Duration.ZERO)));
            }, (delay - i) * 20L);
        }
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!p.isOnline() || state != State.RUNNING || !respawning.contains(p.getUniqueId())) return;
            TeamState now = team(p);
            if (now != null) spawn(p, now);
        }, delay * 20L);
    }

    private void checkTeamsLeft() {
        List<TeamState> alive = teams.values().stream().filter(t -> !t.members.isEmpty() || rejoinTeam.containsValue(t.color) || !t.bots.isEmpty()).toList();
        boolean humans = !playerTeam.isEmpty() || !rejoinTeam.isEmpty();
        if (!humans) end(null, "<mut>Niemand mehr da.");
        else if (alive.size() == 1 && state == State.RUNNING) end(alive.getFirst(), "<mut>Alle anderen Teams haben aufgegeben.");
    }

    // ── Ende ─────────────────────────────────────────────────────────

    void end(TeamState win, String reason) {
        if (state == State.ENDING) return;
        state = State.ENDING;
        respawning.clear();   // sonst überschreibt "Respawn in …" den Sieg-Titel
        for (Player p : players()) p.closeInventory();
        winner = win == null ? null : win.color;
        features.stop();
        for (Bot b : bots) b.remove();
        for (Guard gd : guards) gd.remove();
        guards.clear();
        if (tutorial != null) tutorial.stop();
        if (plugin.isEnabled()) plugin.games().lobby();   // nächste Runde schon generieren
        if (!tutorial()) {
            for (Player p : players()) {
                if (team(p) == null) continue;
                plugin.ratings().played(p.getUniqueId(), variant.name());
                if (plugin.getConfig().getBoolean("map-rating.enabled", true) && !duel())
                    Bukkit.getScheduler().runTaskLater(plugin, () -> {
                        if (!p.isOnline()) return;
                        StringBuilder sb = new StringBuilder("<mut>Wie fandest du <txt>" + Msg.esc(variant.name()) + "<mut>? ");
                        for (int i = 1; i <= 5; i++)
                            sb.append("<click:run_command:'/cookies bewerten ").append(i).append("'><hover:show_text:'").append(i).append(" Stern").append(i > 1 ? "e" : "")
                                    .append("'><acc>[").append("★".repeat(i)).append("]</hover></click> ");
                        Msg.send(p, sb.toString());
                    }, 60L);
            }
            discordResult(win, reason);
        }
        broadcast(reason);
        for (Player p : players()) {
            TeamState t = team(p);
            boolean won = win != null && t == win;
            p.showTitle(Title.title(Msg.mm(win == null ? "<mut>Unentschieden" : t == null ? "<acc><bold>Runde vorbei" : won ? "<acc><bold>Gewonnen!" : "<bad><bold>Verloren"),
                    Msg.mm(win == null ? "" : "Team " + win.color.colored() + " <mut>gewinnt"),
                    Title.Times.times(Duration.ofMillis(300), Duration.ofSeconds(4), Duration.ofSeconds(1))));
            (won || t == null ? de.crafterteam.cookies.util.Sfx.WIN : de.crafterteam.cookies.util.Sfx.LOSE).play(p);
            if (t != null && !tutorial()) {
                if (won) {
                    quest(p, de.crafterteam.cookies.stats.Quests.Type.WIN, 1);
                    if (king()) plugin.stats().add(p.getUniqueId(), p.getName(), "king_wins", 1);
                    if (duel()) plugin.stats().add(p.getUniqueId(), p.getName(), "duel_wins", 1);
                }
                if (win != null) plugin.stats().add(p.getUniqueId(), p.getName(), won ? "wins" : "losses", 1);
                int[] rs = roundStats.get(p.getUniqueId());
                plugin.levels().xp(p, (won ? 50 : 15) + (rs == null ? 0 : rs[3]));
                p.setGameMode(GameMode.ADVENTURE);
                p.setAllowFlight(true);
                p.setFlying(true);
            }
        }
        // Ranked: Platzierung nach Cube-Füllstand (Sieger immer Platz 1)
        List<TeamState> order = new ArrayList<>(teams.values());
        order.sort(Comparator.comparingInt((TeamState t) -> t == win ? Integer.MIN_VALUE : -score(t)));
        List<List<Player>> placement = new ArrayList<>();
        for (TeamState t : order) placement.add(members(t));
        String eloKey = duel() ? "duel_elo" : "elo";
        boolean ranked = bots.isEmpty() && !tutorial() && (!privateGame || duel());
        Map<UUID, Integer> elo = ranked ? plugin.ranked().apply(placement, eloKey) : Map.of();
        if (!ranked && !tutorial() && !bots.isEmpty()) broadcast("<dim>Bot-Runde – kein Ranked.");
        if (ranked) settleClanWar(order, win);
        for (Player p : players()) {
            Integer d = elo.get(p.getUniqueId());
            if (d != null) Msg.send(p, "<mut>" + (duel() ? "Duell-Elo" : "Elo") + ": <txt>" + plugin.ranked().elo(p.getUniqueId(), eloKey) + " <dim>("
                    + (d >= 0 ? "<ok>+" : "<bad>") + d + "<dim>) " + de.crafterteam.cookies.stats.Ranked.tier(plugin.ranked().elo(p.getUniqueId(), eloKey)).colored());
            if (win != null && team(p) == win) {
                plugin.coins().earn(p, plugin.getConfig().getLong("coins.win", 50));
                Cosmetic.playWin(plugin, p);
            }
        }
        // Turnier-System: Teams nach Cube-Füllstand (Sieger Platz 1), Kills pro Spieler
        if (!tutorial() && de.crafterteam.cookies.util.TurnierHook.active()) {
            de.crafterteam.cookies.util.TurnierHook.Result report = de.crafterteam.cookies.util.TurnierHook.result("cookies");
            for (int i = 0; i < order.size(); i++) {
                for (UUID id : order.get(i).members) {
                    int[] rs = roundStats.get(id);
                    report.add(id, Bukkit.getOfflinePlayer(id).getName(), i + 1, rs == null ? 0 : rs[0], 0);
                }
            }
            report.send();
        }
        summary();
        if (win != null) celebrate(win);
        plugin.stats().save();
        int replay = win != null ? startReplay(win) : 0;
        Bukkit.getScheduler().runTaskLater(plugin, () -> plugin.games().finished(this), plugin.getConfig().getInt("end-seconds", 12) * 20L + replay);
    }

    // ── Sieg-Replay ──────────────────────────────────────────────────

    /** Kamerafahrt um den Sieger-Cube, der sich im Zeitraffer füllt. Gibt die Dauer in Ticks zurück. */
    private int startReplay(TeamState t) {
        if (!plugin.getConfig().getBoolean("replay.enabled", true) || t.history.isEmpty()) return 0;
        int dur = plugin.getConfig().getInt("replay.seconds", 8) * 20;
        int delay = 60;   // erst Titel zeigen
        List<int[]> events = new ArrayList<>(t.history);
        int maxT = Math.max(1, events.getLast()[0]);
        int[] mid = t.base.cubeCells.get(t.base.cubeCells.size() / 2);
        Location center = new Location(world, mid[0] + 0.5, mid[1], mid[2] + 0.5);
        Map<UUID, GameMode> modes = new HashMap<>();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (destroyed) return;
            broadcast("<acc><bold>Replay:</bold> <mut>So hat " + t.color.colored() + " <mut>den Cube gefüllt …");
            for (int[] c : t.base.cubeCells) world.getBlockAt(c[0], c[1], c[2]).setType(Material.AIR, false);
            for (Player p : players()) {
                modes.put(p.getUniqueId(), p.getGameMode());
                p.setGameMode(GameMode.SPECTATOR);
            }
        }, delay);
        int[] idx = {0};
        for (int tk = 0; tk <= dur; tk++) {
            int tick = tk;
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (destroyed) return;
                double until = maxT * (tick / (double) dur);
                while (idx[0] < events.size() && events.get(idx[0])[0] <= until) {
                    int[] ev = events.get(idx[0]++);
                    int[] c = t.base.cubeCells.get(ev[1]);
                    world.getBlockAt(c[0], c[1], c[2]).setType(ev[2] > 0 ? Items.COOKIE_BLOCK : Material.AIR, false);
                    if (ev[2] > 0 && tick % 2 == 0) world.playSound(center, Sound.BLOCK_MUD_BRICKS_PLACE, 0.4f, 1.5f);
                }
                double a = tick / (double) dur * Math.PI * 2;
                Location cam = center.clone().add(Math.cos(a) * 11, 6, Math.sin(a) * 11);
                cam.setDirection(center.clone().add(0, 2, 0).toVector().subtract(cam.toVector()));
                for (Player p : players()) p.teleport(cam);
            }, delay + 1L + tk);
        }
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (destroyed) return;
            for (Player p : players()) {
                GameMode m = modes.get(p.getUniqueId());
                p.setGameMode(m == null || m == GameMode.SPECTATOR ? GameMode.ADVENTURE : m);
                p.setAllowFlight(true);
                p.setFlying(true);
            }
        }, delay + dur + 5L);
        return delay + dur + 20;
    }

    private void summary() {
        List<String> lines = new ArrayList<>();
        lines.add("<dim>━━━━━━━━━━━━━━━━━━━━━━━━━━━━");
        lines.add("  <logo> <dim>| <mut>Ergebnis");
        teams.values().stream().sorted(Comparator.comparingInt((TeamState t) -> -score(t))).forEach(t ->
                lines.add("  " + t.color.colored() + " <txt>" + t.percent() + "% <dim>" + Msg.bar(t.progress(), 12, "acc")));
        UUID mvp = null;
        int best = -1;
        for (Map.Entry<UUID, int[]> e : roundStats.entrySet()) {
            int score = e.getValue()[2] + e.getValue()[0] * 5;
            if (score > best) {
                best = score;
                mvp = e.getKey();
            }
        }
        if (mvp != null) {
            int[] s = roundStats.get(mvp);
            org.bukkit.OfflinePlayer op = Bukkit.getOfflinePlayer(mvp);
            lines.add("  <acc>MVP: <txt>" + Msg.esc(String.valueOf(op.getName())) + " <dim>(" + s[2] + " Kekse, " + s[0] + " Kills)");
        }
        lines.add("<dim>━━━━━━━━━━━━━━━━━━━━━━━━━━━━");
        for (Player p : players()) for (String l : lines) p.sendMessage(Msg.mm(l));
    }

    private void celebrate(TeamState t) {
        int[] c = t.base.cubeCells.get(t.base.cubeCells.size() / 2);
        for (int i = 0; i < 8; i++) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (world.getPlayers().isEmpty()) return;
                Location l = new Location(world, c[0] + 0.5 + (Math.random() - 0.5) * 6, c[1] + 3, c[2] + 0.5 + (Math.random() - 0.5) * 6);
                world.spawn(l, Firework.class, fw -> {
                    var meta = fw.getFireworkMeta();
                    meta.addEffect(FireworkEffect.builder().with(FireworkEffect.Type.BALL_LARGE).withColor(t.color.armor(), Color.fromRGB(0xE0A458)).withFlicker().build());
                    meta.setPower(1);
                    fw.setFireworkMeta(meta);
                });
            }, i * 15L);
        }
    }

    /** Rundenergebnis an Discord. */
    private void discordResult(TeamState win, String reason) {
        List<de.crafterteam.cookies.util.Discord.Field> f = new ArrayList<>();
        f.add(new de.crafterteam.cookies.util.Discord.Field("Map", variant.name(), true));
        f.add(new de.crafterteam.cookies.util.Discord.Field("Dauer", String.format("%d:%02d", seconds / 60, seconds % 60), true));
        if (win != null) {
            StringBuilder names = new StringBuilder();
            for (Player p : members(win)) names.append(names.isEmpty() ? "" : ", ").append(p.getName());
            for (Bot b : win.bots) names.append(names.isEmpty() ? "" : ", ").append("[Bot] ").append(b.name);
            f.add(new de.crafterteam.cookies.util.Discord.Field("Sieger", "Team " + win.color.displayName() + ": " + names, false));
        }
        StringBuilder standings = new StringBuilder();
        for (TeamState t : teams.values())
            standings.append(t.color.displayName()).append(": ").append(king() ? t.kingPoints + " Punkte" : t.percent() + " %").append('\n');
        f.add(new de.crafterteam.cookies.util.Discord.Field("Stand", standings.toString(), false));
        de.crafterteam.cookies.util.Discord.send(plugin, "games", "🍪 Runde vorbei" + (duel() ? " (Duell)" : ""),
                de.crafterteam.cookies.util.Discord.plain(reason), 0xE8A33D, f);
    }

    // ── Bots ─────────────────────────────────────────────────────────

    /** Bots in dieser Runde? Server-Schalter (bots.enabled) + Abstimmung der Spieler in der Lobby. */
    boolean botsEnabled() {
        if (!plugin.getConfig().getBoolean("bots.enabled", true) || privateGame) return false;
        int yes = 0, no = 0;
        for (Map.Entry<UUID, Boolean> e : botVotes.entrySet()) {
            if (!snapshots.containsKey(e.getKey())) continue;
            if (e.getValue()) yes++;
            else no++;
        }
        if (yes == no) return plugin.getConfig().getBoolean("bots.default", true);
        return yes > no;
    }

    public boolean botVotingOpen() {
        return plugin.getConfig().getBoolean("bots.enabled", true) && plugin.getConfig().getBoolean("bots.vote", true)
                && !privateGame && (state == State.WAITING || state == State.COUNTDOWN);
    }

    public int botVotes(boolean yes) {
        int n = 0;
        for (Map.Entry<UUID, Boolean> e : botVotes.entrySet()) if (e.getValue() == yes && snapshots.containsKey(e.getKey())) n++;
        return n;
    }

    public void voteBots(Player p, boolean yes) {
        if (!botVotingOpen()) return;
        boolean before = botsEnabled();
        botVotes.put(p.getUniqueId(), yes);
        boolean after = botsEnabled();
        if (before != after) broadcast("<mut>Abstimmung: Diese Runde " + (after ? "<ok>mit Bots" : "<bad>ohne Bots") + "<mut>.");
        else Msg.send(p, "<mut>Deine Stimme: " + (yes ? "<ok>mit Bots" : "<bad>ohne Bots"));
    }

    void addBot(TeamState t, boolean passive) {
        // Skins aus bots.skins ("Skin-Account" oder "Skin-Account:Anzeigename"), der Reihe nach vergeben
        List<String> skins = plugin.getConfig().getStringList("bots.skins");
        String skin = null, name = null;
        for (String entry : skins) {
            if (entry.trim().equalsIgnoreCase("FireRaizer:Admin_Dummi")) entry = "admin_dummi.png:Admin_Dummi";   // alter Eintrag
            String[] parts = entry.split(":", 2);
            String sk = parts[0].trim(), nm = parts.length > 1 ? parts[1].trim() : sk;
            if (sk.isEmpty() || bots.stream().anyMatch(b -> nm.equals(b.name))) continue;
            skin = sk;
            name = nm;
            break;
        }
        if (name == null) {   // mehr Bots als Skins → Keks-Namen, Skins wiederholen
            List<String> free = new ArrayList<>(Bot.NAMES);
            for (Bot b : bots) free.remove(b.name);
            name = free.isEmpty() ? "Bot" + (bots.size() + 1) : free.get(java.util.concurrent.ThreadLocalRandom.current().nextInt(free.size()));
            if (!skins.isEmpty()) {
                String e = skins.get(bots.size() % skins.size()).trim();
                if (e.equalsIgnoreCase("FireRaizer:Admin_Dummi")) e = "admin_dummi.png";
                skin = e.split(":", 2)[0].trim();
            }
        }
        Bot b = new Bot(this, t, name, passive);
        b.skin = skin;
        bots.add(b);
        t.bots.add(b);
        b.spawn();
    }

    Bot bot(org.bukkit.entity.Entity e) {
        for (Bot b : bots) if (b.body != null && b.body.getUniqueId().equals(e.getUniqueId())) return b;
        return null;
    }

    void botHit(Player victim, Bot by) {
        botDamager.put(victim.getUniqueId(), by);
        botDamageAt.put(victim.getUniqueId(), System.currentTimeMillis());
    }

    /** Bot besiegt (Killer kann null sein). */
    void botKilled(Bot b, Player killer, int lostCookies) {
        if (killer != null && team(killer) != null) {
            int reward = plugin.getConfig().getInt("kill-reward", 3);
            Items.giveCookies(killer, reward);
            earned(killer, reward);
            de.crafterteam.cookies.util.Sfx.KILL.play(killer);
            Cosmetic.playKill(plugin, killer, killer.getLocation());
            int[] ks = roundStats.get(killer.getUniqueId());
            if (ks != null) ks[0]++;
            broadcast(b.display() + " <mut>wurde von " + team(killer).color.tag() + Msg.esc(killer.getName()) + " <mut>vernascht"
                    + (lostCookies > 0 ? " <dim>(" + lostCookies + " 🍪)" : "") + "<mut>.");
        } else {
            broadcast(b.display() + " <mut>ist gestorben.");
        }
    }

    // ── Clan-Kriege ──────────────────────────────────────────────────

    /** Bestehen mind. 2 Teams komplett aus je einem (anderen) Clan → Clan-Krieg. */
    private void detectClanWar() {
        clanTeams.clear();
        if (!plugin.getConfig().getBoolean("clan-wars.enabled", true) || !plugin.lobbyDb().clansAvailable() || privateGame && !duel()) return;
        int min = plugin.getConfig().getInt("clan-wars.min-members", 2);
        for (TeamState t : teams.values()) {
            if (t.members.size() < Math.min(min, variant.teamSize())) continue;
            de.crafterteam.cookies.net.LobbyDb.Clan c = null;
            boolean same = true;
            for (UUID id : t.members) {
                de.crafterteam.cookies.net.LobbyDb.Clan pc = plugin.lobbyDb().clan(id);
                if (pc == null || (c != null && !c.id().equals(pc.id()))) {
                    same = false;
                    break;
                }
                c = pc;
            }
            if (same && c != null) clanTeams.put(t.color, c);
        }
        java.util.Set<String> distinct = new java.util.HashSet<>();
        for (de.crafterteam.cookies.net.LobbyDb.Clan c : clanTeams.values()) distinct.add(c.id());
        if (distinct.size() < 2) {
            clanTeams.clear();
            return;
        }
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<TeamColor, de.crafterteam.cookies.net.LobbyDb.Clan> e : clanTeams.entrySet())
            sb.append(sb.isEmpty() ? "" : " <mut>vs ").append(e.getKey().tag()).append("[").append(Msg.esc(e.getValue().tag())).append("]");
        broadcast("<bad><bold>⚔ Clan-Krieg!</bold> " + sb + " <dim>– der Sieg zählt für die Clan-Rangliste.");
    }

    private void settleClanWar(List<TeamState> order, TeamState win) {
        if (clanTeams.size() < 2) return;
        List<de.crafterteam.cookies.net.LobbyDb.Clan> placement = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (TeamState t : order) {
            de.crafterteam.cookies.net.LobbyDb.Clan c = clanTeams.get(t.color);
            if (c != null && seen.add(c.id())) placement.add(c);
        }
        if (placement.size() < 2) return;
        de.crafterteam.cookies.net.LobbyDb.Clan first = win != null ? clanTeams.get(win.color) : null;
        long coins = plugin.getConfig().getLong("clan-wars.win-coins", 25);
        if (first != null && coins > 0) for (Player p : members(win)) plugin.coins().give(p, coins);
        List<Player> audience = players();
        plugin.lobbyDb().clanResult(placement, plugin.getConfig().getDouble("clan-wars.k-factor", 24), deltas -> {
            StringBuilder sb = new StringBuilder();
            for (de.crafterteam.cookies.net.LobbyDb.Clan c : placement) {
                Integer d = deltas.get(c.id());
                if (d == null) continue;
                sb.append(sb.isEmpty() ? "" : "<dim>, ").append("<txt>[").append(Msg.esc(c.tag())).append("] ").append(d >= 0 ? "<ok>+" : "<bad>").append(d);
            }
            for (Player p : audience) if (p.isOnline()) Msg.send(p, "<bad><bold>Clan-Krieg</bold> <mut>Clan-Elo: " + sb);
        });
        if (first != null) broadcast("<bad><bold>⚔</bold> <txt>[" + Msg.esc(first.tag()) + "] " + Msg.esc(first.name()) + " <mut>gewinnt den Clan-Krieg!"
                + (coins > 0 ? " <ok>+" + coins + " Coins" : ""));
    }

    // ── Lobby-Musik ──────────────────────────────────────────────────

    private void tickMusic() {
        int len = plugin.getConfig().getInt("music.length-seconds", 34);
        for (Player p : players()) {
            if (spectators.contains(p.getUniqueId())) continue;
            Integer at = musicAt.get(p.getUniqueId());
            int now = ticks / 20;
            if (at != null && now - at < len) continue;
            if (de.crafterteam.cookies.util.Sfx.music(p)) musicAt.put(p.getUniqueId(), now);
        }
    }

    public void toggleMusic(Player p, boolean on) {
        if (!on) {
            musicAt.remove(p.getUniqueId());
            de.crafterteam.cookies.util.Sfx.stopMusic(p);
        }
    }

    /** Welt aufräumen. Spieler müssen vorher verteilt sein. */
    void destroy() {
        destroyed = true;
        features.stop();
        for (Bot b : bots) b.remove();
        for (Guard gd : guards) gd.remove();
        if (tutorial != null) tutorial.stop();
        if (lobbyHolo != null) lobbyHolo.remove();
        if (tickTask != null) tickTask.cancel();
        for (TeamState t : teams.values()) {
            for (Player p : members(t)) p.hideBossBar(t.bar);
            for (Machine m : t.machines) m.remove();
        }
        for (org.bukkit.entity.Entity e : holograms) e.remove();
        for (Player p : new ArrayList<>(players())) leave(p, true);
        Location fallback = Bukkit.getWorlds().getFirst().getSpawnLocation();
        for (Player p : world.getPlayers()) p.teleport(fallback);
        File folder = world.getWorldFolder();
        world.removePluginChunkTickets(plugin);
        if (!Bukkit.unloadWorld(world, false)) {
            if (!plugin.isEnabled()) return;
            // z. B. gerade respawnender Spieler → gleich noch einmal versuchen, sonst bleibt die Welt im Speicher
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                for (Player p : world.getPlayers()) p.teleport(fallback);
                if (Bukkit.unloadWorld(world, false)) Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> deleteFolder(folder));
                else plugin.getLogger().warning("Welt " + world.getName() + " konnte nicht entladen werden.");
            }, 100L);
            return;
        }
        if (plugin.isEnabled()) Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> deleteFolder(folder));
        else deleteFolder(folder);
    }

    public static void deleteFolder(File folder) {
        if (folder == null || !folder.exists()) return;
        try (Stream<Path> s = Files.walk(folder.toPath())) {
            s.sorted(Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException ignored) {
                }
            });
        } catch (IOException ignored) {
        }
    }

    public TeamColor winner() { return winner; }

    // ── Scoreboard ───────────────────────────────────────────────────

    void updateBoard() {
        List<String> lines = new ArrayList<>();
        lines.add("<dim>" + Msg.esc(variant.name()));
        lines.add(" ");
        switch (state) {
            case WAITING -> lines.add("<mut>Warte auf Spieler <txt>" + playerCount() + "/" + maxPlayers());
            case COUNTDOWN -> lines.add("<mut>Start in <acc><bold>" + countdown + " s");
            case RUNNING, ENDING -> {
                int left = Math.max(0, timeLimitSeconds() - seconds);
                if (timeLimitSeconds() > 0) lines.add("<mut>Restzeit <txt><bold>" + String.format("%02d:%02d", left / 60, left % 60));
                lines.add("  ");
                teams.values().stream().sorted(Comparator.comparingInt((TeamState t) -> -score(t))).forEach(t ->
                        lines.add(t.color.tag() + "■ <txt>" + t.color.displayName() + " <dim>" + Msg.bar(t.progress(), 8, "acc") + " <txt>" + t.percent() + "%"
                                + (t.members.isEmpty() && t.bots.isEmpty() ? " <bad>✘" : !t.bots.isEmpty() && t.members.isEmpty() ? " <dim>[Bot]" : "")));
            }
        }
        lines.add("   ");
        String footer = plugin.getConfig().getString("scoreboard.footer", "<pri>play.crafterteam.de");
        if (footer != null && !footer.isBlank()) lines.add(footer);
        boolean resized = lines.size() != lastLines;
        for (int i = 0; i < lines.size(); i++) {
            if (!resized && lines.get(i).equals(boardLines[i])) continue;   // unveränderte Zeilen nicht neu senden
            Score s = sidebar.getScore("l" + i);
            if (resized || !s.isScoreSet()) s.setScore(lines.size() - i);
            s.customName(Msg.mm(lines.get(i)));
        }
        for (int i = lines.size(); i < lastLines; i++) board.resetScores("l" + i);
        lastLines = lines.size();
        boardLines = lines.toArray(String[]::new);
    }

    public int secondsPlayed() {
        return seconds;
    }

    public int countdown() {
        return countdown;
    }
}
