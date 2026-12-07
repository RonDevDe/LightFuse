# Installation und Test LightFuse HDR Camera 0.4.0

Stand: 6. November 2026. Voraussetzung am Handy: Android 10 oder neuer.

**Wichtig:** Die App heißt für Android jetzt `org.lightfuse.camera` und installiert sich neben OpenBracket, nicht als Update. Tags, Favoriten, Ortsnamen und Einstellungen bleiben in der alten App. Alte Fotos findest du in der Galerie über „Alle Ordner“. Dein Paket-Tool muss auf die neue ID umgestellt werden, der Signierschlüssel bleibt.

## Bauen

```bash
unzip LightFuse-0.4.0-source.zip
cd lightfuse-0.4.0
./scripts/android/build-apk.sh --test
./scripts/android/build-apk.sh
```

Die vorhandene Einrichtung wird weiterverwendet. Auf einem neuen Rechner zuerst:

```bash
sudo dnf install curl unzip python3
./scripts/android/build-apk.sh --setup
```

Ergebnis: `~/lightfuse-out/LightFuse-0.4.0.apk`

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

## Testliste für 0.4.0

0.4.0 installiert sich als Update über 0.3.0.

| Nr. | Prüfen | Erwartet |
|---|---|---|
| 1 | Sucher, Knopf `3×1` oben | Auswahl 3×1, 3×2, 5×1, 5×2, 7×1, Auto; Kopfzeile zeigt die Wahl |
| 2 | Einstellungen, Abschnitt Merge-Optionen | Dieselben Schalter wie im Zahnrad, Änderung gilt auch dort |
| 3 | Zahnrad, Tonwerte Schatten, Klar, Nacht | Nur mit eigenem Merger, sichtbar verschieden |
| 4 | Filter wählen, Regler ändern, FAV, „Als Favorit speichern“ | Favorit erscheint unter FAV mit Vorschau |
| 5 | Neues Foto, FAV, Favorit antippen | Filter, Stärke und vier Regler springen um; lang drücken löscht |
| 6 | Zahnrad, Rezept | Eingebaute Rezepte und deine Favoriten mit ★ |
| 7 | Einstellungen, Dateinamen, zum Beispiel `Urlaub_{Datum}_{Zeit}` | Vorschau passt, neue Fotos heißen so |
| 8 | Modus Nacht, Sucher | Kreise auf hellen Punkten, beim Wackeln ein Schatten, Text Ruhig / Bewegung |
| 9 | Nacht in sehr dunklem Raum | Text „Zu dunkel … Lagesensor“, Auslösen trotzdem bei Ruhe |
| 10 | Nacht aus der Hand, Auslöser | „Warte auf Ruhe“, dann Serie aus 9 Bildern (2 dunkle), dann Serienprüfung |
| 11 | Nacht aufgelegt oder Stativ | Text „Ruhig wie auf Stativ“, längere Einzelbelichtung, weniger Rauschen |
| 12 | Nachtbild speichern | Einzelbilder werden gelöscht, das Ergebnis heißt `…_NIGHT_HDR.jpg` |
| 13 | Einzelbilder behalten an, Serie in der Galerie öffnen | Knopf „Einzelbilder löschen“ |
| 14 | Lampe nachts, Lichter beruhigen aus und an | An: kleinerer Schein und kleinere Sterne um die Lampe |
| 15 | Lampe mit grünem Reflexpunkt, aus der Hand, Reflexpunkte entfernen an | Punkt verschwindet, Hinweis „1 Reflexpunkt entfernt“; auf Stativ wird nichts entfernt |
| 16 | RAW+JPEG, HDR, Zahnrad RAW-Merge an, Weiter | Ergebnis aus den DNG, richtige Farben und Ausrichtung |
| 17 | Galerie, Knopf `▾ LightFuse` | Wechsel zu DCIM, Pictures, Alle |
| 18 | Galerie, Foto lang drücken | Leiste mit HDR, Löschen, Umbenennen |
| 19 | Fremdes Foto umbenennen oder löschen | Android fragt einmal nach Erlaubnis |
| 20 | Foto öffnen, links und rechts wischen | Nächstes und vorheriges Foto |
| 21 | Foto antippen | Vollbild mit Zurück, Wischen geht auch dort |
| 22 | Fotoangaben | Zeile mit Pixeln und MP, zum Beispiel 4080 × 3072 Pixel · 12,5 MP |
| 23 | Karte, Kreis antippen | Sofort Leiste mit kleinen Vorschauen, Bilder laden nacheinander, Kreis weiß umrandet |
| 24 | Karte herauszoomen | Kreise fassen sich zusammen, Zahl im Kreis |

