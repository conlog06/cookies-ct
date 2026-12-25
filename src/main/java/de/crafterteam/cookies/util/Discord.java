package de.crafterteam.cookies.util;

import de.crafterteam.cookies.CookiesPlugin;
import org.bukkit.Bukkit;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** Discord-Webhook: Rundenergebnisse, Saison-Sieger, Reports & Anti-Cheat-Verdacht (asynchron). */
public final class Discord {

    private Discord() {
    }

    public record Field(String name, String value, boolean inline) {}

    private static String json(String s) {
        StringBuilder b = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"' -> b.append("\\\"");
                case '\\' -> b.append("\\\\");
                case '\n' -> b.append("\\n");
                case '\r' -> {
                }
                default -> {
                    if (c < 0x20) b.append(String.format("\\u%04x", (int) c));
                    else b.append(c);
                }
            }
        }
        return b.append('"').toString();
    }

    /** kind: games, seasons, reports, anticheat – einzeln abschaltbar (discord.send.<kind>). */
    public static void send(CookiesPlugin plugin, String kind, String title, String description, int color, List<Field> fields) {
        String url = plugin.getConfig().getString("discord.webhook-url", "");
        if (url == null || url.isBlank() || !plugin.getConfig().getBoolean("discord.send." + kind, true)) return;
        StringBuilder f = new StringBuilder();
        for (Field x : fields) {
            if (!f.isEmpty()) f.append(',');
            f.append("{\"name\":").append(json(x.name())).append(",\"value\":").append(json(x.value().isEmpty() ? "–" : x.value()))
                    .append(",\"inline\":").append(x.inline()).append('}');
        }
        String body = "{\"username\":" + json(plugin.getConfig().getString("discord.username", "Cookies")) + ",\"embeds\":[{\"title\":" + json(title)
                + ",\"description\":" + json(description) + ",\"color\":" + color + ",\"fields\":[" + f + "],\"footer\":{\"text\":"
                + json(plugin.getConfig().getString("discord.footer", "CrafterTeam · Cookies")) + "}}]}";
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                HttpURLConnection con = (HttpURLConnection) URI.create(url.trim()).toURL().openConnection();
                con.setRequestMethod("POST");
                con.setDoOutput(true);
                con.setConnectTimeout(8000);
                con.setReadTimeout(8000);
                con.setRequestProperty("Content-Type", "application/json");
                con.setRequestProperty("User-Agent", "Cookies-Plugin");
                try (OutputStream o = con.getOutputStream()) {
                    o.write(body.getBytes(StandardCharsets.UTF_8));
                }
                int code = con.getResponseCode();
                if (code >= 300) plugin.getLogger().warning("Discord-Webhook: HTTP " + code);
                con.disconnect();
            } catch (Exception e) {
                plugin.getLogger().warning("Discord-Webhook fehlgeschlagen: " + e.getMessage());
            }
        });
    }

    /** MiniMessage-Tags entfernen (für Discord-Texte). */
    public static String plain(String mm) {
        return mm.replaceAll("<[^>]+>", "");
    }
}
