package de.crafterteam.cookies.net;

import com.sun.net.httpserver.HttpServer;
import de.crafterteam.cookies.CookiesPlugin;
import de.crafterteam.cookies.util.Msg;
import net.kyori.adventure.resource.ResourcePackInfo;
import net.kyori.adventure.resource.ResourcePackRequest;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.UUID;

/**
 * Eigenes Cookies-Resourcepack (Keks-Texturen, Keksblock, Maschinen-Icons …).
 * Das Pack steckt im Plugin; ausgeliefert über einen eingebauten Mini-Webserver (Port in der config)
 * oder über eine eigene URL. Ohne Pack bleiben die Items Vanilla (keine kaputten Texturen).
 */
public final class ResourcePack implements org.bukkit.event.Listener {

    private static final UUID PACK_ID = UUID.fromString("c00c1e5a-c00c-4e5a-8c00-c00c1e5ac00c");

    private final CookiesPlugin plugin;
    private byte[] data;
    private String sha1;
    private String url;
    private HttpServer server;
    private final java.util.Set<UUID> loaded = java.util.concurrent.ConcurrentHashMap.newKeySet();

    public ResourcePack(CookiesPlugin plugin) {
        this.plugin = plugin;
    }

    public boolean active() {
        return url != null;
    }

    public void start() {
        if (!plugin.getConfig().getBoolean("resource-pack.enabled", true)) return;
        try (InputStream in = plugin.getResource("cookies-pack.zip")) {
            if (in == null) {
                plugin.getLogger().warning("Resourcepack fehlt im Plugin.");
                return;
            }
            data = in.readAllBytes();
            sha1 = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(data));
        } catch (Exception e) {
            plugin.getLogger().warning("Resourcepack konnte nicht gelesen werden: " + e.getMessage());
            return;
        }
        String external = plugin.getConfig().getString("resource-pack.url", "");
        if (external != null && !external.isBlank()) {
            url = external;
            String h = plugin.getConfig().getString("resource-pack.sha1", "");
            if (h != null && !h.isBlank()) sha1 = h;
            plugin.getLogger().info("Resourcepack über externe URL: " + url);
            return;
        }
        if (!plugin.getConfig().getBoolean("resource-pack.host.enabled", true)) return;
        String host = plugin.getConfig().getString("resource-pack.host.public-address", "");
        if (host == null || host.isBlank()) host = Bukkit.getIp();
        if (host == null || host.isBlank()) {
            plugin.getLogger().warning("Resourcepack: resource-pack.host.public-address in der config setzen (IP oder Domain des Servers) – sonst kein Pack.");
            return;
        }
        int port = plugin.getConfig().getInt("resource-pack.host.port", 8166);
        try {
            server = HttpServer.create(new InetSocketAddress(port), 0);
            String path = "/cookies-" + sha1.substring(0, 12) + ".zip";
            server.createContext(path, ex -> {
                ex.getResponseHeaders().add("Content-Type", "application/zip");
                ex.sendResponseHeaders(200, data.length);
                try (OutputStream os = ex.getResponseBody()) {
                    os.write(data);
                }
            });
            server.setExecutor(java.util.concurrent.Executors.newFixedThreadPool(2, r -> {
                Thread t = new Thread(r, "Cookies-Pack");
                t.setDaemon(true);
                return t;
            }));
            server.start();
            url = "http://" + host + ":" + port + path;
            plugin.getLogger().info("Resourcepack wird ausgeliefert: " + url);
        } catch (IOException e) {
            plugin.getLogger().warning("Resourcepack-Webserver auf Port " + port + " nicht möglich: " + e.getMessage());
        }
    }

    /** Hat der Spieler das Pack geladen? (eigene Sounds & Musik) */
    public boolean loaded(Player p) {
        return loaded.contains(p.getUniqueId()) || de.crafterteam.cookies.util.TurnierHook.sharedPack(p);
    }

    @org.bukkit.event.EventHandler
    public void onStatus(org.bukkit.event.player.PlayerResourcePackStatusEvent e) {
        if (!PACK_ID.equals(e.getID())) return;
        switch (e.getStatus()) {
            case SUCCESSFULLY_LOADED -> loaded.add(e.getPlayer().getUniqueId());
            case DECLINED, FAILED_DOWNLOAD, FAILED_RELOAD, INVALID_URL, DISCARDED -> loaded.remove(e.getPlayer().getUniqueId());
            default -> {
            }
        }
    }

    @org.bukkit.event.EventHandler
    public void onQuit(org.bukkit.event.player.PlayerQuitEvent e) {
        loaded.remove(e.getPlayer().getUniqueId());
    }

    public void stop() {
        if (server != null) server.stop(0);
    }

    public void send(Player p) {
        // gemeinsamer Server: das Turnier-Plugin liefert ein Paket für alle Spielmodi aus
        if (url == null || de.crafterteam.cookies.util.TurnierHook.sharedPack()) return;
        try {
            ResourcePackInfo info = ResourcePackInfo.resourcePackInfo(PACK_ID, URI.create(url), sha1);
            p.sendResourcePacks(ResourcePackRequest.resourcePackRequest()
                    .packs(info)
                    .required(plugin.getConfig().getBoolean("resource-pack.required", true))
                    .prompt(Msg.mm(plugin.getConfig().getString("resource-pack.prompt",
                            "<acc>Cookies-Texturen <mut>– Kekse, Keksblöcke & Maschinen sehen damit richtig lecker aus!")))
                    .build());
        } catch (RuntimeException e) {
            plugin.getLogger().warning("Resourcepack konnte nicht gesendet werden: " + e.getMessage());
        }
    }

    /** Eigenes Item-Modell setzen (nur wenn das Pack aktiv ist). */
    public ItemStack model(ItemStack it, String name) {
        // Nur bei Pflicht-Pack: wer ablehnen darf, soll keine fehlenden Texturen sehen
        if (url == null || it == null || !plugin.getConfig().getBoolean("resource-pack.required", true)) return it;
        it.editMeta(m -> m.setItemModel(new NamespacedKey("cookies", name)));
        return it;
    }
}
