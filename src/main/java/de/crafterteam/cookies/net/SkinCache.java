package de.crafterteam.cookies.net;

import com.destroystokyo.paper.profile.ProfileProperty;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import de.crafterteam.cookies.CookiesPlugin;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Eigene Skins aus PNG-Dateien (plugins/Cookies/skins/*.png) für Bots.
 * Minecraft braucht signierte Texturen – die holt das Plugin einmalig über MineSkin (api.mineskin.org)
 * und merkt sie sich in skins/cache.yml (pro Datei-Hash), danach geht es ohne Internet.
 */
public final class SkinCache {

    private final CookiesPlugin plugin;
    private final File dir;
    private final File cacheFile;
    private final Map<String, ProfileProperty> ready = new ConcurrentHashMap<>();   // Dateiname → Textur
    private final Map<String, Boolean> pending = new ConcurrentHashMap<>();

    public SkinCache(CookiesPlugin plugin) {
        this.plugin = plugin;
        this.dir = new File(plugin.getDataFolder(), "skins");
        this.cacheFile = new File(dir, "cache.yml");
    }

    public void start() {
        dir.mkdirs();
        if (!new File(dir, "admin_dummi.png").exists()) plugin.saveResource("skins/admin_dummi.png", false);
        for (String entry : plugin.getConfig().getStringList("bots.skins")) {
            String sk = entry.split(":", 2)[0].trim();
            if (isFile(sk)) prepare(sk);
        }
    }

    public static boolean isFile(String skin) {
        return skin.toLowerCase().endsWith(".png");
    }

    /** Textur für eine PNG-Datei, oder null (noch nicht da / Fehler). */
    public ProfileProperty texture(String file) {
        ProfileProperty p = ready.get(file);
        if (p == null) prepare(file);
        return p;
    }

    private void prepare(String file) {
        if (ready.containsKey(file) || pending.putIfAbsent(file, true) != null) return;
        File f = new File(dir, file.replaceAll("[^A-Za-z0-9_.-]", ""));
        if (!f.exists()) {
            plugin.getLogger().warning("Bot-Skin " + f.getName() + " fehlt in plugins/Cookies/skins/.");
            pending.remove(file);
            return;
        }
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                byte[] png = Files.readAllBytes(f.toPath());
                String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(png));
                YamlConfiguration cache = YamlConfiguration.loadConfiguration(cacheFile);
                String value = cache.getString(hash + ".value"), sig = cache.getString(hash + ".signature");
                if (value == null || sig == null) {
                    String[] got = upload(f.getName(), png);
                    value = got[0];
                    sig = got[1];
                    synchronized (this) {
                        YamlConfiguration c = YamlConfiguration.loadConfiguration(cacheFile);
                        c.set(hash + ".file", f.getName());
                        c.set(hash + ".value", value);
                        c.set(hash + ".signature", sig);
                        c.save(cacheFile);
                    }
                    plugin.getLogger().info("Bot-Skin " + f.getName() + " über MineSkin signiert und gespeichert.");
                }
                ready.put(file, new ProfileProperty("textures", value, sig));
            } catch (Exception e) {
                plugin.getLogger().warning("Bot-Skin " + f.getName() + " konnte nicht geladen werden: " + e.getMessage());
            } finally {
                pending.remove(file);
            }
        });
    }

    /** PNG bei MineSkin hochladen → {value, signature}. */
    private String[] upload(String name, byte[] png) throws IOException {
        String boundary = "----cookies" + UUID.randomUUID().toString().replace("-", "");
        HttpURLConnection con = (HttpURLConnection) URI.create("https://api.mineskin.org/v2/generate").toURL().openConnection();
        con.setRequestMethod("POST");
        con.setDoOutput(true);
        con.setConnectTimeout(15000);
        con.setReadTimeout(60000);
        con.setRequestProperty("User-Agent", "Cookies-Plugin/" + plugin.getPluginMeta().getVersion());
        con.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);
        String key = plugin.getConfig().getString("bots.mineskin-api-key", "");
        if (key != null && !key.isBlank()) con.setRequestProperty("Authorization", "Bearer " + key.trim());
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        String dash = "--" + boundary + "\r\n";
        body.write((dash + "Content-Disposition: form-data; name=\"visibility\"\r\n\r\nunlisted\r\n").getBytes(StandardCharsets.UTF_8));
        body.write((dash + "Content-Disposition: form-data; name=\"variant\"\r\n\r\nclassic\r\n").getBytes(StandardCharsets.UTF_8));
        body.write((dash + "Content-Disposition: form-data; name=\"file\"; filename=\"" + name + "\"\r\nContent-Type: image/png\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        body.write(png);
        body.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        try (OutputStream out = con.getOutputStream()) {
            body.writeTo(out);
        }
        int code = con.getResponseCode();
        String text;
        try (InputStream in = code >= 400 ? con.getErrorStream() : con.getInputStream()) {
            text = in == null ? "" : new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        if (code >= 400) throw new IOException("MineSkin HTTP " + code + ": " + text.substring(0, Math.min(200, text.length())));
        JsonObject root = JsonParser.parseString(text).getAsJsonObject();
        JsonObject data = root.getAsJsonObject("skin").getAsJsonObject("texture").getAsJsonObject("data");
        return new String[]{data.get("value").getAsString(), data.get("signature").getAsString()};
    }
}
