package de.crafterteam.cookies.map;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Biome;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Leaves;
import org.bukkit.generator.BiomeProvider;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.generator.WorldInfo;
import org.bukkit.util.noise.SimplexNoiseGenerator;

import java.util.List;
import java.util.Random;

/**
 * Landschaft statt Himmelsinseln: sanfte Hügel, Hügelkette am Rand, Teiche, Bäume & Blumen.
 * Mitte, Basen, Gold-Lichtungen und die Wege dazwischen werden auf Höhe {@link MapGenerator#Y} eingeebnet.
 * Läuft in Paper asynchron (nur reine Berechnungen, kein Bukkit-Zugriff).
 */
public final class TerrainGenerator extends ChunkGenerator {

    private final Theme theme;
    private final int dist;
    private final int[][] bases;   // {cx, cz, fx, fz}
    private final SimplexNoiseGenerator noise;
    private final long seed;
    private final BlockData leaves;

    public TerrainGenerator(Theme theme, int teams, long seed) {
        this.theme = theme;
        this.dist = MapGenerator.dist(teams);
        this.bases = MapGenerator.basePositions(teams);
        this.noise = new SimplexNoiseGenerator(seed);
        this.seed = seed;
        BlockData l = theme.leaves.createBlockData();
        if (l instanceof Leaves lv) lv.setPersistent(true);
        this.leaves = l;
    }

    public int borderRadius() {
        return dist + 30;
    }

    // ── Geometrie ────────────────────────────────────────────────────

    /** Abstand zum nächsten Flachbereich (≤ 0 = drin). */
    private double flatDistance(int x, int z) {
        double best = Math.sqrt((double) x * x + (double) z * z) - 16;   // Mitte
        for (int[] b : bases) {
            int dx = x - b[0], dz = z - b[1];
            int rx = -b[3], rz = b[2];
            double lx = dx * rx + dz * rz, lz = dx * b[2] + dz * b[3];
            // Basis-Rechteck inkl. Cube und Lehrling: lx -11..17, lz -11..11
            double ox = Math.max(Math.max(-11 - lx, lx - 17), 0), oz = Math.max(Math.max(-11 - lz, lz - 11), 0);
            double inside = Math.max(Math.max(-11 - lx, lx - 17), Math.max(-11 - lz, lz - 11));
            best = Math.min(best, inside <= 0 ? inside : Math.sqrt(ox * ox + oz * oz));
            // Gold-Lichtung auf halbem Weg
            double gx = b[0] * 0.5, gz = b[1] * 0.5;
            best = Math.min(best, Math.sqrt((x - gx) * (x - gx) + (z - gz) * (z - gz)) - 5);
            best = Math.min(best, pathDistance(x, z, b) - 2.5);
        }
        return best;
    }

    private static double pathDistance(int x, int z, int[] b) {
        double ax = 0, az = 0, bx = b[0], bz = b[1];
        double vx = bx - ax, vz = bz - az, len2 = vx * vx + vz * vz;
        double t = Math.max(0, Math.min(1, ((x - ax) * vx + (z - az) * vz) / len2));
        double px = ax + t * vx - x, pz = az + t * vz - z;
        return Math.sqrt(px * px + pz * pz);
    }

    private boolean onPath(int x, int z) {
        for (int[] b : bases) if (pathDistance(x, z, b) < 1.6) return true;
        return false;
    }

    /** Oberflächenhöhe an x/z. */
    public int height(int x, int z) {
        double r = Math.sqrt((double) x * x + (double) z * z);
        double n = noise.noise(x * 0.018, z * 0.018) * 5 + noise.noise(x * 0.055 + 100, z * 0.055 + 100) * 2;
        double ridge = Math.max(0, r - (dist + 14)) * (0.55 + 0.35 * noise.noise(x * 0.03 + 50, z * 0.03 - 50));
        double raw = n + ridge;
        double d = flatDistance(x, z);
        double w = d <= 0 ? 1 : Math.max(0, 1 - d / 9.0);
        w = w * w * (3 - 2 * w);   // weicher Übergang
        return MapGenerator.Y + (int) Math.round(raw * (1 - w));
    }

    private long hash(int x, int z) {
        long h = seed ^ (x * 73856093L) ^ (z * 19349663L);
        h ^= (h >>> 33);
        h *= 0xff51afd7ed558ccdL;
        h ^= (h >>> 33);
        return h & 0x7fffffffffffL;
    }

    private double rnd(int x, int z, int salt) {
        return (hash(x * 31 + salt, z * 17 - salt) % 10000) / 10000.0;
    }

    // ── Generierung ──────────────────────────────────────────────────

