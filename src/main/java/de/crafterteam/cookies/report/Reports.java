package de.crafterteam.cookies.report;

import de.crafterteam.cookies.CookiesPlugin;
import de.crafterteam.cookies.util.Msg;
import io.papermc.paper.datacomponent.item.ResolvableProfile;
import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Spieler melden mit automatischem Replay-Ausschnitt:
 * Bewegung, Blickrichtung und Treffer jedes Spielers werden laufend für die letzten 60 s mitgeschnitten (10×/s).
 * Beim Melden wird der Ausschnitt gespeichert, kurz ausgewertet (Reichweite, Klicks, Tempo, Luftzeit, Blick-Sprünge)
 * und an das BungeeSystem (/report) weitergegeben. Teammitglieder sehen ihn per /cookies replay <id> als Geist.
 */
public final class Reports {

    public static final String BUNGEE_CHANNEL = "crafterteam:bungee";
    private static final int KEEP = 600;   // 60 s × 10 Frames

    /** Ein Frame: Position + Blick + Flags (1 = Boden, 2 = Schleichen, 4 = Sprinten, 8 = Schlag). */
    record Frame(int tick, double x, double y, double z, float yaw, float pitch, byte flags) {}

    /** Treffer/Ereignis: 0 = Treffer ausgeteilt, 1 = Treffer kassiert, 2 = Block abgebaut. */
    record Event(int tick, byte type, String other, float dist) {}

    private static final class Track {
        String world = "";
        final Deque<Frame> frames = new ArrayDeque<>();
        final Deque<Event> events = new ArrayDeque<>();
        boolean swung;
    }

    private final CookiesPlugin plugin;
    private final Map<UUID, Track> tracks = new HashMap<>();
    private final Map<UUID, Long> cooldown = new HashMap<>();
    private final File dir;
    private int tick;

    public Reports(CookiesPlugin plugin) {
        this.plugin = plugin;
        this.dir = new File(plugin.getDataFolder(), "reports");
    }

    public void start() {
        Bukkit.getScheduler().runTaskTimer(plugin, this::record, 2L, 2L);
        prune();
        Bukkit.getMessenger().registerOutgoingPluginChannel(plugin, BUNGEE_CHANNEL);
    }

    // ── Aufnahme ─────────────────────────────────────────────────────

    private void record() {
        tick++;
        for (var g : plugin.games().all()) {
            if (g.state() != de.crafterteam.cookies.game.Game.State.RUNNING) continue;
            for (Player p : g.players()) {
                if (g.isSpectator(p) || p.getGameMode() == GameMode.SPECTATOR) continue;
                Track t = tracks.computeIfAbsent(p.getUniqueId(), k -> new Track());
                if (!t.world.equals(p.getWorld().getName())) {
                    t.frames.clear();
                    t.events.clear();
                    t.world = p.getWorld().getName();
                }
                Location l = p.getLocation();
                byte f = 0;
                if (p.isOnGround()) f |= 1;
                if (p.isSneaking()) f |= 2;
                if (p.isSprinting()) f |= 4;
                if (t.swung) f |= 8;
                t.swung = false;
                t.frames.addLast(new Frame(tick, l.getX(), l.getY(), l.getZ(), l.getYaw(), l.getPitch(), f));
                while (t.frames.size() > KEEP) t.frames.removeFirst();
                while (!t.events.isEmpty() && t.events.peekFirst().tick() < tick - KEEP) t.events.removeFirst();
            }
        }
        if (tick % 600 == 0) tracks.keySet().removeIf(id -> Bukkit.getPlayer(id) == null);
        if (tick % 50 == 0 && plugin.getConfig().getBoolean("anticheat.enabled", true)) scan();
    }

    // ── Anti-Cheat light ─────────────────────────────────────────────

    private final Map<UUID, Double> suspicion = new HashMap<>();
    private final Map<UUID, Long> autoReported = new HashMap<>();

