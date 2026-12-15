package de.crafterteam.cookies.map;

import de.crafterteam.cookies.game.Role;
import de.crafterteam.cookies.game.TeamColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.block.data.type.Lantern;
import org.bukkit.block.data.type.Slab;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Baut die Cookies-Map per Code: große Keks-Insel in der Mitte (Goldblöcke), kleine Gold-Inseln auf halbem Weg,
 * Team-Inseln im Kreis (Bäckerei-Fassade, 4 NPC-Podeste, Cube 5×5×5 an der Seite) und eine Wartelobby hoch über der Mitte.
 */
public final class MapGenerator {

    public static final int Y = 64;
    public static final int CUBE = 5;          // Kantenlänge des Cubes
    public static final int LOBBY_Y = Y + 45;

    /** Eine Team-Basis: lokale Achsen (fwd = Richtung Mitte, right = rechts davon). */
    public static final class Base {
        public final TeamColor color;
        public final int cx, cz;          // Inselmitte
        public final int fx, fz;          // Blick zur Mitte
        public final int rx, rz;          // rechts
        public final Map<Role, Location> npcs = new EnumMap<>(Role.class);
        public Location spawn;
        public Location helper;           // Bäckerlehrling "Krümel"
        public final List<int[]> cubeCells = new ArrayList<>();   // Innenraum, Reihenfolge = Füllreihenfolge (unten → oben)

        Base(TeamColor color, int cx, int cz, int fx, int fz) {
            this.color = color;
            this.cx = cx;
            this.cz = cz;
            this.fx = fx;
            this.fz = fz;
            this.rx = -fz;
            this.rz = fx;
        }

        /** Welt-X/Z aus lokalen Koordinaten (lx = rechts, lz = vorwärts). */
        public int wx(int lx, int lz) { return cx + lx * rx + lz * fx; }
        public int wz(int lx, int lz) { return cz + lx * rz + lz * fz; }

        public boolean inCube(int x, int y, int z) {
            for (int[] c : cubeCells) if (c[0] == x && c[1] == y && c[2] == z) return true;
            return false;
        }

        public float yawToCenter() {
            return (float) Math.toDegrees(Math.atan2(-fx, fz));
        }
    }

    /** Ergebnis: alle wichtigen Punkte der Map. */
    public static final class Layout {
        public final List<Base> bases = new ArrayList<>();
        public final List<int[]> gold = new ArrayList<>();
        public final List<String> goldKind = new ArrayList<>();   // nur eigene Maps: center / ring / glade
        public Location lobby;
        public int radius;   // äußerer Rand der Map (für Void-Grenze)
        public boolean custom;
    }

    private final World w;
    private final Theme t;
    private final Random rnd = new Random();

    private MapGenerator(World w, Theme t) {
        this.w = w;
        this.t = t;
    }

    public static Layout build(World w, Theme theme, List<TeamColor> teams) {
        return new MapGenerator(w, theme).build(teams);
    }

    /** Abstand Mitte → Basis. */
    public static int dist(int teams) {
        return teams <= 4 ? 40 : 50;
    }

    /** Basis-Mittelpunkte + Blickrichtung zur Mitte: {cx, cz, fx, fz}. */
    public static int[][] basePositions(int n) {
        int dist = dist(n);
        int[][] out = new int[n][];
        for (int i = 0; i < n; i++) {
            double a = Math.PI * 2 * i / n - Math.PI / 2;
            int cx = (int) Math.round(Math.cos(a) * dist), cz = (int) Math.round(Math.sin(a) * dist);
            int fx = 0, fz = 0;   // Blickrichtung zur Mitte auf eine Achse runden (Basen bleiben achsparallel)
            if (Math.abs(cx) >= Math.abs(cz)) fx = cx > 0 ? -1 : 1;
            else fz = cz > 0 ? -1 : 1;
            out[i] = new int[]{cx, cz, fx, fz};
        }
        return out;
    }

    private Layout build(List<TeamColor> teams) {
        Layout l = new Layout();
        int n = teams.size();
        l.radius = dist(n) + 30;
        centerIsland(l);
        int[][] pos = basePositions(n);
        for (int i = 0; i < n; i++) {
            Base b = new Base(teams.get(i), pos[i][0], pos[i][1], pos[i][2], pos[i][3]);
            teamIsland(b);
            l.bases.add(b);
            miniIsland(l, (int) Math.round(pos[i][0] * 0.5), (int) Math.round(pos[i][1] * 0.5));   // Gold-Lichtung
        }
        lobby(l);
        return l;
    }

    // ── Bausteine ────────────────────────────────────────────────────

    private void set(int x, int y, int z, Material m) {
        w.getBlockAt(x, y, z).setType(m, false);
    }

