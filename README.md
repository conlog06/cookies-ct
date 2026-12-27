# 🍪 Cookies – Team-Spielmodus für Paper 26.3

Inspiriert vom GommeHD-Modus **Cookies**, komplett neu programmiert – mit eigener, automatisch generierter Map.

## Ziel
Füllt den **Cube** neben eurer Basis (5×5×5) als Erste komplett mit Keksblöcken.

## So läuft eine Runde
1. In der **Mitte** (große Quelle alle 3 s), am Ring und auf den **Gold-Lichtungen** fallen **Kekse von selbst** – hinlaufen und einsammeln.
2. Kekse dem **Meister Bäcker** geben → der Lehrling **Krümel** setzt Block für Block in euren Cube (4 Kekse pro Block).
3. **Bankier:** Kekse aufs **Team-Konto** – dort sind sie sicher. Wer stirbt, verliert alle Kekse im Inventar (sie fallen auf den Boden) – gekaufte Items bleiben.
4. **Händler:** Blöcke, Waffen, Rüstung, Werkzeuge, Bogen, Spezial-Items und **Maschinen**.
5. **Maschinen** (Keks-Pflanze, Fabrik, Bohrer, Schrein) nahe der Basis aufstellen → bauen sich selbst auf und produzieren Kekse. Einsammeln: hinlaufen. **Gegner können sie ausrauben!** Manchmal gibt's Keksblöcke (Händler: 2 Kekse, abbauen: 1 Keks).
6. **Hexe:** Team-Upgrades in drei Gruppen – Bäcker (Baugeschwindigkeit, Rabatt), Allgemein (Schärfe, Schutz, Eile, Tempo, Regeneration), Wirtschaft (Maschinenöl, Keks-Magnet, Zinsen).
7. **Feinde können euren Cube abbauen** – die Prozentanzeige im Scoreboard und die Bossbar zeigen sofort, wenn was fehlt.
8. **Fortschritte** (Netherstern): Erster Biss, Goldrausch, Keksjäger, Fabrikant, Keksdieb, Saboteur … geben Extra-Kekse.

Nach 30 Minuten gewinnt der vollste Cube.

## Map
Pro Runde eine frisch generierte **Landschaft** (kein Himmel, kein Void):
- sanfte Hügel, Hügelkette als Rand, Teiche, Bäume, Blumen – **Weltgrenze** außen
- **Wege** von jeder Basis zur Mitte, **Gold-Lichtungen** auf halbem Weg, **Golderz** in den Randhügeln
- große **Keks-Plaza** in der Mitte mit Gold-Plateau
- **Team-Basen**: Bäckerei-Fassade mit Markise & Schornstein, 4 NPCs, Cube mit Glasrahmen, Platz für Maschinen
- Landschaften: **Sommerwiese**, **Kirschblütental**, **Lebkuchendorf** (Schnee) · Varianten in `maps`
- Die Map wird asynchron generiert – kein Lag für laufende Runden.

## Neu in 1.5.2 – Bugfixes & Performance
**Behoben**
- **Keks-Duell** startete nie: Der letzte freie Platz einer Runde wurde immer zum Zuschauer.
- **Bots** liefen im Kreis oder über Mauern und kamen manchmal nicht wieder.
- **Gewitter-Event** hatte kein Unwetter, die Keks-Kiste konnte Kekse verschlucken, der Meteor traf eigene Maps falsch.
- **Keks-Königreich:** Zeitablauf, Platzierung und Scoreboard rechnen jetzt mit Punkten statt Cube-Blöcken.
- **Abstimmung:** keine Map mehr, auf die nicht alle passen; nach Abbruch oder leerer Lobby beginnt sie neu.
- **Lobbys** laufen nach der Runde nicht mehr über; volle Lobbys lassen sich nicht mehr per Menü betreten.
- **Niederlagen:** Unentschieden und Tutorial zählen nicht mehr als Niederlage.
- **Hängende Runden:** Kommt der Duell-Gegner nicht oder schlägt der Map-Bau fehl, bleibt niemand mehr stecken.
- **Rejoin:** Der zweite Verbindungsabbruch bekommt wieder die volle Zeit.
- Netherstern per Zahlentaste verschiebbar, Flugtempo nach dem Zuschauen, schnelle Maschinen verloren Kekse, Enderperlen galten als Tempo-Cheat, gleiche Replay-IDs.
- Ältere Configs bekommen fehlende Spielmodi (Rush, Königreich) einmalig in die Map-Liste.
- MySQL-Zugangsdaten vom Turnier-Plugin landen nicht mehr in der eigenen `config.yml`.

