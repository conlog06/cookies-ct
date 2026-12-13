package de.crafterteam.cookies;

import de.crafterteam.cookies.game.Game;
import de.crafterteam.cookies.stats.Stats;
import de.crafterteam.cookies.util.Msg;
import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

public final class CookiesCommand implements BasicCommand {

    private final CookiesPlugin plugin;

    CookiesCommand(CookiesPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public void execute(CommandSourceStack source, String[] args) {
        handle(source.getSender(), args);
    }

    BasicCommand shortcut(String sub) {
        return new BasicCommand() {
            @Override
            public void execute(CommandSourceStack source, String[] args) {
                String[] a = new String[args.length + 1];
                a[0] = sub;
                System.arraycopy(args, 0, a, 1, args.length);
                handle(source.getSender(), a);
            }
        };
    }

    private void handle(CommandSender s, String[] args) {
        String sub = args.length == 0 ? "help" : args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "join", "spielen" -> { if (s instanceof Player p) plugin.games().join(p); }
            case "leave", "verlassen" -> { if (s instanceof Player p) plugin.games().leave(p); }
            case "spec", "zuschauen" -> { if (s instanceof Player p) plugin.games().spectate(p); }
            case "kosmetik", "cosmetics", "shop" -> {
                if (s instanceof Player p) de.crafterteam.cookies.game.Menus.cosmetics(plugin, p, de.crafterteam.cookies.game.Cosmetic.Category.KILL);
            }
            case "ranked", "saison", "season", "rang" -> { if (s instanceof Player p) de.crafterteam.cookies.game.Menus.ranked(plugin, p); }
            case "vote", "abstimmen", "map" -> {
                if (!(s instanceof Player p)) return;
                Game g = plugin.games().get(p);
                if (g != null) de.crafterteam.cookies.game.Menus.vote(g, p);
            }
            case "forcemap" -> {
                if (!s.hasPermission("cookies.admin")) return;
                Game g = s instanceof Player p && plugin.games().get(p) != null ? plugin.games().get(p) : plugin.games().current();
                Game.Variant v = args.length > 1 ? plugin.games().variant(String.join(" ", java.util.Arrays.copyOfRange(args, 1, args.length))) : null;
                if (g == null || v == null) {
                    Msg.send(s, "<bad>/cookies forcemap <Variante> <dim>– " + plugin.games().variants().stream().map(Game.Variant::name).toList());
                    return;
                }
                g.forceVariant(v.name());
                Msg.send(s, "<ok>Nächste Map: <txt>" + Msg.esc(v.name()));
            }
            case "pause" -> {
                if (!s.hasPermission("cookies.admin")) return;
                Game g = s instanceof Player p && plugin.games().get(p) != null ? plugin.games().get(p) : plugin.games().current();
                if (g != null) Msg.send(s, g.togglePause() ? "<mut>Pausiert." : "<mut>Fortgesetzt.");
            }
            case "setteam" -> {
                if (!s.hasPermission("cookies.admin")) return;
                if (args.length < 3) {
                    Msg.send(s, "<bad>/cookies setteam <Spieler> <Team>");
                    return;
                }
                Player t = org.bukkit.Bukkit.getPlayerExact(args[1]);
                de.crafterteam.cookies.game.TeamColor c = null;
                for (de.crafterteam.cookies.game.TeamColor tc : de.crafterteam.cookies.game.TeamColor.values())
                    if (tc.name().equalsIgnoreCase(args[2]) || tc.displayName().equalsIgnoreCase(args[2])) c = tc;
                Game g = t == null ? null : plugin.games().get(t);
                if (g == null || c == null) {
                    Msg.send(s, "<bad>Spieler nicht in einer Runde oder Team unbekannt.");
                    return;
                }
                g.setTeam(t, c);
                Msg.send(s, "<ok>" + Msg.esc(t.getName()) + " → " + c.colored());
            }
            case "debug" -> {
                if (!s.hasPermission("cookies.admin")) return;
                for (Game g : plugin.games().all()) {
                    Msg.send(s, "<acc>Runde " + g.world().getName());
                    for (String line : g.debug()) s.sendMessage(Msg.mm("  " + line));
                }
                s.sendMessage(Msg.mm("  <mut>Resourcepack: <txt>" + (plugin.resourcePack().active() ? "aktiv" : "aus")
                        + " <dim>| <mut>Lobby-DB Coins: <txt>" + plugin.coins().shared()));
            }
            case "start" -> {
                if (!(s instanceof Player p)) return;
                if (!p.hasPermission("cookies.start")) {
                    Msg.send(p, "<bad>Dazu fehlt dir die Berechtigung.");
                    return;
                }
                Game g = plugin.games().get(p);
                if (g == null) Msg.send(p, "<bad>Du bist in keiner Lobby.");
                else g.forceStart(p);
            }
            case "stats" -> stats(s, args.length > 1 ? args[1] : null);
            case "top" -> top(s, args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "wins");
            case "setlobby" -> {
                if (s instanceof Player p && p.hasPermission("cookies.admin")) {
                    plugin.setLobby(p.getLocation());
                    Msg.send(p, "<ok>Rückkehr-Ort gesetzt.");
                }
            }
            case "reload" -> {
                if (s.hasPermission("cookies.admin")) {
                    plugin.reloadConfig();
                    Msg.send(s, "<ok>Config neu geladen. <dim>(Kurzbefehle erst nach Neustart)");
                }
            }
            default -> help(s);
        }
    }

