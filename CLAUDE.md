# CLAUDE.md

Android-App (Kotlin, Jetpack Compose) zur Steuerung der ETC ColorSource AV. Schwesterprojekt der Hardware-Fernbedienung [ETC-ColorSourceAV-Remote](https://github.com/DerTechnikerHD/ETC-ColorSourceAV-Remote): gleiche Konsolen-API, gleiche Farben und Bedeutungen.

- `Model.kt` JSON der Konsole. Kanalnummern sind hier schon 1-basiert.
- `Network.kt` HTTP, Suche und `LanTracker`. Anfragen laufen immer über das WLAN-`Network`: Bühnennetze haben oft kein Internet, sonst nähme Android das Mobilfunknetz.
- `RemoteViewModel.kt` Abfragen (Status 300 ms, Ansicht 150 ms, offline 3 s) und Befehle. `slide()` überspringt veraltete Reglerwerte. Ohne Verbindung werden Befehle verworfen, damit kein GO verspätet losgeht.
- `ConnectionService.kt` hält die App minimiert am Leben (Hinweis mit „Trennen“). Im Hintergrund nur Status alle 2 s; nach 10 min ohne Antwort oder beim Wegwischen Schluss. Der Dienst muss starten, solange die App sichtbar ist.
- `Wheels.kt` Pan/Tilt-Räder. Breit: `AimScreen` mit einem Rad je Rand, die Navigation ist so lange weg (`aiming` in `App.kt`). Schritte je Umdrehung in `Speed`, noch nicht am echten Pult abgestimmt. Beide Achsen werden abwechselnd gesendet, sonst hungert Tilt aus.
- `Fixture.moves` ist geraten (ab 7 DMX-Kanälen), die Konsole meldet Pan/Tilt nicht.
- Texte stehen nur in `res/values` (Englisch, Standard) und `res/values-de`, nie im Code. Neue Texte immer in beiden. Ausnahme: Demo-Inhalte in `DemoConsole.kt`.
- `DemoConsole.kt` nachgestellte Konsole, für Demo-Modus und Tests.
- `App.kt`, `Screens.kt`, `Theme.kt` Oberfläche. Ab 600 dp Breite Navigation links und Regler rechts.

Playback-Fader sind nur Anzeige. Laut [ETC-Befehlsliste](https://www.etcconnect.com/webdocs/Controls/ColorSourceAV_onlinehelp/en/Content/CommandsOSC.html) ließen sie sich mit `cs/playback/N/level/0.0–1.0` setzen, das ist noch nicht eingebaut. `clearselection` hebt die Auswahl auf, `clearchannels` macht das Licht aus.
Bauen und Testen: siehe `README.md`. Java 17 liegt unter `~/.local/share/jdk-17` (`JAVA_HOME` setzen).
