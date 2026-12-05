package de.crafterteam.cookies.util;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.command.CommandSender;

/**
 * Texte & Farbpalette (Keks-Töne). Eigene Tags:
 * <pri> Karamell, <acc> Gold, <ok> Grün, <bad> Rot, <info> Hellblau, <mut> Grau, <dim> Dunkelgrau,
 * <txt> fast Weiß, <choc> Schoko, <logo> Cookies-Schriftzug.
 */
public final class Msg {

    public static final String PRIMARY = "#E0A458";
    public static final String CHOC = "#8B5A3C";
    public static final String ACCENT = "#FFD166";
    public static final String OK = "#4ADE80";
    public static final String BAD = "#F87171";
    public static final String INFO = "#60A5FA";
    public static final String MUTED = "#A1A1AA";
    public static final String DIM = "#52525B";
    public static final String TEXT = "#F4F4F5";

    public static final String LOGO = "<bold><gradient:" + CHOC + ":" + PRIMARY + ":" + ACCENT + ">Cookies</gradient></bold>";
    public static final String PREFIX = "<dim>[</dim><gradient:" + CHOC + ":" + PRIMARY + ">🍪</gradient><dim>]</dim> <mut>";

    private static final TagResolver PALETTE = TagResolver.resolver(
            color("pri", PRIMARY), color("acc", ACCENT), color("ok", OK), color("bad", BAD),
            color("info", INFO), color("mut", MUTED), color("dim", DIM), color("txt", TEXT), color("choc", CHOC),
            Placeholder.parsed("logo", LOGO));

    private static final MiniMessage MM = MiniMessage.builder().editTags(b -> b.resolver(PALETTE)).build();

    private Msg() {
    }

    private static TagResolver color(String name, String hex) {
        return TagResolver.resolver(name, (args, ctx) ->
                net.kyori.adventure.text.minimessage.tag.Tag.styling(net.kyori.adventure.text.format.TextColor.fromHexString(hex)));
    }

    public static Component mm(String text) {
        return MM.deserialize(text);
    }

    public static Component item(String text) {
        return MM.deserialize(text).decoration(TextDecoration.ITALIC, false);
    }

    public static Component prefixed(String text) {
        return MM.deserialize(PREFIX + text);
    }

    public static void send(CommandSender to, String text) {
        to.sendMessage(prefixed(text));
    }

    public static String esc(String raw) {
        return MM.escapeTags(raw);
    }

    public static String bar(double fraction, int length, String fullColor) {
        int filled = (int) Math.round(Math.max(0, Math.min(1, fraction)) * length);
        return "<" + fullColor + ">" + "▌".repeat(filled) + "<dim>" + "▌".repeat(length - filled);
    }
}