**Schneller**
- Scoreboard, Bossbars, Cube- und Maschinen-Anzeigen senden nur noch Änderungen; Bestenlisten werden höchstens alle 10 s sortiert.
- Wartelobbys entstehen nacheinander statt gleichzeitig; Sicht- und Simulationsweite einstellbar (`performance`).
- Statistiken werden im Hintergrund und ohne halbe Dateien gespeichert; eine beschädigte `stats.yml` wird gesichert.
- Die Webseite lädt Daten nur bei Aufruf; alte Replays werden nach 14 Tagen gelöscht (`report.keep-days`).

## Neu in 1.5.0
1. **Map-Events:** *Keks-Kiste* (landet am Fallschirm, wer sie zuerst öffnet, räumt ab) und *Gewitter* (Blitze legen Maschinen 20 s lahm).
2. **Klassen** (Lobby-Slot 4, `/cookies klasse`): Sammler (Keks-Magnet), Dieb (+50 % klauen, Alarm später), Baumeister (Gratis-Wolle), Wächter (Diebe bekommen nur die Hälfte, Resistenz an der Basis).
3. **Basis-Verteidigung** beim Händler: Keks-Turm (Schneebälle mit Verlangsamung) und Keks-Golem (verprügelt Eindringlinge).
4. **Modus Keks-Königreich** (`mode: koenig`): allein in der Mitte stehen = Punkte, Cube-Blöcke geben Bonuspunkte.
5. **Ping-Rad** auf Taste **F**: Angriff / Hilfe / Kekse / Verteidigen als Marker nur fürs Team.
6. **Battlepass** pro Saison: 30 Stufen, kostenloser und Premium-Pfad (`cookies.battlepass.premium`), exklusive Kosmetik.
7. **Titel** (`/cookies titel`): z. B. Meisterdieb, Krümelmonster-Jäger, Keks-König – vor dem Namen in Tab & Chat.
8. **Haustiere** als Kosmetik (Katze, Hase, Küken, Axolotl, Biene, Fuchs).
9. **Prestige** ab Level 50 (`/cookies prestige`): Level zurück, Symbol ✦ + Coins.
10. **Wochenend-Modus:** Sa/So doppelte Coins, 1,5× XP, öfter Rush-Maps.
11. **Map-Bewertung** nach jeder Runde (1–5 Sterne), gut bewertete Maps kommen öfter.
12. **Discord-Webhook** (`discord.webhook-url`): Runden, Saison-Sieger, Reports, Anti-Cheat-Verdacht.
13. **Statistik-Webseite** auf Port 8167: Bestenlisten, Spielerprofile, `/api/top/<wert>`.
14. **Mehrere Runden gleichzeitig** (`lobbies.count`, Standard 2), Wechsel über `/cookies runden` oder das Menü.
15. **Bot-Stärke** leicht/mittel/schwer in der Abstimmung, Bots weichen Hindernissen besser aus.
16. **Anti-Cheat light:** Hintergrund-Auswertung (Reichweite, Klicks, Tempo, Schweben) meldet Verdacht mit Replay ans Team.

## 1.4.6
- **Eigene Bot-Skins aus PNG:** `bots.skins` nimmt jetzt auch `datei.png:Name` (Datei in `plugins/Cookies/skins/`). Das Plugin lässt die Datei einmalig über MineSkin signieren und speichert das Ergebnis in `skins/cache.yml`. Admin_Dummi nutzt jetzt seinen eigenen Skin (`admin_dummi.png`).

## 1.4.5
- **Bot-Skins:** `bots.skins` – Bots tragen die Skins von JoelDerSchmale, SujucDerBreite und FireRaizer (als „Admin_Dummi“). Format `Account` oder `Account:Anzeigename`. Mit Skin nur Hose & Schuhe in Teamfarbe, damit man den Skin sieht.

## 1.4.4
- **Lobby-Hotbar aufgeräumt:** Slot 1–3 = diese Runde (Team, Start-Kit, Map-Abstimmung), Slot 5 = Netherstern-Menü mit allem anderen (Statistiken & Rang, Quests, Kosmetik, Clan-Kriege, Keks-Duell, Tutorial, Regeln, Musik), Slot 7 = Tutorial (nur für neue Spieler), Slot 9 = Verlassen.

## 1.4.3
- **Krümelmonster leichter:** 60 Leben + 15 pro Spieler, 1 Herz pro Schlag alle 2 s, langsamer, Stampfer nur alle 18 s mit längerer Vorwarnung und weniger Rückstoß, heilt sich nur 1/s. Neue Config-Schlüssel (`boss.hp-base`, `hit-damage` …), alte Werte werden ignoriert.