    private void help(CommandSender s) {
        Msg.send(s, "<logo> <dim>| <mut>Befehle");
        String[][] l = {{"join", "Runde beitreten"}, {"leave", "Runde verlassen"}, {"zuschauen", "laufender Runde zuschauen"},
                {"stats [spieler]", "Statistiken"}, {"ranked", "Rang & Saison"}, {"kosmetik", "Kosmetik-Shop"}, {"vote", "Map-Abstimmung"}, {"top [wins|kills|cookies|blocks]", "Bestenliste"}, {"start", "Runde sofort starten (VIP)"}};
        for (String[] e : l) s.sendMessage(Msg.mm("  <acc>/cookies " + e[0] + " <dim>– <mut>" + e[1]));
    }

    private void stats(CommandSender s, String name) {
        OfflinePlayer op = name == null ? (s instanceof Player p ? p : null) : Bukkit.getOfflinePlayerIfCached(name);
        if (op == null) {
            Msg.send(s, "<bad>Spieler nicht gefunden.");
            return;
        }
        Stats.Entry e = plugin.stats().get(op.getUniqueId());
        if (e == null) {
            Msg.send(s, "<mut>Noch keine Statistiken.");
            return;
        }
        int games = Math.max(1, e.get("games"));
        Msg.send(s, "<acc><bold>Stats von " + Msg.esc(e.name()));
        s.sendMessage(Msg.mm("  <mut>Siege <txt>" + e.get("wins") + " <dim>(" + Math.round(e.get("wins") * 100.0 / games) + " %) <dim>| <mut>Spiele <txt>" + e.get("games")));
        s.sendMessage(Msg.mm("  <mut>Kills <txt>" + e.get("kills") + " <dim>| <mut>Tode <txt>" + e.get("deaths")));
        s.sendMessage(Msg.mm("  <mut>Kekse gesammelt <acc>" + e.get("cookies") + " <dim>| <mut>Cube-Blöcke <txt>" + e.get("blocks") + " <dim>| <mut>aus Quellen <txt>" + e.get("gold")));
    }

    private void top(CommandSender s, String key) {
        if (!Stats.KEYS.contains(key)) key = "wins";
        List<Stats.Entry> top = plugin.stats().top(key, 10);
        Msg.send(s, "<acc><bold>Top 10 – " + key);
        int i = 1;
        for (Stats.Entry e : top) s.sendMessage(Msg.mm("  <acc>#" + i++ + " <txt>" + Msg.esc(e.name()) + " <dim>– <txt>" + e.get(key)));
        if (top.isEmpty()) s.sendMessage(Msg.mm("  <dim>Noch keine Einträge."));
    }

    @Override
    public Collection<String> suggest(CommandSourceStack source, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length <= 1) {
            String pre = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
            for (String c : List.of("join", "leave", "zuschauen", "stats", "top", "start", "kosmetik", "ranked", "vote",
                    "forcemap", "pause", "setteam", "debug", "setlobby", "reload"))
                if (c.startsWith(pre)) out.add(c);
        } else if (args.length == 2 && args[0].equalsIgnoreCase("top")) {
            for (String k : Stats.KEYS) if (k.startsWith(args[1].toLowerCase(Locale.ROOT))) out.add(k);
        }
        return out;
    }
}
