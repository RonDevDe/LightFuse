# Installation und Test LightFuse HDR Camera 0.5.2

Stand: 8. November 2026. Voraussetzung am Handy: Android 10 oder neuer.

0.5.2 installiert sich als Update über 0.5.x und 0.4.0 (gleiche ID `org.lightfuse.camera`, gleicher Schlüssel, versionCode 9).

**Neu in 0.5.2:**
- Foto: Zoom mit zwei Fingern, Doppeltipp 3×; Knöpfe unten etwa 60 % so groß; Tabs Allgemein, Metadaten, Bildqualität (Histogramm, Schärfe in 9 Feldern, Kontrast, Tonumfang, Körnung) und Bildvergleich (zweites Bild aus der Serie oder einem Ordner, „Gleiche Bildposition“ zoomt beide gemeinsam).
- Nacht: Ziel sind wieder die Startpunkte, aber nur die Bildpunkte zählen, kein Lagesensor mehr. Grün bis 1,5 Pixel Abstand (vorher 0,75), dazu muss das Bild ruhig sein. Phase 1 dauert 2,4 s statt 3,6 s, jedes Bild wartet höchstens 2 s statt 4 s, Freigabe nach 0,12 s statt 0,55 s Ruhe.
- Nacht: Verschiebung und Ruhe jedes Bildes werden als Koordinaten gespeichert; der Merger richtet die Bilder ab dieser Verschiebung aus (Schalter „Mit Nachtpunkten ausrichten“).
- Nacht bei Tageslicht: Hinweis beim Auslösen, zusammengeführt wird dann aus den JPEGs statt aus RAW.
- RAW: Farbinterpolation nach Malvar-He-Cutler, Farbe, Kontrast und Nachschärfung wie im Kamera-JPEG.
- HDR: Die Tonkurve der Kamera wird aus der Serie gelernt; die Stufen stimmen jetzt (−3/−1,5/0/+1,5/+3 EV statt −2/−1,5/0/+2/+3,5). Ausrichtung auf Bruchteile eines Pixels.
- HDR-Standard bei neuen Einstellungen: Klar 70 % mit Helligkeitsausgleich, näher an Pixel HDR+. Gespeicherte Einstellungen bleiben; zum Ausprobieren im Zahnrad „Klar“ wählen.

**Neu in 0.5.1:** Absturz beim Öffnen des Nachtmodus behoben (Punkte wurden ersetzt, während noch mit den alten gerechnet wurde). Die Kreise zeigen jetzt die gemeinsame Bewegung aller verlässlichen Punkte, geglättet über mehrere Analysen; ein einzelner Punkt, der anders läuft, wird grau und ersetzt. Ist das Handy laut Lagesensor ruhig, gilt ein einzelner zweifelhafter Punkt nicht als Wackeln. Die Vergrößerung der Bewegung ist kleiner (2× statt 3×).

## Bauen

```bash
unzip LightFuse-0.5.2-source.zip
cd lightfuse-0.5.2
./scripts/android/build-apk.sh --test
./scripts/android/build-apk.sh
```

Die vorhandene Einrichtung wird weiterverwendet. Auf einem neuen Rechner zuerst:

```bash
sudo dnf install curl unzip python3
./scripts/android/build-apk.sh --setup
```

Ergebnis: `~/lightfuse-out/LightFuse-0.5.2.apk`. Die Version liest das Skript aus `app/build.gradle`, `--version` zeigt sie an. `--test` gibt jetzt auch die Zeile `Tests run: …` aus.

### Bauen, prüfen und abliefern in einem Lauf

Neu im Paket ist `scripts/android/build-and-deliver.sh`. Es nimmt die Version aus `app/build.gradle` und prüft genau die eben gebaute APK. Passen versionName oder versionCode nicht, bricht es ab, bevor etwas kopiert oder versandt wird.

```bash
./scripts/android/build-and-deliver.sh
# Ziel und Telegram nach Bedarf:
LF_DELIVER_DIR=~/Downloads/_LightFuseHDR/V0-5-2 TG_NOTIFY=~/bin/tg_notify.sh ./scripts/android/build-and-deliver.sh
```

Stufen: check, apk-build, unit-tests, dependencies, apk-verify, deliver, telegram-apk. Protokolle liegen in `build-run/logs`. Ohne `tg_notify.sh` wird Telegram übersprungen. Hast du dein eigenes Skript behalten, ersetze dort die feste Zeile `apk=…/LightFuse-0.4.0.apk` durch `apk="$HOME/lightfuse-out/LightFuse-$(./scripts/android/build-apk.sh --version).apk"`.

## Aufs Handy

**Datei kopieren:** APK aufs Handy kopieren und im Dateimanager antippen.

**Per USB:**

```bash
./scripts/android/build-apk.sh --install
```

## Entfernen