## 1.4.2
- **Bots optional:** In der Map-Abstimmung stimmen die Spieler „Mit Bots / Ohne Bots“ ab (Mehrheit entscheidet, Gleichstand = `bots.default`). Admins schalten Bots mit `/cookies bots <an|aus>` serverweit ab. Wird „ohne Bots“ gewählt, bricht ein Bot-Countdown ab und es wird auf echte Spieler gewartet.

## 1.4.1
- **Krümelmonster überarbeitet:** eigene Steuerung statt Vanilla-KI – bleibt in der Arena um die Mitte (`boss.arena-radius`), jagt nur Spieler darin, ignoriert NPCs. Deutlich schwächer: 2 Herzen pro Schlag, Leben skaliert mit der Spielerzahl, angekündigter Stampfer statt Dauer-Rammen. Heilt sich, wenn niemand kämpft. Im Duell und Tutorial kein Boss.

## Neu in 1.4.0
1. **Bots**: Sind nach `bots.wait-seconds` (45 s) zu wenige Spieler da, startet die Runde trotzdem – Bots füllen die leeren Teams. Sie sammeln Kekse, bringen sie zum Bäcker, kämpfen und greifen gegnerische Cubes an. Bot-Runden zählen nicht fürs Ranked.
2. **Keks-Duell 1 gegen 1**: `/cookies duell` (Warteschlange) oder `/cookies duell <Spieler>` (Herausforderung mit Klick zum Annehmen). Eigene Duell-Elo, 10 Minuten, eigene kleine Runde.
3. **Quests**: 3 Tages- und 2 Wochenquests pro Spieler (Buch in der Lobby, `/cookies quests`) – Coins + XP sofort beim Abschluss.
4. **Clan-Kriege**: Clans aus dem BungeeSystem. Bestehen zwei Teams komplett aus verschiedenen Clans, ist es ein Clan-Krieg mit Clan-Elo und Rangliste (`/cookies clans`). Clan-Mitglieder landen automatisch zusammen. Braucht `lobbysystem.mysql`.
5. **Bestenlisten-Hologramme**: `/cookies holo add <wins|kills|cookies|blocks|elo|duel|clans|cycle>` an der eigenen Position, `/cookies holo remove`. Aktualisieren sich live; in jeder Wartelobby steht zusätzlich eine wechselnde Top 10.
6. **Tutorial**: Geführte Proberunde gegen einen passiven Bot – Kekse sammeln, Bäcker, Bankier, Maschine, Hexe, Angriff. Ein Partikel-Pfad zeigt das Ziel. Neue Spieler bekommen den Hinweis automatisch, einmalig `tutorial.reward-coins`.
7. **Map-Editor** (`cookies.editor`):
   - `/cookies editor neu <Name> [Teams] [Größe] [Thema]` öffnet eine leere Welt im Kreativmodus (WorldEdit geht auch).
   - Werkzeuge in der Hotbar: Team wählen, Spawn, Cube (5×5×5), NPCs, Lehrling, Keks-Quellen (Mitte/Ring/Lichtung), Wartelobby.
   - Buch = was fehlt noch, Smaragd = speichern → die Map ist sofort in der Abstimmung.
   - Weiterbauen: `/cookies editor bearbeiten <Name>`, aus der Rotation: `/cookies editor entfernen <Name>`.
8. **Eigene Sounds & Lobby-Musik** im Resourcepack: Knuspern beim Aufsammeln, Glöckchen beim Bäcker, Plopp beim Cube, Alarm beim Klauen, Fanfare, Countdown, 34 s Chiptune in der Wartelobby (`/cookies musik` = aus). Ohne Pack gibt es die Vanilla-Sounds.
9. **Melden mit Replay**: Netherstern → „Spieler melden“ oder `/cookies melden [Spieler]`. Die letzten 60 s des Spielers (Bewegung, Blick, Treffer) werden gespeichert und ausgewertet (Reichweite, Treffer/s, Tempo, Luftzeit, Blick-Sprünge). Der Report geht an das BungeeSystem (`/report`), Teammitglieder (`cookies.report.notify`) bekommen einen Klick-Link: `/cookies replay <id>` zeigt den Spieler als Geist.

