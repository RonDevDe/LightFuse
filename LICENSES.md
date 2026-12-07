# Lizenzübersicht

Stand: Version 0.5.0

## In der App enthalten

| Baustein | Lizenz | Herkunft |
|---|---|---|
| LightFuse-Code | GPL-3.0-or-later | dieses Projekt |
| Kamerasteuerung und HDR-Verarbeitung aus Open Camera 1.55 | GPL-3.0-or-later | Mark Harman |
| AndroidX appcompat, legacy-support-v4, exifinterface und ihre Abhängigkeiten | Apache-2.0 | Google Maven, beim Bau geladen |
| Kotlin-Standardbibliothek (Abhängigkeit von AndroidX) | Apache-2.0 | Maven Central, beim Bau geladen |

Apache-2.0 ist mit GPLv3 vereinbar, das Gesamtwerk steht unter GPLv3.

Die Abhängigkeiten lassen sich beim Bauen prüfen: `./gradlew :app:dependencies --configuration releaseRuntimeClasspath`

## Nicht enthalten, nur zur Laufzeit genutzt

| Dienst | Bedingung |
|---|---|
| OpenStreetMap-Kartenkacheln | Daten © OpenStreetMap-Mitwirkende, ODbL. Die Quellenangabe steht sichtbar auf der Karte. Es gelten die Tile Usage Policy der OSM Foundation und deren Grenzen. Nur nach Einschalten durch die Nutzerin oder den Nutzer. |

## Nur zum Bauen

| Werkzeug | Lizenz |
|---|---|
| Gradle und Gradle Wrapper | Apache-2.0 |
| Android Gradle Plugin | Apache-2.0 |
| Eclipse Temurin 21 | GPLv2 mit Classpath Exception |
| Android-SDK-Werkzeuge | Lizenzbedingungen von Google, werden bei `--setup` bestätigt; nicht Teil der App |

## Aus Open Camera noch enthalten (Stand 0.2.1)

| Teil | Umfang | Lizenz |
|---|---|---|
| Kamerasteuerung `cameracontroller` | 8 Dateien, 12.859 Zeilen | GPL-3.0-or-later |
| Vorschau `preview` samt `camerasurface` | 9 Dateien, 10.911 Zeilen | GPL-3.0-or-later |
| HDR-Verarbeitung und Hilfsklassen | 6 Dateien, 7.617 Zeilen | GPL-3.0-or-later |
| Texte | rund 50 Einträge in 24 Sprachen | GPL-3.0-or-later |
| Grafiken, Töne, Layouts bis auf das Toast-Layout | entfernt | - |

Die früher mitgelieferten Icons standen teils unter CC BY 3.0 und CC BY-SA 3.0. Sie sind seit 0.2.1 entfernt.

## Bewusst nicht verwendet

- Almalence OpenCamera: nur Entwicklungs-SDK, vertrauliche Header und fertige Bibliotheken ohne Quellen.
- Daten und Bibliotheken mit noch ungeklärter Lizenz (HaldCLUT-Sammlung, BracketFlare, Newson-Körnung).
- Google Play Services, Firebase, Werbung, Statistik.
