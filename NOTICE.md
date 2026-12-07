# Herkunft und Änderungen

Open Camera: Copyright Mark Harman und Mitwirkende. OpenBracket: Copyright 2026 die LightFuse-Mitwirkenden.

LightFuse HDR Camera, zuvor OpenBracket, ist eine geänderte Fassung von **Open Camera** von Mark Harman und steht wie das Original
unter der **GNU General Public License Version 3 oder neuer** (`gpl-3.0.txt`).

- Grundlage: Open Camera 1.55, Quellstand vom GitHub-Spiegel `github.com/druvx13/opencamera`, Commit `1815ee7` (28.11.2025).
  Das offizielle Projekt liegt unter `sourceforge.net/p/opencamera/code`. Der Spiegel ist inoffiziell und wurde
  noch nicht gegen das offizielle Archiv abgeglichen.
- Änderungsdatum: 6. November 2026 (Version 0.4.0)

## Fremde Verfahren

Die Tonwertverfahren in `ToneOps` und der Merge in `HdrMerge` folgen veröffentlichten Methoden, die auch Luminance HDR (GPL-2.0-or-later) anbietet: Debevec und Malik 1997, Reinhard und Devlin 2005, Drago 2003, Durand und Dorsey 2002. Der Code ist neu geschrieben, es wurde kein Quelltext aus Luminance HDR übernommen. Die ACES-Kurve folgt der Näherung von Krzysztof Narkowicz. Die RAW-Farbumrechnung folgt dem veröffentlichten Vorgehen von dcraw (Dave Coffin), neu geschrieben. Die Reflexsuche nutzt die von Dai et al. (CVPR 2023) beschriebene Punktsymmetrie, ohne deren Code oder Daten.

## Geänderte Bereiche

- Eigene App-ID `org.lightfuse.camera`, eigener Name und eigenes Symbol.
- Die Oberfläche von Open Camera ist vollständig entfernt: Hauptbildschirm, Einstellungen, Bildspeicherung, Panorama, Bluetooth-Fernbedienung, Widgets und Schnelleinstellungen.
- Behalten sind aus Open Camera die Kamerasteuerung (`cameracontroller`, `preview`) und die HDR-Verarbeitung (`HDRProcessor`, `JavaImageProcessing`, `JavaImageFunctions`).
- Der Java-Paketname dieser Teile bleibt, damit spätere Abgleiche einfach bleiben.
- Alle Grafiken und Töne von Open Camera sowie die nicht mehr benötigten Texte sind entfernt.
- Neuer Code liegt in `app/src/main/java/org/openbracket`.
- `CameraController`, `CameraController2`: 3×2-Aufnahme und eigene Belichtungsliste für die Messzonen.
- `Preview`, `ApplicationInterface`, `BasicApplicationInterface`: 3×2-Aufnahme, Entfernen der Schnellstart-Verknüpfung.