## Neu in 1.3.0 (1.3.1)
1. **Map-Abstimmung** in der Lobby: Landschaft, Teamgröße und Modus wählen – die Map wird erst danach generiert (`voting.end-at`).
2. **Kosmetik-Shop** (Smaragd / `/cookies kosmetik`): 5 Kill-Effekte, 5 Spuren, 4 Siegestänze – bezahlt mit Coins (mit `lobbysystem.mysql` das gemeinsame Lobby-Guthaben, sonst eigene Cookies-Coins).
3. **Party-Teams**: Mitglieder einer BungeeSystem-Party landen im selben Team (`lobbysystem.mysql` nötig).
4. **Ranked & Saisons**: Elo (Start 1000), Ränge Bronze → Champion, monatliche Saison mit Coin-Belohnung & weichem Reset, Saison-Top-10 (`/cookies ranked`).
5. **Keks-Rush**: Varianten mit `mode: rush` – 15 Min., Cube-Block 2 Kekse, Quellen/Maschinen/Events/Boss doppelt so schnell.
6. **Neue Items & Maschine**: Brücken-Ei, Rettungsplattform, Spion-Fernrohr, Keks-Bombe; neue Maschine **Keks-Ofen** (40 Kekse).
7. **Sieg-Replay**: Kamerafahrt um den Sieger-Cube, der sich im Zeitraffer füllt.
8. **Admin-Tools**: `/cookies forcemap <Variante>`, `pause`, `setteam <Spieler> <Team>`, `debug`.
9. **Eigenes Resourcepack**: Keks- und Keksblock-Texturen, Icons für Maschinen & Spezial-Items. Ausgeliefert über einen eingebauten Webserver – **`resource-pack.host.public-address`** (IP/Domain) setzen und Port **8166** freigeben. Quelle: `tools/build_pack.py` → `resourcepack/`.

## 1.2.1
- **Keks-Quellen statt Abbauen:** In der Mitte und auf den Lichtungen fallen Kekse von selbst (`spawners`). Upgrade „Goldgräber“ → **Keks-Magnet**, Event „Goldrausch“ → **Keksregen** (Quellen doppelt so schnell).

## Neu in 1.2.0 – LobbySystem-Integration
Läuft auf dem Cookies-Server zusätzlich das **LobbySystem** (Modus `game`, gleiche MySQL-Datenbank), meldet Cookies automatisch:
- **Status** (Wartet / Läuft) → Navigator, Lobby-Auswahl & Cookies-NPC in der Lobby
- **Stats** (Siege, Kills, Tode, Runden) → Lobby-Profil, Bestenlisten (`/setleaderboard cookies_wins`), Wochen-Challenges
- **Level** im Lobby-Profil, **Lobby-XP** (`xp-factor`) und **Coins** pro Runde/Sieg/Kill
Einstellbar unter `lobbysystem:` in der `config.yml`. Ohne LobbySystem ändert sich nichts.

## Neu in 1.1.0
1. **Landschafts-Maps** statt Himmelsinseln (s. oben).
2. **Zuschauermodus**: unsichtbar fliegen, Teleporter zu Spielern, Basen/Cubes ansehen, Flug-Tempo, „Nächste Runde“, eigener Zuschauer-Chat.
3. **Start-Kits** in der Lobby: Baumeister, Krieger, Goldgräber, Händler, Läufer.
4. **Zufalls-Events** alle 4 Min.: Goldrausch, Keks-Meteor, Zuckerrausch, Doppelschicht, Offene Backstube.
5. **Krümelmonster**: Boss in der Mitte ab Minute 8 – Beute 64 Kekse + Stärke fürs Team.
6. **Basis-Fallen** (Alarm, Teigfalle, Puderzucker-Wolke, Keks-Katapult) & **Zuckerguss-Schild** (Cube 60 s unzerstörbar) bei der Hexe.
7. **Maschinen-Ausbau**: Rechtsklick auf eigene Maschine → Stufe 2/3 (+50 % je Stufe).
8. **Team-Chat**: im Spiel nur fürs Team, `@` oder `!` vorne = an alle.
9. **Rejoin**: 90 s nach Verbindungsabbruch zurück ins Team, mit Inventar (Kekse fallen trotzdem).
10. **Kopfgeld & Comeback**: Führendes Team leuchtet, Kills an ihm geben Extra-Kekse; weit zurückliegende Teams bekommen Kekse aufs Konto.
11. **Level-System** (XP aus Runden, Siegen, Kills, Cube-Blöcken; Level im Tab & Chat) + **Statistik-GUI**.
12. **Team-Kompass & Ping**: zeigt auf den nächsten Gegner, Rechtsklick markiert den Blickpunkt fürs Team.

## Befehle
| Befehl | |
|---|---|
| `/cookies join` · `/cookies leave` · `/cookies zuschauen` | Runde |
| `/cookies stats [spieler]` · `/cookies top [wins\|kills\|cookies\|blocks\|gold]` | Statistiken |
| `/cookies start` | sofort starten (`cookies.start`) |
| `/cookies setlobby` · `/cookies reload` | Admin (`cookies.admin`) |

Kurzbefehle ohne `/cookies`: `/join`, `/leave`, `/zuschauen`, `/start` (`shortcuts`). Aliase: `/keks`, `/ck`.

## Netzwerk
Standard: eigener Spielmodus-Server, Spieler landen direkt in der Lobby (`auto-join`). Optional `lobby-server` für BungeeCord/Velocity.