**Bitte messen:** Dauer einer Nachtserie mit 9 und 15 Bildern bis zur Serienprüfung und bis zum fertigen Bild, und Dauer des RAW-Merge.

**Bei Fehlern bitte schicken:** Nummer aus der Liste, Handymodell und den Bericht aus der Geräteprüfung. Bei Bau-Fehlern die Ausgabe von `--check` und die letzten 40 Zeilen.

## Grenzen dieser Version

- Die neuen Teile sind nicht mit Gradle gebaut und liefen auf keinem Gerät. Geprüft sind die Kompilierung gegen Android 15 mit selbst geschriebenem AndroidX-Ersatz, 41 Unit-Tests und simulierte Belichtungsreihen.
- Die Oberfläche bleibt hochkant, Symbole drehen sich im Querformat nicht mit.
- RAW-Merge: einfache Farbentwicklung (bilinear), ohne Rauschminderung und ohne Objektivkorrektur außer den Objektivschatten. Die Vorschau der Serienprüfung kommt weiter aus den JPEGs. Nachtserien über 7 Bilder speichern kein RAW.
- Beide Merger richten Bilder nur durch Verschieben aus, Drehung bleibt sichtbar. Bei Geisterbildern bleibt an Stellen, die im hellen Bild ausgefressen sind, das Bild dort etwas dunkler.
- Der eigene Merger braucht freien Speicherplatz: etwa 200 MB bei 12,5 MP als temporäre Datei, sie wird danach gelöscht.
- Das Pixel 10 Pro meldet Ultra High Resolution nicht. Über 12,5 MP gibt es dort nicht.
- Die Messzonen nutzen das Sucherbild. Bei stark überstrahlten Stellen ist die Belichtung eine Schätzung.
- Sehr große Auflösungen werden beim Merge verkleinert, wenn der freie Speicher nicht reicht.
- Automatische Zonen werten nur das Sucherbild aus, nicht Motive wie Gesichter.
- Nachtmodus ist eine erste Fassung: Kontrollpunkte nur im Sucher, Ausrichtung nur durch Verschieben, keine Drehung. Die Länge der Einzelbelichtung begrenzt das Handy.
- Lichter beruhigen hilft gegen Schein und ausgefressene Sterne, nicht gegen Lichtstrahlen, die in der Optik entstehen. Lichtbalken und Schleier werden nicht entfernt.
- Reflexpunkte werden nur erkannt, wenn sich das Handy zwischen den Bildern etwas bewegt hat. Optische Mitte = Bildmitte.
- Filter sind Farbmatrizen, außer den beiden SuperHDR-Filtern. Noch kein Filmlook, keine LUTs, keine Körnung.
- SuperHDR verstärkt auch vorhandene Bildfehler. Die Vorschau hat höchstens 1600 Pixel Kantenlänge, die gespeicherte Datei zeigt deshalb noch feinere Details.
- Über 12,5 MP geht es nur, wenn das Handy fremden Apps die Größe freigibt. Pixel-Geräte tun das nach den bisherigen Quellen nicht. Größen aus der Maximalauflösung des Sensors sind auf keinem Gerät getestet, RAW ist dort aus.
