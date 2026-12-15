package de.crafterteam.cookies.util;

import de.crafterteam.cookies.CookiesPlugin;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.sound.SoundStop;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;

/**
 * Eigene Sounds aus dem Cookies-Resourcepack (cookies:…). Wer das Pack nicht geladen hat, hört den Vanilla-Ersatz.
 */
public enum Sfx {
    PICKUP("pickup", org.bukkit.Sound.ENTITY_ITEM_PICKUP, 0.6f, 1.3f),
    DELIVER("deliver", org.bukkit.Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1f, 1.2f),
    CUBE("cube", org.bukkit.Sound.BLOCK_MUD_BRICKS_PLACE, 0.6f, 1.2f),
    STEAL("steal", org.bukkit.Sound.BLOCK_NOTE_BLOCK_BASS, 1f, 0.6f),
    WIN("win", org.bukkit.Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f),
    LOSE("lose", org.bukkit.Sound.ENTITY_VILLAGER_NO, 1f, 1f),
    TICK("tick", org.bukkit.Sound.BLOCK_NOTE_BLOCK_HAT, 1f, 1f),
    START("start", org.bukkit.Sound.ENTITY_ENDER_DRAGON_GROWL, 0.5f, 1.4f),
    KILL("kill", org.bukkit.Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1.2f),
    QUEST("quest", org.bukkit.Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.6f, 1.4f);

    public static final Key MUSIC = Key.key("cookies", "music.lobby");

    private static CookiesPlugin plugin;

    private final Key key;
    private final org.bukkit.Sound fallback;
    private final float volume, pitch;

    Sfx(String key, org.bukkit.Sound fallback, float volume, float pitch) {
        this.key = Key.key("cookies", key);
        this.fallback = fallback;
        this.volume = volume;
        this.pitch = pitch;
    }

    public static void init(CookiesPlugin pl) {
        plugin = pl;
    }

    private static boolean custom(Player p) {
        return plugin != null && plugin.resourcePack() != null && plugin.resourcePack().loaded(p);
    }

    public void play(Player p) {
        play(p, p.getLocation());
    }

    public void play(Player p, Location at) {
        if (custom(p)) p.playSound(Sound.sound(key, Sound.Source.MASTER, volume, 1f), at.getX(), at.getY(), at.getZ());
        else p.playSound(at, fallback, volume, pitch);
    }

    /** An alle Spieler in der Welt (positionsabhängig). */
    public void play(World w, Location at) {
        for (Player p : w.getPlayers()) if (p.getLocation().distanceSquared(at) < 48 * 48) play(p, at);
    }

    // ── Lobby-Musik ──────────────────────────────────────────────────

    public static boolean music(Player p) {
        if (!custom(p) || !plugin.getConfig().getBoolean("music.enabled", true)) return false;
        var e = plugin.stats().get(p.getUniqueId());
        if (e != null && e.get("music_off") > 0) return false;
        p.playSound(Sound.sound(MUSIC, Sound.Source.RECORD, (float) plugin.getConfig().getDouble("music.volume", 0.5), 1f), Sound.Emitter.self());
        return true;
    }

    public static void stopMusic(Player p) {
        p.stopSound(SoundStop.named(MUSIC));
    }
}
