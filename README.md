# LightFuse HDR Camera

Open-Source-HDR-Kamera für Android auf Basis von Open Camera. Lizenz: GPL-3.0-or-later.

## APK bauen (Fedora KDE)

```bash
unzip LightFuse-0.5.0-source.zip
cd lightfuse-0.5.0
./scripts/android/build-apk.sh --check   # zeigt, was fehlt
./scripts/android/build-apk.sh --setup   # einmalig: JDK 21 und Android-SDK, etwa 3 GB
./scripts/android/build-apk.sh           # baut ~/lightfuse-out/LightFuse-0.5.0.apk
```

Grundpakete, falls `--check` sie anmahnt: `sudo dnf install curl unzip python3`

## Aufs Handy

Datei kopieren und im Dateimanager antippen, oder per USB-Debugging:

```bash
sudo dnf install android-tools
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