```bash
adb uninstall org.lightfuse.camera
adb uninstall org.openbracket.camera   # alte Installation, löscht dort Tags und Favoriten
rm -rf ~/.openbracket-tools ~/lightfuse-out
rm -rf ~/.openbracket-android     # Signierschlüssel, nur ohne weitere Updates löschen
rm -rf ~/Android/Sdk ~/.gradle    # nur, wenn du keine anderen Android-Apps mehr baust
```

Fotos liegen in `DCIM/LightFuse`, Originale im Unterordner `Originale`. Ältere Fotos bleiben in `DCIM/OpenBracket`. Tags, Favoriten und Ortsnamen werden mit der App gelöscht.

## Testliste für 0.5.0

Bitte zum Vergleich jeweils dasselbe Motiv mit der Pixel-Kamera (GCam), Open Camera, LightFuse Foto, LightFuse HDR und LightFuse Nacht aufnehmen, bei Nacht mit „Einzelbilder behalten“ an.

| Nr. | Prüfen | Erwartet |
|---|---|---|
| 1 | Modus Foto, irgendwo ins Bild tippen | Weißer Kreis an der Stelle, grün wenn scharf, rot wenn nicht; ohne Tippen kleiner Kreis in der Mitte, wenn die Kamera nachstellt |
| 2 | Foto, zweimal schnell tippen | Fokus wieder automatisch in der Mitte |
| 3 | Filter wählen, neues Foto | Stärke startet bei 70 %, nicht 100 % |
| 4 | Zahnrad, Tonverfahren Detail, Schatten oder Klar | Schieber „Stärke Tonverfahren“ mit 70 %; bei 0 % wie Natürlich |
| 5 | Zahnrad | Schalter „Rauschminderung im Dunkeln“, standardmäßig an |
| 6 | Fertiges HDR-Bild, Bilddetails am PC (z. B. `exiftool -ImageDescription`) | „LightFuse 0.5.0 HDR · n Bilder · Stufen … EV · Ton …“ |
| 7 | Nacht, Sucher, Handy aufgelegt | Bis zu 5 Punkte auf Lampen, Lichtpunkten oder Ecken; sie bleiben ruhig und grün, kein Absturz |
| 7a | Nacht, Handy langsam schwenken | Alle Punkte bewegen sich gemeinsam in dieselbe Richtung; ein abweichender Punkt wird grau und nach kurzer Zeit ersetzt |
| 8 | Nacht, Auslöser | Phase 1 etwa 3,6 s: „Ruhig halten · Belichtungen prüfen“, der Sucher wird dunkel, hell, normal; Kreis mit Punkt in der Mitte |
| 9 | Nacht, Phase 2 | Sucher läuft weiter und wechselt die Helligkeit je Stufe; Zeitleiste „Bild 4 von 15 · −1 EV“ |
| 10 | Phase 2, Handy bewegen | Punkte und Punkt im Kreis werden gelb oder rot, die Aufnahme wartet; nach höchstens 4 s je Bild geht es trotzdem weiter |
| 11 | Nach der Serie | Serienprüfung mit „Automatik vergleicht …“, dann Zeile „Automatik: Tonverfahren · Bilder · +x EV · Formen x % gleich“ |
| 12 | Serienprüfung Nacht | Einzelbilder aufgehellt angezeigt, Beschriftung „Stufe 2 von 5“, „Bewegung 0,4 px“ |
| 13 | Nacht mit RAW (Standard an) | Ordner Originale enthält 15 DNG; Ergebnis aus den DNG |
| 14 | Sehr dunkler Wald, Nacht gegen 0.4.0 | Keine bunten Flecken mehr in den Schatten, Filmisch und Nacht nicht mehr schwarz |
| 15 | Einstellungen, Nachtmodus | Belichtungsstufen 3/5/7, Bilder pro Stufe 1–5, RAW bei Nachtserien, Automatische Wahl |
| 16 | Galerie, Kopfleiste | Galerie-Name, Ordnersymbol, Sortieren, Karte, ⋮ – alles lesbar |
| 17 | Ordnersymbol | Liste LightFuse, DCIM, Pictures, Alle |
| 18 | ⋮ | Auswählen, Alle Ordner, Originale zeigen, Eigenschaften |
| 19 | ⋮ › Auswählen, mehrere Fotos antippen | Häkchen, Leiste mit Anzahl, HDR, Löschen, Verschieben, Umbenennen, Alle, Eigenschaften |
| 20 | Mehrere verschieben nach Pictures oder neuem Ordner | Fotos dort, Android fragt bei fremden Fotos einmal |
| 21 | Mehrere umbenennen | Name mit _01, _02 … in angezeigter Reihenfolge |
| 22 | Eigenschaften | Ort, Anzahl, HDR/Filter/RAW, mit Ort, Größe, Zeitraum |
| 23 | Foto öffnen, links und rechts wischen, auch über dem Text darunter | Nächstes und vorheriges Foto; am Ende Hinweis „Letztes Foto“ |
| 24 | Foto, zwei Finger auseinander, Doppeltipp | Zoom bis 12×, Doppeltipp 3× und zurück; gezoomt wechselt Wischen nicht das Foto |
| 25 | Foto, Tab Metadaten | Alle EXIF-Felder, bei LightFuse-Bildern mit Bildbeschreibung |
| 26 | Foto, Tab Bildqualität | Histogramm mit RGB, rote Marken bei Abschnitt, 9 Schärfefelder, Werte darunter |
| 27 | HDR-Foto, Tab Bildvergleich › Originale der Serie, ein Einzelbild antippen | Zweites Bild darunter; mit „Gleiche Bildposition“ zoomen und verschieben beide gleich |
| 28 | Bildvergleich › Ordner wählen, z. B. Pixel-Kamera-Foto | Vergleich mit einem Bild einer anderen App |
| 29 | Nacht, Phase 2, Handy leicht verschieben und zurück | Punkte gelb/rot, nach Rückkehr in den Kreis sofort grün und Auslösen |
| 30 | Nacht am Tag | Hinweis „Hell genug …“, Ergebnis aus JPEG |
| 31 | HDR 5×2 gleiche Szene wie am 8.11. | Bildbeschreibung „Stufen -3 / -1.5 / 0 / +1.5 / +3 EV“, Ecken schärfer |

