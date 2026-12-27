# CLAUDE.md

Android-App (Kotlin, Jetpack Compose) zur Steuerung der ETC ColorSource AV. Schwesterprojekt der Hardware-Fernbedienung [ETC-ColorSourceAV-Remote](https://github.com/DerTechnikerHD/ETC-ColorSourceAV-Remote): gleiche Konsolen-API, gleiche Farben und Bedeutungen.

- `Model.kt` JSON der Konsole. Kanalnummern sind hier schon 1-basiert.
- `Network.kt` HTTP, Suche und `LanTracker`. Anfragen laufen immer über das WLAN-`Network`: Bühnennetze haben oft kein Internet, sonst nähme Android das Mobilfunknetz.
- `RemoteViewModel.kt` Abfragen (Status 300 ms, Ansicht 150 ms, offline 3 s) und Befehle. `slide()` überspringt veraltete Reglerwerte. Ohne Verbindung werden Befehle verworfen, damit kein GO verspätet losgeht.
- `ConnectionService.kt` hält die App minimiert am Leben (Hinweis mit „Trennen“). Im Hintergrund nur Status alle 2 s; nach 10 min ohne Antwort oder beim Wegwischen Schluss. Der Dienst muss starten, solange die App sichtbar ist.
- `Wheels.kt` Pan/Tilt-Räder. Breit: `AimScreen` mit einem Rad je Rand, die Navigation ist so lange weg (`aiming` in `App.kt`). Schritte je Umdrehung in `Speed`, noch nicht am echten Pult abgestimmt. Beide Achsen werden abwechselnd gesendet, sonst hungert Tilt aus.
- Bühnenplan: Die Plätze stehen in `cs/get/patch` unter `topo` (128 Felder, 8 Zeilen zu 16 Spalten, Kanal ab 0, -1 ist leer), nicht als `x`/`y` am Gerät. `x`/`y` ist nur Rückfall. Fehlt beides, ordnet `cells()` der Reihe nach. Noch nicht an echter Konsole erprobt.
- `Fixture.moves` ist geraten (ab 7 DMX-Kanälen), die Konsole meldet Pan/Tilt nicht.
- Texte stehen nur in `res/values` (Englisch, Standard) und `res/values-de`, nie im Code. Neue Texte immer in beiden. Ausnahme: Demo-Inhalte in `DemoConsole.kt`.
- `DemoConsole.kt` nachgestellte Konsole, für Demo-Modus und Tests.
- `App.kt`, `Screens.kt`, `Theme.kt` Oberfläche. Ab 600 dp Breite Navigation links und Regler rechts.

Playback-Pegel setzt `cs/playback/N/level/0.0–1.0` laut [ETC-Befehlsliste](https://www.etcconnect.com/webdocs/Controls/ColorSourceAV_onlinehelp/en/Content/CommandsOSC.html), über `slide()` mit eigenem Schlüssel je Playback. Noch nicht an echter Konsole erprobt. N ist dort „1–20 oder 1–40 je nach Modell“. Ob das die angezeigte Seite meint, steht dort nicht; die App nimmt es an, auch bei GO. Der Fader in `PlaybackRow` zieht relativ zum jetzigen Pegel und reagiert nicht auf Antippen, damit Scrollen und Danebengreifen kein Licht verstellen.

GO am Playback schickt `activate` und danach `execute`. Laut ETC-Hilfe zum [Playback Toy](https://www.etcconnect.com/webdocs/Controls/ColorSourceAV_onlinehelp/en/Content/ButtonPlaybackToy.html) startet das eine nur die Helligkeit, das andere nur Farbe, Position usw. Vorher ging nur `execute` raus, und ein Tester meldete, dass Playbacks am echten Pult nichts tun. Vermutlich war das der Grund, die neue Folge ist dort noch nicht erprobt.

`clearselection` hebt die Auswahl auf, `clearchannels` macht das Licht aus.
Bauen und Testen: siehe `README.md`. Java 17 liegt unter `~/.local/share/jdk-17` (`JAVA_HOME` setzen).
