# 🍪 Cookies – Team-Spielmodus für Paper 26.3

Inspiriert vom GommeHD-Modus **Cookies**, komplett neu programmiert – mit eigener, automatisch generierter Map.

## Ziel
Füllt den **Cube** neben eurer Basis (5×5×5) als Erste komplett mit Keksblöcken.

## So läuft eine Runde
1. **Goldblöcke** in der Mitte (und auf den kleinen Inseln) abbauen → **Kekse**. Gold wächst nach 20 s nach.
2. Kekse dem **Meister Bäcker** geben → der Lehrling **Krümel** setzt Block für Block in euren Cube (4 Kekse pro Block).
3. **Bankier:** Kekse aufs **Team-Konto** – dort sind sie sicher. Wer stirbt, verliert alle Kekse im Inventar (sie fallen auf den Boden) – gekaufte Items bleiben.
4. **Händler:** Blöcke, Waffen, Rüstung, Werkzeuge, Bogen, Spezial-Items und **Maschinen**.
5. **Maschinen** (Keks-Pflanze, Fabrik, Bohrer, Schrein) nahe der Basis aufstellen → bauen sich selbst auf und produzieren Kekse. Einsammeln: hinlaufen. **Gegner können sie ausrauben!** Manchmal gibt's Keksblöcke (Händler: 2 Kekse, abbauen: 1 Keks).
6. **Hexe:** Team-Upgrades in drei Gruppen – Bäcker (Baugeschwindigkeit, Rabatt), Allgemein (Schärfe, Schutz, Eile, Tempo, Regeneration), Wirtschaft (Maschinenöl, Goldgräber, Zinsen).
7. **Feinde können euren Cube abbauen** – die Prozentanzeige im Scoreboard und die Bossbar zeigen sofort, wenn was fehlt.
8. **Fortschritte** (Netherstern): Erster Biss, Goldrausch, Keksjäger, Fabrikant, Keksdieb, Saboteur … geben Extra-Kekse.

Nach 30 Minuten gewinnt der vollste Cube.

## Map
Automatisch generiert (pro Runde eine frische Welt):
- große **Keks-Insel** in der Mitte mit Gold-Plateau, Laternen und Schokostückchen
- kleine **Gold-Inseln** auf halbem Weg
- **Team-Inseln** im Kreis: Bäckerei-Fassade mit Markise in Teamfarbe und rauchendem Schornstein, 4 NPC-Podeste, Cube mit Glasrahmen, Platz für Maschinen
- Wartelobby hoch über der Mitte
- Themen: **Bäckerei**, **Zuckerland**, **Lebkuchendorf** · Varianten in `config.yml` (`maps`): 2–8 Teams à 1–8 Spieler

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
