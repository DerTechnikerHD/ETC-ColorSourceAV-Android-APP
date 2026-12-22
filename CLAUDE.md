# CLAUDE.md

Android-App (Kotlin, Jetpack Compose) zur Steuerung der ETC ColorSource AV. Schwesterprojekt der Hardware-Fernbedienung [ETC-ColorSourceAV-Remote](https://github.com/DerTechnikerHD/ETC-ColorSourceAV-Remote): gleiche Konsolen-API, gleiche Farben und Bedeutungen.

- `Model.kt` JSON der Konsole. Kanalnummern sind hier schon 1-basiert.
- `Network.kt` HTTP, Suche und `LanTracker`. Anfragen laufen immer über das WLAN-`Network`: Bühnennetze haben oft kein Internet, sonst nähme Android das Mobilfunknetz.
- `RemoteViewModel.kt` Abfragen (Status 300 ms, Ansicht 150 ms, offline 3 s) und Befehle. `slide()` überspringt veraltete Reglerwerte. Ohne Verbindung werden Befehle verworfen, damit kein GO verspätet losgeht.
- `DemoConsole.kt` nachgestellte Konsole, für Demo-Modus und Tests.
- `App.kt`, `Screens.kt`, `Theme.kt` Oberfläche. Ab 600 dp Breite Navigation links und Regler rechts.

Playback-Fader sind nur Anzeige, die Konsole nimmt per HTTP keinen Wert an.
Bauen und Testen: siehe `README.md`. Java 17 liegt unter `~/.local/share/jdk-17` (`JAVA_HOME` setzen).