    private void set(int x, int y, int z, BlockData d) {
        w.getBlockAt(x, y, z).setBlockData(d, false);
    }

    /** Kegelförmige Unterseite ("Teig"), damit Inseln schweben und nicht flach wirken. */
    private void underside(int cx, int cz, int radius, int depth, Material m) {
        for (int d = 1; d <= depth; d++) {
            double r = radius * (1 - d / (double) (depth + 1));
            for (int x = -radius; x <= radius; x++)
                for (int z = -radius; z <= radius; z++)
                    if (x * x + z * z <= r * r) set(cx + x, Y - d, cz + z, m);
        }
    }

    private void centerIsland(Layout l) {
        int r = 11;
        for (int x = -r; x <= r; x++) {
            for (int z = -r; z <= r; z++) {
                double d = Math.sqrt(x * x + z * z);
                if (d > r + 0.3) continue;
                Material m = d > r - 1.2 ? t.under : rnd.nextDouble() < 0.12 ? t.chip : t.cookie;   // Keks mit Schokostückchen
                set(x, Y, z, m);
                clearAbove(x, z);
            }
        }
        // Gold-Plateau in der Mitte
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) set(x, Y + 1, z, Material.SMOOTH_QUARTZ);
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) gold(l, x, Y + 2, z);
        int[][] ring = {{6, 0}, {-6, 0}, {0, 6}, {0, -6}};
        for (int[] g : ring) {
            set(g[0], Y + 1, g[1], Material.SMOOTH_QUARTZ);
            gold(l, g[0], Y + 2, g[1]);
        }
        // Laternen-Säulen
        int[][] posts = {{8, 8}, {-8, 8}, {8, -8}, {-8, -8}};
        for (int[] p : posts) lanternPost(p[0], p[1]);
    }

    private void gold(Layout l, int x, int y, int z) {
        set(x, y, z, Material.GOLD_BLOCK);
        l.gold.add(new int[]{x, y, z});
    }

    private void miniIsland(Layout l, int cx, int cz) {
        for (int x = -3; x <= 3; x++)
            for (int z = -3; z <= 3; z++)
                if (x * x + z * z <= 10) {
                    set(cx + x, Y, cz + z, (x + z) % 2 == 0 ? t.floorA : t.floorB);
                    for (int y = 1; y <= 4; y++) set(cx + x, Y + y, cz + z, Material.AIR);
                }
        gold(l, cx, Y + 1, cz);
        lanternPost(cx + 3, cz);
    }

    /** Luftraum über einer Fläche freiräumen (Bäume/Gras des Geländes). */
    private void clearAbove(int x, int z) {
        for (int y = 1; y <= 9; y++) {
            Block b = w.getBlockAt(x, Y + y, z);
            if (!b.getType().isAir()) b.setType(Material.AIR, false);
        }
    }

    private void lanternPost(int x, int z) {
        set(x, Y + 1, z, t.fence);
        set(x, Y + 2, z, t.fence);
        Lantern lan = (Lantern) Material.LANTERN.createBlockData();
        set(x, Y + 3, z, lan);
    }

    private void teamIsland(Base b) {
        TeamColor c = b.color;
        // Boden: abgerundetes 17×17-Quadrat, Schachbrett + Rand in Teamfarbe
        for (int lx = -8; lx <= 8; lx++) {
            for (int lz = -8; lz <= 8; lz++) {
                if (Math.abs(lx) + Math.abs(lz) > 14) continue;
                boolean edge = Math.abs(lx) == 8 || Math.abs(lz) == 8 || Math.abs(lx) + Math.abs(lz) == 14;
                Material m = edge ? c.terracotta() : ((lx + lz) & 1) == 0 ? t.floorA : t.floorB;
                set(b.wx(lx, lz), Y, b.wz(lx, lz), m);
                clearAbove(b.wx(lx, lz), b.wz(lx, lz));
            }
        }
        // Weg in Teamfarbe zur Mitte
        for (int lz = -1; lz <= 8; lz++) set(b.wx(0, lz), Y, b.wz(0, lz), c.concrete());

        // Bäckerei-Fassade hinten (lz = -8 / -7) mit Fenstern
        for (int lx = -6; lx <= 6; lx++) {
            for (int y = 1; y <= 4; y++) {
                boolean window = (y == 2 || y == 3) && Math.abs(lx) % 3 == 1;
                set(b.wx(lx, -7), Y + y, b.wz(lx, -7), window ? Material.GLASS_PANE : t.wall);
            }
            Slab s = (Slab) t.slab.createBlockData();
            s.setType(Slab.Type.BOTTOM);
            set(b.wx(lx, -7), Y + 5, b.wz(lx, -7), s);
            set(b.wx(lx, -6), Y + 4, b.wz(lx, -6), c.concrete());   // Markise in Teamfarbe
        }
        set(b.wx(0, -7), Y + 5, b.wz(0, -7), c.concrete());
        set(b.wx(0, -7), Y + 6, b.wz(0, -7), Material.CAMPFIRE);   // rauchender Schornstein

        // NPC-Podeste
        int[][] spots = {{-5, -5}, {-2, -5}, {2, -5}, {5, -5}};
        Role[] roles = {Role.HAENDLER, Role.HEXE, Role.BANKIER, Role.BAECKER};
        for (int i = 0; i < roles.length; i++) {
            int lx = spots[i][0], lz = spots[i][1];
            set(b.wx(lx, lz), Y, b.wz(lx, lz), Material.POLISHED_ANDESITE);
            Location loc = new Location(w, b.wx(lx, lz) + 0.5, Y + 1, b.wz(lx, lz) + 0.5, b.yawToCenter(), 0);
            b.npcs.put(roles[i], loc);
        }
        // Laternen vorne
        lanternPost(b.wx(-6, 6), b.wz(-6, 6));
        lanternPost(b.wx(6, 6), b.wz(6, 6));

        // Spawn
        b.spawn = new Location(w, b.wx(0, -2) + 0.5, Y + 1, b.wz(0, -2) + 0.5, b.yawToCenter(), 0);

        // Cube rechts neben der Insel: Innenraum lx 10..14, lz -2..2, y 1..5; Rahmen 9..15 / -3..3 / 0..6
        for (int lx = 9; lx <= 15; lx++) {
            for (int lz = -3; lz <= 3; lz++) {
                set(b.wx(lx, lz), Y, b.wz(lx, lz), lx == 9 || lx == 15 || Math.abs(lz) == 3 ? c.concrete() : Material.SMOOTH_QUARTZ);
                clearAbove(b.wx(lx, lz), b.wz(lx, lz));
            }
        }
        for (int lx = 9; lx <= 15; lx++) {
            for (int lz = -3; lz <= 3; lz++) {
                boolean xEdge = lx == 9 || lx == 15, zEdge = Math.abs(lz) == 3;
                if (xEdge && zEdge) for (int y = 1; y <= 6; y++) set(b.wx(lx, lz), Y + y, b.wz(lx, lz), c.glass());   // Eckpfosten
                if (xEdge || zEdge) set(b.wx(lx, lz), Y + 6, b.wz(lx, lz), c.glass());                                 // oberer Rahmen
            }
        }
        for (int y = 1; y <= CUBE; y++)
            for (int lz = -2; lz <= 2; lz++)
                for (int lx = 10; lx <= 14; lx++) b.cubeCells.add(new int[]{b.wx(lx, lz), Y + y, b.wz(lx, lz)});
        // Steg vor dem Cube für den Lehrling
        for (int lx = 11; lx <= 13; lx++) set(b.wx(lx, -4), Y, b.wz(lx, -4), c.concrete());
        b.helper = new Location(w, b.wx(12, -4) + 0.5, Y + 1, b.wz(12, -4) + 0.5);
        // Banner an der Fassade
        BlockData banner = c.banner().createBlockData();
        set(b.wx(0, -6), Y + 1, b.wz(0, -6), banner);
    }

    private void lobby(Layout l) {
        int r = 8;
        for (int x = -r; x <= r; x++) {
            for (int z = -r; z <= r; z++) {
                boolean edge = Math.abs(x) == r || Math.abs(z) == r;
                set(x, LOBBY_Y, z, edge ? t.cookie : ((x + z) & 1) == 0 ? t.floorA : t.floorB);
                if (edge) set(x, LOBBY_Y + 1, z, Material.GLASS);
            }
        }
        set(0, LOBBY_Y, 0, Material.GOLD_BLOCK);
        l.lobby = new Location(w, 0.5, LOBBY_Y + 1, 0.5);
    }

    /** Wartelobby nach dem Start entfernen. */
    public static void removeLobby(World w) {
        for (int x = -8; x <= 8; x++)
            for (int z = -8; z <= 8; z++) {
                w.getBlockAt(x, LOBBY_Y, z).setType(Material.AIR, false);
                w.getBlockAt(x, LOBBY_Y + 1, z).setType(Material.AIR, false);
            }
    }

    static Vector dir(BlockFace f) {
        return f.getDirection();
    }

    static void face(Block b, BlockFace f) {
        if (b.getBlockData() instanceof Directional d) {
            d.setFacing(f);
            b.setBlockData(d, false);
        }
    }
}
