# ETC ColorSource AV Remote (Android)

> **Ungetestete Vorabversion.** Die App lief noch nie an einer echten Konsole, nur mit
> einer nachgestellten. Bitte nicht in einer Vorstellung einsetzen.

Android-Fernbedienung für die Lichtkonsole ETC ColorSource AV, für Handy und Tablet ab Android 8.

- Kanäle und Bühnenplan antippen, dann Helligkeit, Farbe und Position regeln
- Pan und Tilt mit zwei Drehrädern, eins je Daumen; im Querformat liegen sie an den Rändern
- Hoch- und Querformat auf allen Seiten
- Cues mit GO, Zurück und Pause, Playbacks starten
- Blackout, Ton aus, Video aus, Medien-Pause
- Findet die Konsole selbst im WLAN
- Hält die Verbindung auch minimiert, bis man sie trennt oder die App schließt
- Demo-Modus zum Ausprobieren ohne Konsole

Inoffizielles Projekt, nicht von ETC. Passend dazu gibt es eine
[Fernbedienung mit eigenem Display](https://github.com/DerTechnikerHD/ETC-ColorSourceAV-Remote).

## Bauen

Benötigt Java 17 und das Android-SDK (Plattform 36), Pfad in `local.properties` (`sdk.dir=…`).

```bash
./gradlew :app:assembleRelease        # App-Datei: app/build/outputs/apk/release/
./gradlew :app:testDebugUnitTest      # Tests mit nachgestellter Konsole
./gradlew -Dshots=/tmp/shots :app:testDebugUnitTest   # dazu Bilder aller Seiten
```

Mit eigenem Signaturschlüssel: `-PsigningFile=/pfad/keystore.properties` anhängen
(Einträge `storeFile`, `storePassword`, `keyAlias`).

## Lizenz

MIT, siehe `LICENSE`. Die Schrift Montserrat steht unter der SIL Open Font License, siehe `licenses/`.