    /** Alle 5 s: letzte 10 s jedes Spielers prüfen; Verdacht sammelt sich an und verfällt langsam. */
    private void scan() {
        double threshold = plugin.getConfig().getDouble("anticheat.threshold", 3);
        long cooldownMs = plugin.getConfig().getLong("anticheat.cooldown-minutes", 5) * 60_000L;
        for (Map.Entry<UUID, Track> en : tracks.entrySet()) {
            Player p = Bukkit.getPlayer(en.getKey());
            if (p == null || p.hasPermission("cookies.anticheat.bypass") || p.getGameMode() != GameMode.SURVIVAL) continue;
            Track t = en.getValue();
            List<Frame> frames = new ArrayList<>();
            for (Frame f : t.frames) if (f.tick() >= tick - 100) frames.add(f);
            List<Event> events = new ArrayList<>();
            for (Event e : t.events) if (e.tick() >= tick - 100) events.add(e);
            List<String> flags = flags(frames, events);
            double score = suspicion.getOrDefault(en.getKey(), 0.0) * 0.8 + flags.size();
            suspicion.put(en.getKey(), score);
            if (score < threshold || flags.isEmpty()) continue;
            Long last = autoReported.get(en.getKey());
            if (last != null && System.currentTimeMillis() - last < cooldownMs) continue;
            autoReported.put(en.getKey(), System.currentTimeMillis());
            suspicion.put(en.getKey(), 0.0);
            autoReport(p, t, flags);
        }
    }

    /** Nur die Auffälligkeiten (für die Hintergrund-Prüfung, bewusst großzügige Grenzen). */
    static List<String> flags(List<Frame> frames, List<Event> events) {
        List<String> out = new ArrayList<>();
        if (frames.size() < 20) return out;
        int far = 0;
        double maxReach = 0;
        Map<Integer, Integer> perSecond = new HashMap<>();
        int maxCps = 0;
        for (Event e : events) {
            if (e.type() != 0) continue;
            if (e.dist() > 3.9) far++;
            maxReach = Math.max(maxReach, e.dist());
            maxCps = Math.max(maxCps, perSecond.merge(e.tick() / 10, 1, Integer::sum));
        }
        if (far >= 3) out.add("Reichweite " + String.format(Locale.ROOT, "%.2f", maxReach) + " (" + far + "× über 3,9)");
        if (maxCps >= 17) out.add(maxCps + " Treffer in 1 s");
        // Tempo über 0,5 s gemittelt (Rückstoß-Spitzen zählen so kaum)
        double maxAvg = 0;
        for (int i = 5; i < frames.size(); i++) {
            Frame a = frames.get(i - 5), b = frames.get(i);
            if (b.tick() - a.tick() > 11) continue;
            boolean jump = false;   // Enderperle, Respawn, Teleport: kein Tempo-Cheat
            for (int k = i - 4; k <= i && !jump; k++) {
                double jx = frames.get(k).x() - frames.get(k - 1).x(), jz = frames.get(k).z() - frames.get(k - 1).z();
                jump = jx * jx + jz * jz > 16;
            }
            if (jump) continue;
            double dx = b.x() - a.x(), dz = b.z() - a.z();
            maxAvg = Math.max(maxAvg, Math.sqrt(dx * dx + dz * dz) * 2);
        }
        if (maxAvg > 12) out.add("Tempo " + String.format(Locale.ROOT, "%.1f", maxAvg) + " Blöcke/s");
        int air = 0, maxAir = 0;
        Frame prev = null;
        for (Frame f : frames) {
            if (prev != null && f.tick() - prev.tick() <= 2 && (f.flags() & 1) == 0 && f.y() >= prev.y() - 0.03) maxAir = Math.max(maxAir, ++air);
            else air = 0;
            prev = f;
        }
        if (maxAir > 25) out.add("schwebt " + String.format(Locale.ROOT, "%.1f", maxAir / 10.0) + " s");
        return out;
    }

    private long lastId;

    /** Kurze, eindeutige ID – auch wenn zwei Meldungen in derselben Sekunde kommen. */
    private String newId() {
        long n = System.currentTimeMillis() / 1000 % 60_466_176L;
        if (n <= lastId && lastId - n < 1000) n = lastId + 1;
        lastId = n;
        return Long.toString(n, 36);
    }