    @Override
    public void generateNoise(WorldInfo info, Random random, int chunkX, int chunkZ, ChunkData data) {
        int minY = info.getMinHeight();
        int water = MapGenerator.Y - 2;
        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                int x = chunkX * 16 + lx, z = chunkZ * 16 + lz;
                int h = height(x, z);
                data.setBlock(lx, minY, lz, Material.BEDROCK);
                data.setRegion(lx, minY + 1, lz, lx + 1, h - 3, lz + 1, Material.STONE);
                data.setRegion(lx, h - 3, lz, lx + 1, h, lz + 1, theme.soil);
                boolean path = onPath(x, z) && flatDistance(x, z) <= 0;
                if (h < water) {
                    data.setBlock(lx, h, lz, Material.SAND);
                    data.setRegion(lx, h + 1, lz, lx + 1, water, lz + 1, Material.WATER);
                    data.setBlock(lx, water, lz, theme.lake);
                    continue;
                }
                data.setBlock(lx, h, lz, path ? theme.path : theme.top);
                if (path) continue;
                double d = flatDistance(x, z);
                if (d <= 2) continue;   // Flachbereiche bleiben frei
                // Golderz in den Randhügeln
                if (h > MapGenerator.Y + 4 && rnd(x, z, 7) < 0.006) data.setBlock(lx, h, lz, Material.GOLD_ORE);
                // Bäume
                if (lx >= 2 && lx <= 13 && lz >= 2 && lz <= 13 && d > 6 && rnd(x, z, 1) < 0.018) {
                    tree(data, lx, h + 1, lz, rnd(x, z, 2));
                    continue;
                }
                if (rnd(x, z, 3) < 0.14) {
                    List<Material> f = theme.flora;
                    Material m = f.get((int) (rnd(x, z, 4) * f.size()) % f.size());
                    data.setBlock(lx, h + 1, lz, m);
                }
            }
        }
    }

    private void tree(ChunkData data, int x, int y, int z, double r) {
        int height = 4 + (int) (r * 3);
        if (theme == Theme.WINTER) {
            // Fichte: kegelförmig
            for (int i = 0; i < height + 2; i++) data.setBlock(x, y + i, z, theme.log);
            for (int i = 2; i <= height + 2; i++) {
                int rad = Math.max(0, (height + 3 - i) / 2);
                for (int dx = -rad; dx <= rad; dx++)
                    for (int dz = -rad; dz <= rad; dz++) {
                        if (Math.abs(dx) + Math.abs(dz) > rad + 1 || (dx == 0 && dz == 0 && i <= height + 1)) continue;
                        leaf(data, x + dx, y + i, z + dz);
                    }
            }
            leaf(data, x, y + height + 2, z);
            return;
        }
        for (int i = 0; i < height; i++) data.setBlock(x, y + i, z, theme.log);
        int top = y + height;
        int wide = theme == Theme.CANDY ? 2 : 2;
        for (int dy = -2; dy <= 1; dy++) {
            int rad = dy >= 1 ? 1 : wide;
            for (int dx = -rad; dx <= rad; dx++)
                for (int dz = -rad; dz <= rad; dz++) {
                    if (Math.abs(dx) == rad && Math.abs(dz) == rad && (dy == 1 || rnd(x + dx, z + dz, dy) < 0.5)) continue;
                    if (dx == 0 && dz == 0 && dy < 0) continue;
                    leaf(data, x + dx, top + dy, z + dz);
                }
        }
    }

    private void leaf(ChunkData data, int x, int y, int z) {
        if (x < 0 || x > 15 || z < 0 || z > 15) return;
        if (data.getType(x, y, z).isAir()) data.setBlock(x, y, z, leaves);
    }

    @Override
    public BiomeProvider getDefaultBiomeProvider(WorldInfo worldInfo) {
        Biome b = theme.biome;
        return new BiomeProvider() {
            @Override
            public Biome getBiome(WorldInfo worldInfo, int x, int y, int z) {
                return b;
            }

            @Override
            public List<Biome> getBiomes(WorldInfo worldInfo) {
                return List.of(b);
            }
        };
    }

    @Override
    public Location getFixedSpawnLocation(World world, Random random) {
        return new Location(world, 0.5, MapGenerator.LOBBY_Y + 1, 0.5);
    }

    @Override public boolean shouldGenerateNoise() { return false; }
    @Override public boolean shouldGenerateSurface() { return false; }
    @Override public boolean shouldGenerateCaves() { return false; }
    @Override public boolean shouldGenerateDecorations() { return false; }
    @Override public boolean shouldGenerateMobs() { return false; }
    @Override public boolean shouldGenerateStructures() { return false; }
}
