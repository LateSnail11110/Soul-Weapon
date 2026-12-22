# LateWeapons (LateSMP – SoulWeapons) 1.0.0

Paper **26.3**, **Java 25**. SQLite ist in Paper enthalten, weitere Abhängigkeiten gibt es nicht.

## Installation
1. `LateWeapons-1.0.0.jar` nach `plugins/` kopieren.
2. Server neu starten (kein `/reload`).
3. `/souladmin altar` gibt dir den ersten Soul Altar.

## Selbst bauen
`mvn package` (Java 25, Internetzugang zum Paper-Repository). Alternativ das Projekt auf GitHub pushen,
der Workflow `.github/workflows/build.yml` baut die Jar.

## Befehle
| Befehl | Permission |
|---|---|
| `/soul`, `/soul stats`, `/soul top` | lateweapons.use |
| `/weapons`, `/weapons info <weapon>` | lateweapons.use |
| `/weapons give <player> <weapon>` | lateweapons.give |
| `/souladmin reload` | lateweapons.reload |
| `/souladmin give <player> <amount>` / `setlevel <player> <level>` / `altar` | lateweapons.admin |

## Spielprinzip
- **Altar:** craftbar (Werkbank: Amethyst, Seelenlaterne, Amethyst / Obsidian, Diamantblock, Obsidian / 3x Obsidian),
  platzieren, Rechtsklick. Dort: Waffen schmieden, wiederherstellen, verbessern, erwecken.
- **Waffen:** Rechtsklick = Fähigkeit. Erweckt: Schleichen + Rechtsklick = Ultimate.
- **Level 1–10:** ab 3 Zusatzpartikel, ab 5 größerer Radius, ab 7 neue Animation, ab 8 Aura,
  jedes Level etwas mehr Stärke und kürzere Cooldowns.
- **Seelengebunden:** je Spieler ein Exemplar pro Waffe. Fremde oder veraltete Kopien werden entfernt und
  können nicht angreifen. Verlorene Waffen stellt der Altar kostenlos wieder her. Handel ist nicht möglich.

## Bewusste Entscheidungen / Grenzen
- Waffen werden **am Altar** aus den konfigurierten Zutaten geschmiedet, nicht an der Werkbank.
- Kein Resourcepack: Das neue Aussehen beim Awakening besteht aus Name, Glanz und Partikeln.
- GUI-Titel, Texte und Icons sind konfigurierbar, die Slot-Positionen nicht.
- Anti-Farming: keine Belohnung für Spawner-/Ei-/Split-Mobs, Limit pro Chunk, PvP-Cooldown pro Opfer,
  IP-Sperre, Mindestspielzeit. Gegen abgesprochenes Farmen mit mehreren IPs hilft das nur begrenzt.
- Eine geänderte `plugin.yml`-Permission-Zuordnung (Kinder von admin) folgt nicht automatisch
  umbenannten Permission-Namen.

## Teststand (wichtig)
**Geprüft:** Kompilierung gegen den Quellcode der Paper-API (Zweig `ver/26.3`), Datenbank und
Level-Berechnung per `src/test/SmokeTest.java`, Namen von Materialien, Sounds und Partikeln in der Config.

**Nicht geprüft:** Das Plugin wurde noch auf keinem laufenden Server gestartet. Commands, GUIs, Altar,
Fähigkeiten, Awakening und Schutzmechanismen sind **im Spiel ungetestet**. Die Balance-Werte sind Startwerte.
Die mitgelieferte Jar wurde mit `javac` gebaut, `mvn package` selbst wurde nicht ausgeführt.

### Checkliste für den Testserver
1. Start ohne Fehler im Log; `/soul`, `/weapons`, `/weapons info frostbite`.
2. `/weapons give <du> <jede Waffe>`: Fähigkeit und Cooldown prüfen.
3. Altar platzieren, schmieden, verbessern (`/souladmin give`), ab Level 10 erwecken, Ultimate.
4. Relog und Neustart: Daten noch da?
5. Mit zweitem Spieler: PvP-Schaden, Schutzplugin-Gebiete, fremde Waffe aufheben, Tod.