**Bitte messen:** Dauer der Nachtserie 5×3 mit und ohne RAW bis zur Serienprüfung, Dauer der Automatik und des fertigen Bildes.

**Bei Fehlern bitte schicken:** Nummer aus der Liste, Bildschirmfoto und bei Bau-Fehlern die Protokolle aus `build-run/logs`.

## Grenzen dieser Version

- Die neuen Teile sind nicht mit Gradle gebaut und liefen auf keinem Gerät. Geprüft sind die Kompilierung gegen Android 15 mit selbst geschriebenem AndroidX-Ersatz, 55 Unit-Tests und simulierte Nachtserien aus dem Waldbild.
- Nacht: Die Freigabe pro Bild nutzt die langsame Serienaufnahme der Kamera. Während einer langen Belichtung steht der Sucher für diese Zeit still. Der Vergleich der Punkte über verschiedene Belichtungen ist auf echten Geräten noch nicht erprobt; ohne erkennbare Punkte gilt der Lagesensor.
- Die Automatik bewertet auf kleinen Vorschauen. Sie wählt aus den vorhandenen Bildern und Tonverfahren, sie erfindet nichts dazu. Ihre Gewichtung ist ein erster Stand und braucht deine Vergleichsbilder.
- RAW bei Nachtserien bis 21 Bilder. Die DNG bleiben bis zum Ende der Serie im Speicher.
- Die Oberfläche bleibt hochkant, Symbole drehen sich im Querformat nicht mit.
- RAW-Merge: einfache Farbentwicklung (bilinear), ohne Rauschminderung und ohne Objektivkorrektur außer den Objektivschatten. Die Vorschau der Serienprüfung kommt weiter aus den JPEGs.
- Beide Merger richten Bilder nur durch Verschieben aus, Drehung bleibt sichtbar. Bei Geisterbildern bleibt an Stellen, die im hellen Bild ausgefressen sind, das Bild dort etwas dunkler.
- Der eigene Merger braucht freien Speicherplatz: etwa 200 MB bei 12,5 MP als temporäre Datei, sie wird danach gelöscht.
- Das Pixel 10 Pro meldet Ultra High Resolution nicht. Über 12,5 MP gibt es dort nicht.
- Die Messzonen nutzen das Sucherbild. Bei stark überstrahlten Stellen ist die Belichtung eine Schätzung.
- Sehr große Auflösungen werden beim Merge verkleinert, wenn der freie Speicher nicht reicht.
- Automatische Zonen werten nur das Sucherbild aus, nicht Motive wie Gesichter.
- Nachtmodus: Ausrichtung nur durch Verschieben, keine Drehung. Die Länge der Einzelbelichtung begrenzt das Handy.
- Lichter beruhigen hilft gegen Schein und ausgefressene Sterne, nicht gegen Lichtstrahlen, die in der Optik entstehen. Lichtbalken und Schleier werden nicht entfernt.
- Reflexpunkte werden nur erkannt, wenn sich das Handy zwischen den Bildern etwas bewegt hat. Optische Mitte = Bildmitte.
- Filter sind Farbmatrizen, außer den beiden SuperHDR-Filtern. Noch kein Filmlook, keine LUTs, keine Körnung.
- SuperHDR verstärkt auch vorhandene Bildfehler. Die Vorschau hat höchstens 1600 Pixel Kantenlänge, die gespeicherte Datei zeigt deshalb noch feinere Details.
- Über 12,5 MP geht es nur, wenn das Handy fremden Apps die Größe freigibt. Pixel-Geräte tun das nach den bisherigen Quellen nicht. Größen aus der Maximalauflösung des Sensors sind auf keinem Gerät getestet, RAW ist dort aus.
