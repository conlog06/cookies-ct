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
            case "quests", "quest", "aufgaben" -> { if (s instanceof Player p) de.crafterteam.cookies.game.Menus.quests(plugin, p); }
            case "battlepass", "bp", "pass" -> { if (s instanceof Player p) de.crafterteam.cookies.game.Menus.battlepass(plugin, p, plugin.battlepass().tier(p) / 7); }
            case "titel", "title", "titles" -> { if (s instanceof Player p) de.crafterteam.cookies.game.Menus.titles(plugin, p); }
            case "prestige" -> { if (s instanceof Player p) de.crafterteam.cookies.game.Menus.prestige(plugin, p); }
            case "runden", "lobbys", "lobbies" -> { if (s instanceof Player p) de.crafterteam.cookies.game.Menus.lobbies(plugin, p); }
            case "klasse", "class" -> {
                if (!(s instanceof Player p)) return;
                Game g = plugin.games().get(p);
                if (g == null || (g.state() != Game.State.WAITING && g.state() != Game.State.COUNTDOWN)) Msg.send(p, "<bad>Klassen wählst du in der Wartelobby.");
                else de.crafterteam.cookies.game.Menus.classes(g, p);
            }
            case "bewerten", "rate" -> {
                if (!(s instanceof Player p)) return;
                int stars;
                try {
                    stars = Integer.parseInt(args.length > 1 ? args[1] : "0");
                } catch (NumberFormatException ex) {
                    stars = 0;
                }
                if (stars < 1 || stars > 5) {
                    Msg.send(p, "<bad>/cookies bewerten <1-5>");
                    return;
                }
                String map = plugin.ratings().rate(p.getUniqueId(), stars);
                if (map == null) Msg.send(p, "<bad>Bewerten geht nur kurz nach einer Runde.");
                else Msg.send(p, "<ok>Danke! <txt>" + Msg.esc(map) + " <mut>→ " + "<acc>" + "★".repeat(stars) + " <dim>(Ø "
                        + String.format(Locale.ROOT, "%.1f", plugin.ratings().average(map)) + ")");
            }
            case "tutorial" -> { if (s instanceof Player p) plugin.games().tutorial(p); }
            case "clans", "clan", "clankrieg" -> { if (s instanceof Player p) de.crafterteam.cookies.game.Menus.clans(plugin, p); }
            case "duell", "duel" -> {
                if (!(s instanceof Player p)) return;
                if (args.length >= 2 && (args[1].equalsIgnoreCase("annehmen") || args[1].equalsIgnoreCase("accept"))) {
                    plugin.games().accept(p, args.length >= 3 ? args[2] : null);
                } else if (args.length >= 2) {
                    Player t = Bukkit.getPlayerExact(args[1]);
                    if (t == null) Msg.send(p, "<bad>Spieler nicht online.");
                    else plugin.games().challenge(p, t);
                } else plugin.games().duelQueue(p);
            }
            case "musik", "music" -> {
                if (!(s instanceof Player p)) return;
                Stats.Entry e = plugin.stats().get(p.getUniqueId());
                boolean off = e == null || e.get("music_off") == 0;
                plugin.stats().set(p.getUniqueId(), p.getName(), "music_off", off ? 1 : 0);
                Game g = plugin.games().get(p);
                if (g != null) g.toggleMusic(p, !off);
                Msg.send(p, off ? "<mut>Lobby-Musik <bad>aus<mut>." : "<mut>Lobby-Musik <ok>an<mut>.");
            }
            case "melden", "report" -> {
                if (!(s instanceof Player p)) return;
                Game g = plugin.games().get(p);
                if (g == null) {
                    Msg.send(p, "<bad>Melden geht nur in einer Runde. <mut>Sonst: /report");
                    return;
                }
                Player t = args.length > 1 ? Bukkit.getPlayerExact(args[1]) : null;
                if (t != null && g.contains(t)) de.crafterteam.cookies.game.Menus.reportReason(g, p, t);
                else de.crafterteam.cookies.game.Menus.report(g, p);
            }
            case "replay" -> {
                if (!(s instanceof Player p) || !p.hasPermission("cookies.report.view")) return;
                if (args.length < 2 || args[1].equalsIgnoreCase("liste")) {
                    Msg.send(p, "<acc>Letzte Reports: <txt>" + String.join(", ", plugin.reports().list()) + " <dim>– /cookies replay <id>");
                    return;
                }
                plugin.reports().replay(p, args[1].toLowerCase(Locale.ROOT));
            }
            case "holo", "hologramm" -> {
                if (!(s instanceof Player p) || !p.hasPermission("cookies.admin")) return;
                String a = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "";
                switch (a) {
                    case "add", "setzen" -> {
                        String type = args.length > 2 ? args[2].toLowerCase(Locale.ROOT) : "cycle";
                        if (!de.crafterteam.cookies.lobby.Holograms.TYPES.contains(type)) {
                            Msg.send(p, "<bad>Typen: <txt>" + String.join(", ", de.crafterteam.cookies.lobby.Holograms.TYPES));
                            return;
                        }
                        plugin.holograms().add(p.getLocation(), type);
                        Msg.send(p, "<ok>Hologramm <txt>" + type + " <ok>gesetzt.");
                    }
                    case "remove", "entfernen" -> Msg.send(p, plugin.holograms().removeNear(p.getLocation()) ? "<ok>Hologramm entfernt." : "<bad>Kein Hologramm in der Nähe (5 Blöcke).");
                    default -> Msg.send(p, "<acc>/cookies holo add <" + String.join("|", de.crafterteam.cookies.lobby.Holograms.TYPES) + "> <dim>| <acc>/cookies holo remove <dim>– "
                            + plugin.holograms().count() + " aktiv");
                }
            }
            case "editor" -> {
                if (!(s instanceof Player p) || !p.hasPermission("cookies.editor")) return;
                editor(p, args);
            }
            case "vote", "abstimmen", "map" -> {
                if (!(s instanceof Player p)) return;
                Game g = plugin.games().get(p);
                if (g != null) de.crafterteam.cookies.game.Menus.vote(g, p);
            }
            case "bots" -> {
                if (!s.hasPermission("cookies.admin")) {
                    Msg.send(s, "<bad>Keine Rechte.");
                    return;
                }
                if (args.length < 2) {
                    Msg.send(s, "<mut>Bots sind <txt>" + (plugin.getConfig().getBoolean("bots.enabled", true) ? "<ok>an" : "<bad>aus")
                            + "<mut>. <dim>/cookies bots <an|aus>");
                    return;
                }
                boolean on = args[1].equalsIgnoreCase("an") || args[1].equalsIgnoreCase("on") || args[1].equalsIgnoreCase("true");
                plugin.getConfig().set("bots.enabled", on);
                plugin.saveConfig();
                Msg.send(s, "<mut>Bots " + (on ? "<ok>eingeschaltet" : "<bad>ausgeschaltet") + "<mut> (gilt ab der nächsten Runde).");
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

    private void editor(Player p, String[] args) {
        String a = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "";
        var ed = plugin.editor();
        switch (a) {
            case "neu", "new", "create" -> {
                if (args.length < 3) {
                    Msg.send(p, "<bad>/cookies editor neu <Name> [Teams 2-8] [Teamgröße 1-8] [baeckerei|candy|winter]");
                    return;
                }
                int teams = args.length > 3 ? parse(args[3], 4) : 4;
                int size = args.length > 4 ? parse(args[4], 2) : 2;
                de.crafterteam.cookies.map.Theme theme = de.crafterteam.cookies.map.Theme.parse(args.length > 5 ? args[5] : "baeckerei");
                ed.create(p, args[2], teams, size, theme);
            }
            case "bearbeiten", "edit", "open" -> {
                if (args.length < 3) {
                    Msg.send(p, "<bad>/cookies editor bearbeiten <Name>");
                    return;
                }
                ed.open(p, args[2], false);
            }
            case "verlassen", "leave", "exit" -> ed.leave(p);
            case "liste", "list" -> Msg.send(p, "<acc>Eigene Maps: <txt>" + (ed.list().isEmpty() ? "keine" : String.join(", ", ed.list())));
            case "entfernen", "remove" -> {
                if (args.length < 3) return;
                Msg.send(p, ed.unregister(args[2]) ? "<ok>Aus der Map-Rotation genommen. <dim>(Dateien bleiben)" : "<bad>Nicht in der Rotation.");
            }
            default -> {
                Msg.send(p, "<acc><bold>Map-Editor");
                String[][] l = {{"neu <Name> [Teams] [Größe] [Thema]", "neue Map anlegen"}, {"bearbeiten <Name>", "weiterbauen"},
                        {"verlassen", "Editor beenden"}, {"liste", "eigene Maps"}, {"entfernen <Name>", "aus der Rotation nehmen"}};
                for (String[] e : l) p.sendMessage(Msg.mm("  <acc>/cookies editor " + e[0] + " <dim>– <mut>" + e[1]));
            }
        }
    }

    private static int parse(String s, int def) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return def;
        }
    }

    private void help(CommandSender s) {
        Msg.send(s, "<logo> <dim>| <mut>Befehle");
        String[][] l = {{"join", "Runde beitreten"}, {"leave", "Runde verlassen"}, {"zuschauen", "laufender Runde zuschauen"},
                {"stats [spieler]", "Statistiken"}, {"ranked", "Rang & Saison"}, {"quests", "Tages- & Wochenquests"}, {"duell [spieler]", "Keks-Duell 1 gegen 1"},
                {"tutorial", "Geführte Proberunde"}, {"battlepass", "Saison-Belohnungen"}, {"titel", "Titel tragen"}, {"prestige", "Prestige ab Level 50"},
                {"runden", "Lobby wählen"}, {"klasse", "Klasse wählen"}, {"clans", "Clan-Kriege"}, {"melden [spieler]", "Spieler melden (mit Replay)"}, {"musik", "Lobby-Musik an/aus"},
                {"kosmetik", "Kosmetik-Shop"}, {"vote", "Map-Abstimmung"}, {"top [wins|kills|cookies|blocks]", "Bestenliste"}, {"start", "Runde sofort starten (VIP)"}};
        for (String[] e : l) s.sendMessage(Msg.mm("  <acc>/cookies " + e[0] + " <dim>– <mut>" + e[1]));
        if (s.hasPermission("cookies.admin")) s.sendMessage(Msg.mm("  <acc>/cookies bots <an|aus> <dim>– <mut>Bots serverweit an/aus"));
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
            for (String c : List.of("join", "leave", "zuschauen", "stats", "top", "start", "kosmetik", "ranked", "vote", "quests", "duell", "tutorial",
                    "clans", "melden", "musik", "replay", "holo", "editor", "bots", "battlepass", "titel", "prestige", "runden", "klasse", "bewerten", "forcemap", "pause", "setteam", "debug", "setlobby", "reload"))
                if (c.startsWith(pre)) out.add(c);
        } else if (args.length == 2 && args[0].equalsIgnoreCase("top")) {
            for (String k : Stats.KEYS) if (k.startsWith(args[1].toLowerCase(Locale.ROOT))) out.add(k);
        } else if (args.length == 2 && args[0].equalsIgnoreCase("editor")) {
            for (String k : List.of("neu", "bearbeiten", "verlassen", "liste", "entfernen")) if (k.startsWith(args[1].toLowerCase(Locale.ROOT))) out.add(k);
        } else if (args.length == 3 && args[0].equalsIgnoreCase("editor") && (args[1].equalsIgnoreCase("bearbeiten") || args[1].equalsIgnoreCase("entfernen"))) {
            out.addAll(plugin.editor().list());
        } else if (args.length == 2 && args[0].equalsIgnoreCase("holo")) {
            for (String k : List.of("add", "remove")) if (k.startsWith(args[1].toLowerCase(Locale.ROOT))) out.add(k);
        } else if (args.length == 3 && args[0].equalsIgnoreCase("holo")) {
            out.addAll(de.crafterteam.cookies.lobby.Holograms.TYPES);
        } else if (args.length == 2 && (args[0].equalsIgnoreCase("duell") || args[0].equalsIgnoreCase("melden"))) {
            for (Player p : Bukkit.getOnlinePlayers()) if (p.getName().toLowerCase(Locale.ROOT).startsWith(args[1].toLowerCase(Locale.ROOT))) out.add(p.getName());
        }
        return out;
    }
}
