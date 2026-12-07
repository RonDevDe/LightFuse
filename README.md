# LightFuse HDR Camera

Open-Source-HDR-Kamera für Android. LightFuse nimmt Belichtungsreihen auf und fügt sie auf dem Handy zu einem HDR-Bild zusammen – ohne Cloud, ohne Konto, ohne Werbung und ohne Google-Dienste. Lizenz: GPL-3.0-or-later.

> **Testphase (0.x):** Funktionen und Bedienung ändern sich noch. Rückmeldungen gern als Issue.

## Funktionen

- HDR-Reihen mit 3, 5 oder 7 Bildern, drei Messzonen für Lichter, Mitten und Schatten
- Eigener Merger mit Kachel-Ausrichtung (Verschiebung, Drehung, Perspektive) und sieben Tonwertverfahren
- Serienprüfung mit Merge-Vorschau, Überlagerung und roten Abweichungsflächen
- Galerie mit Ordnern, Favoriten und Karte (OpenStreetMap)
- Fotoansicht mit Bildvergleich, Histogramm, Schärfe in 9 Bereichen und Metadaten
- Filter, Regler und Varianten
- Optional RAW (DNG)
- Testfunktion **Twilight** (Mehrfachaufnahme für Dämmerung), standardmäßig aus: Einstellungen › Entwickleroptionen

## Installieren

- Fertige APK: unter [Releases](https://github.com/RonDevDe/LightFuse/releases) herunterladen und auf dem Handy öffnen.
- Android 10 oder neuer.

## APK selbst bauen (Linux)

```bash
unzip LightFuse-0.5.6-source.zip
cd lightfuse-0.5.6
./scripts/android/build-apk.sh --check   # zeigt, was fehlt
./scripts/android/build-apk.sh --setup   # einmalig: JDK 21 und Android-SDK, etwa 3 GB
./scripts/android/build-apk.sh           # baut ~/lightfuse-out/LightFuse-0.5.6.apk
```

Grundpakete, falls `--check` sie anmahnt: `sudo dnf install curl unzip python3` (Fedora) oder `sudo apt install curl unzip python3` (Ubuntu)

## Aufs Handy

Datei kopieren und im Dateimanager antippen, oder per USB-Debugging:

```bash
sudo dnf install android-tools        # Ubuntu: sudo apt install adb
./scripts/android/build-apk.sh --install
```

## Entfernen

```bash
adb uninstall org.lightfuse.camera      # oder am Handy normal deinstallieren
rm -rf ~/Android/Sdk ~/.gradle ~/.openbracket-tools ~/lightfuse-out
rm -rf ~/.openbracket-android            # enthält den Signierschlüssel, nur löschen, wenn keine Updates mehr nötig sind
```

`~/Android/Sdk` und `~/.gradle` nutzen auch andere Android-Projekte. Wenn du solche weiter baust, lass diese beiden stehen.

Fotos bleiben beim Deinstallieren in `DCIM/LightFuse`. Tags, Favoriten und Ortsnamen werden mit der App gelöscht.

Herkunft und Lizenzen: `NOTICE.md`, `LICENSES.md`.
