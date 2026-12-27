# ETC ColorSource AV Remote (Android)

Android-Fernbedienung für die Lichtkonsole ETC ColorSource AV, für Handy und Tablet ab Android 8.

*The app is available in English and German and follows your phone’s language. It has barely been tested on a real console yet.*

![Pan und Tilt mit zwei Drehrädern, im Querformat und im Hochformat](docs/bilder/titel.png)

> **Kaum getestete Vorabversion.** Bisher hat nur ein Tester sie mit einer echten Konsole
> verbunden, sonst lief sie nur mit einer nachgestellten. Bitte nicht in einer Vorstellung einsetzen.

## Moving Heads mit beiden Daumen

Scheinwerfer antippen, „Position“ wählen und drehen: links Pan, rechts Tilt, beides
gleichzeitig. Im Querformat liegen die Räder an den Rändern, dazwischen lässt sich weiter
auswählen.

## Alles Wichtige in der Hand

| Kanäle | Farbe | Playbacks | Cues |
|:---:|:---:|:---:|:---:|
| <img src="docs/bilder/kanaele.png" width="200" alt="Kanäle auswählen und Helligkeit regeln"> | <img src="docs/bilder/farbe.png" width="200" alt="Farbton und Sättigung einstellen"> | <img src="docs/bilder/playbacks.png" width="200" alt="Playbacks starten"> | <img src="docs/bilder/cues.png" width="200" alt="Cue-Liste mit GO, Zurück und Pause"> |

- Kanäle und Bühnenplan antippen, dann Helligkeit, Farbe und Position regeln
- Pan und Tilt mit zwei Drehrädern, eins je Daumen; im Querformat liegen sie an den Rändern
- Hoch- und Querformat auf allen Seiten
- Cues mit GO, Zurück und Pause, Playbacks starten und per Fader regeln
- Blackout, Ton aus, Video aus, Medien-Pause
- Findet die Konsole selbst im WLAN
- Hält die Verbindung auch minimiert, bis man sie trennt oder die App schließt
- Deutsch und Englisch, automatisch nach der Sprache des Handys
- Demo-Modus zum Ausprobieren ohne Konsole
- Fehlerbericht zum Teilen, falls die Verbindung nicht klappt

Die Bilder zeigen den Demo-Modus.

## Installieren

App-Dateien (APK) stehen unter
[Releases](https://github.com/DerTechnikerHD/ETC-ColorSourceAV-Android-APP/releases), sobald eine
Version dort veröffentlicht ist. Ohne Konsole hilft „Demo ohne Konsole“ zum Ausprobieren.

Inoffizielles Projekt, nicht von ETC. Passend dazu gibt es eine
[Fernbedienung mit eigenem Display](https://github.com/DerTechnikerHD/ETC-ColorSourceAV-Remote).

## Klappt etwas nicht? / Problems?

Auf der Seite „Konsole“ ganz unten „Bericht teilen“ antippen und den Text als
[Issue](https://github.com/DerTechnikerHD/ETC-ColorSourceAV-Android-APP/issues) schicken. Er enthält
Netzadressen, das Handymodell und Namen aus der Show, also vorher kurz durchsehen. Läuft ein VPN,
hilft es oft, es auszuschalten.

*On the “Console” page, tap “Share report” at the bottom and post the text as an issue. It contains
network addresses, your phone model and names from the show, so please check it first. If a VPN is
on, try turning it off.*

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
