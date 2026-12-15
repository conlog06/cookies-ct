package de.crafterteam.cookies.map;

import de.crafterteam.cookies.CookiesPlugin;
import org.bukkit.Bukkit;
import org.bukkit.ChunkSnapshot;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Blöcke einer Editor-Map als komprimierte Datei (.cmap): Palette der Block-Daten + alle Nicht-Luft-Blöcke.
 * Speichern liest Chunk-Snapshots (asynchron auswertbar), Einfügen läuft in Portionen pro Tick.
 */
public final class Schematic {

    private Schematic() {
    }

    /** Alle Blöcke im Umkreis (Chunks) speichern. done: Anzahl Blöcke oder -1 bei Fehler (Hauptthread). */
    public static void save(CookiesPlugin plugin, World w, int chunkRadius, File out, Consumer<Integer> done) {
        List<CompletableFuture<ChunkSnapshot>> fs = new ArrayList<>();
        for (int cx = -chunkRadius; cx <= chunkRadius; cx++)
            for (int cz = -chunkRadius; cz <= chunkRadius; cz++)
                fs.add(w.getChunkAtAsync(cx, cz, false).thenApply(c -> c == null ? null : c.getChunkSnapshot(true, false, false)));
        int minY = w.getMinHeight(), maxY = w.getMaxHeight();
        CompletableFuture.allOf(fs.toArray(CompletableFuture[]::new)).whenComplete((ok, err) -> {
            List<ChunkSnapshot> snaps = new ArrayList<>();
            for (CompletableFuture<ChunkSnapshot> f : fs) {
                ChunkSnapshot s = f.getNow(null);
                if (s != null) snaps.add(s);
            }
            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                int count;
                try {
                    count = write(snaps, minY, maxY, out);
                } catch (IOException e) {
                    plugin.getLogger().warning("Map konnte nicht gespeichert werden: " + e.getMessage());
                    count = -1;
                }
                int c = count;
                Bukkit.getScheduler().runTask(plugin, () -> done.accept(c));
            });
        });
    }

    private static int write(List<ChunkSnapshot> snaps, int minY, int maxY, File out) throws IOException {
        Map<String, Integer> palette = new HashMap<>();
        List<String> paletteList = new ArrayList<>();
        List<int[]> blocks = new ArrayList<>();   // x, y, z, paletteIndex
        for (ChunkSnapshot s : snaps) {
            if (s.isSectionEmpty(0) && allEmpty(s, minY, maxY)) continue;
            int bx = s.getX() << 4, bz = s.getZ() << 4;
            for (int x = 0; x < 16; x++)
                for (int z = 0; z < 16; z++) {
                    int top = Math.min(maxY - 1, s.getHighestBlockYAt(x, z) + 1);
                    for (int y = minY; y <= top; y++) {
                        BlockData d = s.getBlockData(x, y, z);
                        if (d.getMaterial().isAir()) continue;
                        String k = d.getAsString();
                        Integer idx = palette.get(k);
                        if (idx == null) {
                            idx = paletteList.size();
                            palette.put(k, idx);
                            paletteList.add(k);
                        }
                        blocks.add(new int[]{bx + x, y, bz + z, idx});
                    }
                }
        }
        out.getParentFile().mkdirs();
        try (DataOutputStream o = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(new FileOutputStream(out))))) {
            o.writeInt(1);
            o.writeInt(paletteList.size());
            for (String p : paletteList) o.writeUTF(p);
            o.writeInt(blocks.size());
            for (int[] b : blocks) {
                o.writeInt(b[0]);
                o.writeShort(b[1]);
                o.writeInt(b[2]);
                o.writeInt(b[3]);
            }
        }
        return blocks.size();
    }

    private static boolean allEmpty(ChunkSnapshot s, int minY, int maxY) {
        for (int y = minY; y < maxY; y += 16) if (!s.isSectionEmpty((y - minY) >> 4)) return false;
        return true;
    }

    /** Datei lesen (asynchron) und in Portionen einfügen; done auf dem Hauptthread. */
    public static void paste(CookiesPlugin plugin, World w, File in, Runnable done) {
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            String[] pal;
            int[] data;
            try (DataInputStream i = new DataInputStream(new BufferedInputStream(new GZIPInputStream(new FileInputStream(in))))) {
                i.readInt();
                pal = new String[i.readInt()];
                for (int k = 0; k < pal.length; k++) pal[k] = i.readUTF();
                int n = i.readInt();
                data = new int[n * 4];
                for (int k = 0; k < n; k++) {
                    data[k * 4] = i.readInt();
                    data[k * 4 + 1] = i.readShort();
                    data[k * 4 + 2] = i.readInt();
                    data[k * 4 + 3] = i.readInt();
                }
            } catch (IOException e) {
                plugin.getLogger().warning("Map-Datei " + in.getName() + " konnte nicht gelesen werden: " + e.getMessage());
                Bukkit.getScheduler().runTask(plugin, done);
                return;
            }
            String[] palette = pal;
            int[] blocks = data;
            Bukkit.getScheduler().runTask(plugin, () -> {
                BlockData[] bd = new BlockData[palette.length];
                for (int k = 0; k < palette.length; k++) {
                    try {
                        bd[k] = Bukkit.createBlockData(palette[k]);
                    } catch (IllegalArgumentException e) {
                        bd[k] = null;   // unbekannter Block (andere Version)
                    }
                }
                int total = blocks.length / 4;
                int per = Math.max(2000, plugin.getConfig().getInt("editor.paste-per-tick", 40000));
                int[] pos = {0};
                Bukkit.getScheduler().runTaskTimer(plugin, task -> {
                    if (!Bukkit.getWorlds().contains(w)) {
                        task.cancel();
                        return;
                    }
                    int end = Math.min(total, pos[0] + per);
                    for (int k = pos[0]; k < end; k++) {
                        BlockData d = bd[blocks[k * 4 + 3]];
                        if (d != null) w.getBlockAt(blocks[k * 4], blocks[k * 4 + 1], blocks[k * 4 + 2]).setBlockData(d, false);
                    }
                    pos[0] = end;
                    if (end >= total) {
                        task.cancel();
                        done.run();
                    }
                }, 1L, 1L);
            });
        });
    }
}
