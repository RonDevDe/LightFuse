# Lizenzen und Fremdkomponenten

Stand: LightFuse 0.5.6, 7. Dezember 2026. Die ganze App steht unter **GPL-3.0-or-later** (`gpl-3.0.txt`).

## In der App enthalten

| Komponente | Version | Owner / Hersteller | Lizenz | Quellen |
|---|---|---|---|---|
| LightFuse-Code (`org.openbracket.app`, `org.openbracket.core`) | 0.5.6 | RonDevDe (Projekt LightFuse) | GPL-3.0-or-later | https://github.com/RonDevDe/LightFuse |
| Open Camera: `cameracontroller`, `preview`, `HDRProcessor`, `JavaImageFunctions`, `JavaImageProcessing` und Hilfsklassen (23 Dateien, 4 davon angepasst, siehe `NOTICE.md`) | 1.55 (Stand 28.11.2025) | Mark Harman und Mitwirkende | GPL-3.0-or-later | https://sourceforge.net/p/opencamera/code (verwendet: Spiegel https://github.com/druvx13/opencamera, Commit 1815ee7) |
| Übersetzungen aus Open Camera | 1.55 | Übersetzer von Open Camera | GPL-3.0-or-later | wie oben |
| AndroidX AppCompat, Legacy Support v4, ExifInterface und ihre Abhängigkeiten | 1.7.1 / 1.0.0 / 1.4.1 | Google LLC / Android Open Source Project | Apache-2.0 (`androidx_LICENSE-2.0.txt`) | https://android.googlesource.com/platform/frameworks/support |
| Kotlin-Standardbibliothek, kotlinx-coroutines (über AndroidX) | BOM 1.9.0 | JetBrains s.r.o. und Mitwirkende | Apache-2.0 | https://github.com/JetBrains/kotlin, https://github.com/Kotlin/kotlinx.coroutines |
| App-Symbol, Layouts, Texte | 0.5.6 | Projekt LightFuse | GPL-3.0-or-later | dieses Repository |

Grafiken und Töne von Open Camera sind seit 0.2.1 entfernt.

## Zur Laufzeit genutzt

| Dienst | Owner | Bedingung |
|---|---|---|
| OpenStreetMap-Kartenkacheln (nur wenn die Karte eingeschaltet ist) | OpenStreetMap Foundation / OpenStreetMap-Mitwirkende | Daten unter ODbL, Namensnennung „© OpenStreetMap-Mitwirkende“ (auf der Karte sichtbar), Tile Usage Policy der OSMF |

## Nachgebaute Verfahren (kein fremder Quelltext)

| Verfahren | Autoren | Veröffentlichung |
|---|---|---|
| Antwortkurve aus Belichtungsreihen | Debevec, Malik; Robertson, Borman, Stevenson | 1997; 1999 |
| Tonwertverfahren | Reinhard et al.; Drago et al.; Durand, Dorsey; Narkowicz (ACES-Näherung) | 2002–2005; 2016 |
| Demosaicing der RAW-Dateien | Malvar, He, Cutler (Microsoft Research) | 2004; US-Patent 7,502,505 |
| RAW-Farbumrechnung | Dave Coffin (dcraw) | Vorgehen, kein dcraw-Code |
| Kantenerhaltende Glättung | He, Sun, Tang (Guided Filter) | 2010 |
| Kachel-Ausrichtung, robuster Merge | Hasinoff et al. (HDR+) | 2016 |
| Belichtung nach Szene (Twilight) | Liba et al. (Night Sight) | 2019 |
| Reflexsuche | Dai et al. | CVPR 2023 |

## Nur zum Bauen und Testen (nicht in der App)

Gradle (Apache-2.0), Android Gradle Plugin 8.7.3 (Apache-2.0), Android SDK (Android SDK License), Eclipse Temurin 21 (GPL-2.0 mit Classpath Exception), JUnit 4.13.2 (EPL-1.0), Hamcrest 1.3 (BSD-3-Clause).

## Weitergabe

Wer LightFuse oder Teile davon weitergibt, muss den vollständigen Quellcode mitliefern oder anbieten, `gpl-3.0.txt` und die Hinweise in `NOTICE.md` beilegen, Änderungen kennzeichnen und abgeleitete Werke wieder unter GPL-3.0 stellen. Die Apache-2.0-Bibliotheken verlangen zusätzlich ihren Lizenztext (`androidx_LICENSE-2.0.txt`).