    /** Alte Replays löschen (report.keep-days). */
    private void prune() {
        int days = plugin.getConfig().getInt("report.keep-days", 14);
        if (days <= 0) return;
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            File[] old = dir.listFiles((d, n) -> n.endsWith(".rep"));
            if (old == null) return;
            long limit = System.currentTimeMillis() - days * 86_400_000L;
            for (File f : old) if (f.lastModified() < limit) f.delete();
        });
    }

    private void autoReport(Player target, Track t, List<String> flags) {
        String id = newId();
        List<Frame> frames = new ArrayList<>(t.frames);
        List<Event> events = new ArrayList<>(t.events);
        List<String> analysis = analyze(frames, events);
        String world = t.world;
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> save(id, "Auto-Erkennung", target, "Verdacht", world, frames, events, analysis));
        String line = "<bad><bold>⚠ Verdacht</bold> <txt>" + Msg.esc(target.getName()) + " <mut>(" + Msg.esc(String.join(", ", flags)) + ") "
                + "<click:run_command:'/cookies replay " + id + "'><hover:show_text:'Replay ansehen'><acc>[Replay " + id + "]</hover></click>";
        for (Player s : Bukkit.getOnlinePlayers()) if (s.hasPermission("cookies.report.notify")) Msg.send(s, line);
        plugin.getLogger().info("Anti-Cheat-Verdacht: " + target.getName() + " – " + String.join(", ", flags) + " (Replay " + id + ")");
        de.crafterteam.cookies.util.Discord.send(plugin, "anticheat", "⚠ Verdacht: " + target.getName(), String.join("\n", flags), 0xFF5E5B,
                List.of(new de.crafterteam.cookies.util.Discord.Field("Replay", "/cookies replay " + id, true)));
    }

    /** Aus dem Listener: Treffer (Spieler → Spieler/Bot). */
    public void hit(Player attacker, String victimName, UUID victimId, double dist) {
        Track a = tracks.get(attacker.getUniqueId());
        if (a != null) {
            a.events.addLast(new Event(tick, (byte) 0, victimName, (float) dist));
            a.swung = true;
        }
        if (victimId != null) {
            Track v = tracks.get(victimId);
            if (v != null) v.events.addLast(new Event(tick, (byte) 1, attacker.getName(), (float) dist));
        }
    }

    public void broke(Player p) {
        Track t = tracks.get(p.getUniqueId());
        if (t != null) t.events.addLast(new Event(tick, (byte) 2, "", 0));
    }

    // ── Melden ───────────────────────────────────────────────────────

    public List<String> reasons() {
        List<String> l = plugin.getConfig().getStringList("report.reasons");
        return l.isEmpty() ? List.of("Hacking", "Teaming", "Bugusing", "Beleidigung", "Spam", "Sonstiges") : l;
    }

    public void submit(Player reporter, Player target, String reason) {
        long now = System.currentTimeMillis();
        Long last = cooldown.get(reporter.getUniqueId());
        int cd = plugin.getConfig().getInt("report.cooldown-seconds", 60);
        if (last != null && now - last < cd * 1000L && !reporter.hasPermission("cookies.report.bypass")) {
            Msg.send(reporter, "<bad>Bitte warte noch " + ((cd * 1000L - (now - last)) / 1000 + 1) + " s.");
            return;
        }
        if (reporter.equals(target)) {
            Msg.send(reporter, "<bad>Du kannst dich nicht selbst melden.");
            return;
        }
        cooldown.put(reporter.getUniqueId(), now);
        Track t = tracks.get(target.getUniqueId());
        String id = newId();
        List<Frame> frames = t == null ? List.of() : new ArrayList<>(t.frames);
        List<Event> events = t == null ? List.of() : new ArrayList<>(t.events);
        String world = t == null ? target.getWorld().getName() : t.world;
        List<String> analysis = analyze(frames, events);
        if (!frames.isEmpty()) {
            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> save(id, reporter.getName(), target, reason, world, frames, events, analysis));
        }
        // An das BungeeSystem (/report im Namen des Melders)
        if (plugin.getConfig().getBoolean("report.bungeesystem", true)) {
            try (var b = new java.io.ByteArrayOutputStream(); var out = new DataOutputStream(b)) {
                out.writeUTF("RUN");
                out.writeUTF(reporter.getUniqueId().toString());
                out.writeUTF(plugin.getConfig().getString("report.command", "report") + " " + target.getName() + " " + reason);
                reporter.sendPluginMessage(plugin, BUNGEE_CHANNEL, b.toByteArray());
            } catch (IOException | RuntimeException ignored) {
            }
        } else {
            Msg.send(reporter, "<ok>Danke! <txt>" + Msg.esc(target.getName()) + " <mut>wurde gemeldet (" + Msg.esc(reason) + ").");
        }
        if (!frames.isEmpty()) Msg.send(reporter, "<mut>Ein Replay der letzten " + frames.size() / 10 + " s wurde fürs Team gespeichert.");
        // Teammitglieder auf diesem Server informieren
        String line = "<bad><bold>Report</bold> <txt>" + Msg.esc(target.getName()) + " <mut>(" + Msg.esc(reason) + ") von <txt>" + Msg.esc(reporter.getName())
                + (frames.isEmpty() ? "" : " <click:run_command:'/cookies replay " + id + "'><hover:show_text:'Replay ansehen'><acc>[Replay " + id + "]</hover></click>");
        List<String> plainAnalysis = new ArrayList<>();
        for (String a : analysis) plainAnalysis.add(de.crafterteam.cookies.util.Discord.plain(a));
        de.crafterteam.cookies.util.Discord.send(plugin, "reports", "🚩 Report: " + target.getName(), "Grund: " + reason + "\nVon: " + reporter.getName(),
                0xD97B4A, List.of(new de.crafterteam.cookies.util.Discord.Field("Auswertung", String.join("\n", plainAnalysis), false),
                        new de.crafterteam.cookies.util.Discord.Field("Replay", frames.isEmpty() ? "–" : "/cookies replay " + id, true)));
        for (Player s : Bukkit.getOnlinePlayers()) {
            if (!s.hasPermission("cookies.report.notify")) continue;
            Msg.send(s, line);
            for (String a : analysis) s.sendMessage(Msg.mm("  " + a));
        }
    }

    /** Kurze Auswertung: Auffälligkeiten rot. */
    static List<String> analyze(List<Frame> frames, List<Event> events) {
        List<String> out = new ArrayList<>();
        if (frames.size() < 5) {
            out.add("<dim>Zu wenig Daten für eine Auswertung.");
            return out;
        }
        double maxReach = 0;
        int hits = 0;
        int first = frames.getFirst().tick();
        int[] perSecond = new int[Math.max(0, frames.getLast().tick() - first) / 10 + 2];
        int maxCps = 0;
        for (Event e : events) {
            if (e.type() != 0) continue;
            hits++;
            maxReach = Math.max(maxReach, e.dist());
            int sec = Math.max(0, (e.tick() - first) / 10);
            if (sec < perSecond.length) maxCps = Math.max(maxCps, ++perSecond[sec]);
        }
        double maxSpeed = 0, maxSnap = 0;
        int air = 0, maxAir = 0;
        Frame prev = null;
        for (Frame f : frames) {
            if (prev != null && f.tick() - prev.tick() <= 2) {
                double dx = f.x() - prev.x(), dz = f.z() - prev.z();
                if (dx * dx + dz * dz <= 16) maxSpeed = Math.max(maxSpeed, Math.sqrt(dx * dx + dz * dz) * 10);   // Blöcke/s
                double dyaw = Math.abs(((f.yaw() - prev.yaw()) % 360 + 540) % 360 - 180);
                maxSnap = Math.max(maxSnap, dyaw);
                boolean rising = f.y() >= prev.y() - 0.05;
                if ((f.flags() & 1) == 0 && rising) maxAir = Math.max(maxAir, ++air);
                else air = 0;
            }
            prev = f;
        }
        out.add(mark(maxReach > 3.6) + "Max. Reichweite: <txt>" + String.format(Locale.ROOT, "%.2f", maxReach) + " Blöcke <dim>(" + hits + " Treffer)");
        out.add(mark(maxCps > 14) + "Max. Treffer/s: <txt>" + maxCps);
        out.add(mark(maxSpeed > 9.5) + "Max. Tempo: <txt>" + String.format(Locale.ROOT, "%.1f", maxSpeed) + " Blöcke/s");
        out.add(mark(maxAir > 12) + "Längste Zeit steigend in der Luft: <txt>" + String.format(Locale.ROOT, "%.1f", maxAir / 10.0) + " s");
        out.add(mark(maxSnap > 120) + "Größter Blick-Sprung: <txt>" + Math.round(maxSnap) + "° <dim>in 0,1 s");
        return out;
    }

    private static String mark(boolean bad) {
        return bad ? "<bad>⚠ " : "<ok>✔ <mut>";
    }

    // ── Speichern / Laden ────────────────────────────────────────────

    private record Saved(String id, String reporter, UUID target, String targetName, String reason, long time, String world,
                         List<Frame> frames, List<Event> events, List<String> analysis) {}

    private void save(String id, String reporter, Player target, String reason, String world, List<Frame> frames, List<Event> events, List<String> analysis) {
        dir.mkdirs();
        try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(new FileOutputStream(new File(dir, id + ".rep"))))) {
            out.writeInt(1);
            out.writeUTF(reporter);
            out.writeUTF(target.getUniqueId().toString());
            out.writeUTF(target.getName());
            out.writeUTF(reason);
            out.writeLong(System.currentTimeMillis());
            out.writeUTF(world);
            out.writeInt(frames.size());
            for (Frame f : frames) {
                out.writeInt(f.tick());
                out.writeDouble(f.x());
                out.writeDouble(f.y());
                out.writeDouble(f.z());
                out.writeFloat(f.yaw());
                out.writeFloat(f.pitch());
                out.writeByte(f.flags());
            }
            out.writeInt(events.size());
            for (Event e : events) {
                out.writeInt(e.tick());
                out.writeByte(e.type());
                out.writeUTF(e.other());
                out.writeFloat(e.dist());
            }
            out.writeInt(analysis.size());
            for (String a : analysis) out.writeUTF(a);
        } catch (IOException e) {
            plugin.getLogger().warning("Report " + id + " konnte nicht gespeichert werden: " + e.getMessage());
        }
    }

    private Saved load(String id) {
        File f = new File(dir, id.replaceAll("[^a-z0-9]", "") + ".rep");
        if (!f.exists()) return null;
        try (DataInputStream in = new DataInputStream(new GZIPInputStream(new FileInputStream(f)))) {
            in.readInt();
            String reporter = in.readUTF();
            UUID target = UUID.fromString(in.readUTF());
            String targetName = in.readUTF();
            String reason = in.readUTF();
            long time = in.readLong();
            String world = in.readUTF();
            int n = in.readInt();
            List<Frame> frames = new ArrayList<>(n);
            for (int i = 0; i < n; i++)
                frames.add(new Frame(in.readInt(), in.readDouble(), in.readDouble(), in.readDouble(), in.readFloat(), in.readFloat(), in.readByte()));
            int m = in.readInt();
            List<Event> events = new ArrayList<>(m);
            for (int i = 0; i < m; i++) events.add(new Event(in.readInt(), in.readByte(), in.readUTF(), in.readFloat()));
            int a = in.readInt();
            List<String> analysis = new ArrayList<>(a);
            for (int i = 0; i < a; i++) analysis.add(in.readUTF());
            return new Saved(id, reporter, target, targetName, reason, time, world, frames, events, analysis);
        } catch (IOException | RuntimeException e) {
            plugin.getLogger().warning("Report " + id + " konnte nicht gelesen werden: " + e.getMessage());
            return null;
        }
    }

    public List<String> list() {
        File[] files = dir.listFiles((d, n) -> n.endsWith(".rep"));
        List<String> out = new ArrayList<>();
        if (files == null) return out;
        java.util.Arrays.sort(files, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        for (int i = 0; i < Math.min(10, files.length); i++) out.add(files[i].getName().replace(".rep", ""));
        return out;
    }

    // ── Abspielen ────────────────────────────────────────────────────

    /** Replay als Geist: in der Originalwelt (falls die Runde noch läuft), sonst relativ zum Zuschauer. */
    public void replay(Player staff, String id) {
        Saved s = load(id);
        if (s == null || s.frames().isEmpty()) {
            Msg.send(staff, "<bad>Replay <txt>" + Msg.esc(id) + " <bad>nicht gefunden.");
            return;
        }
        World w = Bukkit.getWorld(s.world());
        Frame f0 = s.frames().getFirst();
        Location origin;
        Location base;
        boolean original = w != null;
        if (original) {
            origin = new Location(w, 0, 0, 0);
            base = new Location(w, f0.x(), f0.y(), f0.z());
        } else {
            base = staff.getLocation();
            origin = base.clone().subtract(f0.x(), f0.y(), f0.z());
        }
        Msg.send(staff, "<acc><bold>Replay " + Msg.esc(s.id()) + "</bold> <dim>| <txt>" + Msg.esc(s.targetName()) + " <mut>(" + Msg.esc(s.reason())
                + ") gemeldet von <txt>" + Msg.esc(s.reporter()) + " <dim>| " + (original ? "Originalwelt" : "relativ zu dir (Map gibt es nicht mehr)"));
        for (String a : s.analysis()) staff.sendMessage(Msg.mm("  " + a));
        if (original && !staff.getWorld().equals(w)) {
            staff.setGameMode(GameMode.SPECTATOR);
            staff.teleport(base.clone().add(3, 3, 3));
        }
        Mannequin ghost = base.getWorld().spawn(new Location(base.getWorld(), origin.getX() + f0.x(), origin.getY() + f0.y(), origin.getZ() + f0.z()),
                Mannequin.class, m -> {
                    m.setProfile(ResolvableProfile.resolvableProfile().uuid(s.target()).name(s.targetName().length() <= 16 ? s.targetName() : null).build());
                    m.customName(Msg.mm("<bad>Replay: <txt>" + Msg.esc(s.targetName())));
                    m.setCustomNameVisible(true);
                    m.setInvulnerable(true);
                    m.setGravity(false);
                    m.setImmovable(true);
                    m.setPersistent(false);
                    m.setCollidable(false);
                    m.setGlowing(true);
                });
        BossBar bar = BossBar.bossBar(Msg.mm("<acc>Replay"), 0f, BossBar.Color.RED, BossBar.Overlay.PROGRESS);
        staff.showBossBar(bar);
        List<Frame> frames = s.frames();
        List<Event> events = s.events();
        int firstTick = f0.tick();
        int[] idx = {0, 0};
        int total = frames.size();
        Bukkit.getScheduler().runTaskTimer(plugin, task -> {
            if (idx[0] >= total || !ghost.isValid() || !staff.isOnline()) {
                ghost.remove();
                staff.hideBossBar(bar);
                task.cancel();
                if (staff.isOnline()) Msg.send(staff, "<mut>Replay zu Ende.");
                return;
            }
            Frame f = frames.get(idx[0]++);
            Location l = new Location(ghost.getWorld(), origin.getX() + f.x(), origin.getY() + f.y(), origin.getZ() + f.z(), f.yaw(), f.pitch());
            ghost.teleport(l);
            ghost.setSneaking((f.flags() & 2) != 0);
            if ((f.flags() & 8) != 0) ghost.swingMainHand();
            while (idx[1] < events.size() && events.get(idx[1]).tick() <= f.tick()) {
                Event e = events.get(idx[1]++);
                if (e.type() == 0) {
                    ghost.getWorld().spawnParticle(Particle.CRIT, l.clone().add(l.getDirection().multiply(e.dist())).add(0, 1.4, 0), 8, 0.2, 0.2, 0.2, 0.1);
                    staff.sendActionBar(Msg.mm("<bad>Treffer <mut>auf <txt>" + Msg.esc(e.other()) + " <dim>– " + String.format(Locale.ROOT, "%.2f", e.dist()) + " Blöcke"));
                }
            }
            double sec = (f.tick() - firstTick) / 10.0;
            bar.progress((float) Math.min(1, idx[0] / (double) total));
            bar.name(Msg.mm("<acc>Replay <txt>" + Msg.esc(s.targetName()) + " <dim>| <txt>" + String.format(Locale.ROOT, "%.1f", sec) + " s"));
        }, 1L, 2L);
    }
}
