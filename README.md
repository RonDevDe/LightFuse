<p align="center"><img src="fastlane/metadata/android/en-US/images/icon.png" width="94" alt="LightFuse – Kamera mit farbiger Linse"></p>
<h1 align="center">LightFuse HDR Camera</h1>
<p align="center"><strong>Deine Bilder brauchen keine Cloud. Deine Kamera kein Konto.</strong><br>HDR-Fotografie für Android · Offen zum Mitgestalten</p>
<p align="center"><em>Mit Leidenschaft entwickelt. Offen zum Mitgestalten. Datenschutz aus Überzeugung.</em></p>

<p align="center"><a href="https://github.com/RonDevDe/LightFuse/releases/download/v0.5.5/LightFuse-0.5.5.apk"><strong>Android-APK herunterladen · 0.5.5</strong></a> · <a href="#erste-schritte">Erste Schritte</a> · <a href="https://github.com/RonDevDe/LightFuse/issues/new">Feedback geben</a></p>

![LightFuse: HDR-Aufnahmen auf dem Smartphone zusammenführen, Bewegung in der Serie prüfen und die Bildqualität beurteilen. Gezeigt werden vorhandene App-Screenshots.](docs/bilder/lightfuse-ueberblick.png)

Ein heller Himmel, dunkle Schatten und ein Motiv dazwischen: LightFuse nimmt unterschiedlich belichtete Bilder auf und führt sie auf deinem Smartphone zusammen. Prüfe die Serie, wähle einen Bildlook und speichere deine Variante – ohne Cloudverarbeitung, eigenes Konto oder Werbung.

> [!NOTE]
> **LightFuse ist in der Testphase (0.x).** Die veröffentlichte APK ist **0.5.5**; der Quellstand dieses Hauptzweigs trägt **0.5.6**. Funktionen und Bedienung können zwischen diesen Ständen abweichen. Die Screenshots zeigen vorhandene Teststände, keine zugesicherte Darstellung jedes Releases.

## Warum ich LightFuse entwickle

Ich möchte Software nutzen, bei der ich selbst entscheiden kann, was mit meinen Daten passiert. Gerade Fotos sind persönlich. Für ihre Bearbeitung sollten sie nicht erst auf einen fremden Server hochgeladen werden müssen.

Mit LightFuse möchte ich zeigen, wie viel direkt auf dem Smartphone möglich ist: unterschiedlich belichtete Aufnahmen zusammenführen, Ergebnisse vergleichen und selbst über den Bildlook entscheiden. Ohne eigenes Konto und ohne Werbung.

Dass ich dabei auf Open Camera aufbauen kann, verdanke ich der Arbeit anderer. Für mich gehört deshalb dazu, auch LightFuse offen weiterzugeben. Wer die App nutzt, soll den Quellcode ansehen, daraus lernen und Verbesserungen beitragen können.

LightFuse ist noch nicht fertig. Manche Kamerafunktionen sind geräteabhängig, und gerade bei Twilight gibt es noch einiges zu verbessern. Ich möchte diese Grenzen offen benennen und die App mit Rückmeldungen aus der Praxis weiterentwickeln.

**Ronny · [RonDevDe](https://github.com/RonDevDe)**

> **Auf Open Source aufgebaut. Für die Community weiterentwickelt.**

### Seit November 2026 in Entwicklung

Die ersten erhaltenen Versionsunterlagen stammen vom **5. November 2026**, damals noch unter dem Arbeitstitel **OpenBracket**. Die Entwicklung begann damit vor der späteren GitHub-Veröffentlichung.

<details>
<summary><strong>Versionsstände mit Datum ansehen</strong></summary>

Die Daten nennen **dokumentierte Entwicklungsstände**, nicht zwingend den ersten Erstellungstag oder eine Veröffentlichung. Mehrere Versionen wurden erst am 7. Dezember in Git übernommen; ihre Commitdaten bleiben unverändert.

| Version | Dokumentierter Stand |
| :--- | :--- |
| 0.1.0 · OpenBracket | 05.11.2026 |
| 0.2.0 · OpenBracket | 05.11.2026 |
| 0.2.2 · LightFuse | 06.11.2026 |
| 0.3.0 | 06.11.2026 |
| 0.4.0 | 06.11.2026 |
| 0.5.0 | 07.11.2026 |
| 0.5.1 | 08.11.2026 |
| 0.5.2 | 08.11.2026 |
| 0.5.3 | 08.11.2026 |
| 0.5.4 | 08.11.2026 |
| 0.5.5 | 28.11.2026 |
| 0.5.6 | 07.12.2026 |

[Versionschronik mit Beleggrundlagen und Git-Tags](docs/Versionschronik.md)

</details>

## Download und Installation

| Für dein Gerät | Download | Voraussetzung |
| :--- | :--- | :--- |
| Android-Smartphone oder -Tablet | [**LightFuse-0.5.5.apk**](https://github.com/RonDevDe/LightFuse/releases/download/v0.5.5/LightFuse-0.5.5.apk) | Android 10 oder neuer; Kamerafunktionen sind geräteabhängig |

[Release-Notizen zu 0.5.5](https://github.com/RonDevDe/LightFuse/releases/tag/v0.5.5) · [Alle Veröffentlichungen](https://github.com/RonDevDe/LightFuse/releases) · [Quellcode](https://github.com/RonDevDe/LightFuse/tree/main)

1. Lade die APK **aus diesem Repository** auf dein Android-Gerät.
2. Öffne sie im Dateimanager. Falls Android nachfragt, erlaube dieser Quelle die Installation; die Freigabe kannst du danach wieder entziehen.
3. Starte LightFuse und erteile die Berechtigungen für die Funktionen, die du verwenden möchtest.

Du brauchst zum Installieren weder Git noch Entwicklungswerkzeuge. Eine Windows- oder Linux-Anwendung wird hier nicht angeboten.

> [!IMPORTANT]
> **Vor einem Update Fotos und wichtige Daten sichern.** Ein direktes Update benötigt dieselbe App-ID und einen passenden Signierschlüssel. Bei einem Signaturkonflikt nicht vorschnell deinstallieren: App-interne Daten können dabei verloren gehen. Verwende möglichst denselben Installationsweg wie bisher.

## Was du mit LightFuse machen kannst

| Bereich | Möglichkeiten im aktuellen Quellstand |
| :--- | :--- |
| **HDR aufnehmen** | Belichtungsreihen mit 3, 5 oder 7 Bildern; Messzonen für Lichter, Mitten und Schatten |
| **Serie prüfen** | Merge-Vorschau, Überlagerung und rote Abweichungsflächen zum Beurteilen von Bewegung |
| **Bilder ausrichten** | Kachelbasierte Ausrichtung für Verschiebung, Drehung und Perspektive beim Zusammenführen |
| **Bildlook gestalten** | Sieben Tonwertverfahren sowie Regler und Filter; Varianten speichern |
| **Qualität beurteilen** | Bildvergleich, Histogramm, Schärfebewertung in neun Bereichen und Metadaten |
| **Fotos wiederfinden** | Galerie mit Ordnern und Favoriten; optionale OpenStreetMap-Karte |
| **RAW ergänzen** | Optional DNG zusätzlich zu JPEG, soweit Kamera und Aufnahmemodus es unterstützen |

## Erste Schritte

1. **Mit einer normalen HDR-Serie beginnen.** Wähle zunächst eine kurze Reihe und halte das Gerät ruhig. Bewegte Motive können auch bei automatischer Ausrichtung Artefakte erzeugen.
2. **Lichter und Schatten beurteilen.** Nutze die Messzonen und kontrolliere anschließend die Serie. Die Überlagerung und die Abweichungsansicht helfen dabei, problematische Einzelbilder zu erkennen.
3. **Zusammenführen und gestalten.** Vergleiche die Tonwertverfahren, passe das Ergebnis an und speichere eine Variante. Wenn du später neu bearbeiten möchtest, prüfe vorher die Einstellung zum Aufbewahren der Originale.

### Bewegung erkennen, statt Fehler zu übersehen

<p align="center"><img src="fastlane/metadata/android/en-US/images/phoneScreenshots/4.jpg" width="330" alt="Serienprüfung mit roten Abweichungsflächen, Einzelbildauswahl und Zusammenführen"> <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.jpg" width="330" alt="Fotoansicht mit Farbhistogramm und Schärfebewertung in neun Bereichen"></p>

**Links:** Serienprüfung mit roten Abweichungsflächen und Auswahl der Einzelbilder. **Rechts:** Histogramm und lokale Schärfebewertung. Die Anzeigen helfen beim Vergleichen; sie ersetzen keine Beurteilung des fertigen Fotos.

### Varianten in der Galerie vergleichen

<p align="center"><img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3.jpg" width="660" alt="Galerie mit mehreren HDR-Filtervarianten desselben Herbstmotivs"></p>

Bewahre unterschiedliche Bearbeitungen auf und vergleiche sie in der Galerie. Welche Originale und HDR-Basisbilder zusätzlich gespeichert werden, legst du in den Einstellungen fest.

## Kamera-Kompatibilität und Testfunktionen

**Auflösung und RAW sind geräteabhängig.** LightFuse kann hohe JPEG-Auflösungen aus den von Android gemeldeten Kamerafähigkeiten anbieten. Ein 50-Megapixel-Sensor bedeutet jedoch nicht automatisch, dass die Firmware diese Ausgabe auch Drittanbieter-Apps bereitstellt. Eine pauschale 50-MP-Zusage für Google-Pixel-Pro-Geräte gibt es derzeit nicht; RAW kann im Maximum-Resolution-Modus eingeschränkt sein.

**Twilight ist eine experimentelle Mehrfachaufnahme für Dämmerung und Restlicht.** Sie ist standardmäßig ausgeschaltet und lässt sich unter Einstellungen → Entwickleroptionen aktivieren. Verwende für erste Versuche die Standardeinstellungen. Je nach Gerät und Szene können Aufnahme und Verarbeitung deutlich länger dauern; die Funktion ist kein Ersatz für einen bereits vollständig abgestimmten Nachtmodus.

## Daten und Datenschutz

HDR-Zusammenführung und Bildbearbeitung laufen auf deinem Gerät. LightFuse benötigt kein eigenes Konto und keine Google-Dienste. **Die optionale Online-Karte ist eine Ausnahme vom Offline-Betrieb:** Sie lädt Kartenkacheln; dabei sieht der Anbieter unter anderem deine IP-Adresse und die angefragten Kartenbereiche. Kartendaten: © OpenStreetMap-Mitwirkende, siehe [Lizenzen und Dienste](LICENSES.md).

Fotos und Metadaten können sensible Informationen enthalten. Prüfe vor dem öffentlichen Teilen insbesondere Ortsangaben. Die angebotenen Bereinigungsfunktionen sind keine Garantie vollständiger Anonymisierung aller Dateivarianten. Lade keine privaten Originalbilder oder Standortdaten unüberlegt in öffentliche Issues hoch.

## Feedback und Mitmachen

**Du musst nicht programmieren können, um LightFuse besser zu machen.** Ein nachvollziehbarer Fehlerbericht, ein Gerätetest oder ein Hinweis auf eine unverständliche Einstellung hilft ebenfalls. Bitte teile nur Bilder und Informationen, die öffentlich sein dürfen.

[**Fehler melden oder eine Verbesserung vorschlagen**](https://github.com/RonDevDe/LightFuse/issues/new)

Hilfreich sind Gerätemodell, Android-Version, LightFuse-Version, Aufnahmemodus, nachvollziehbare Schritte und das erwartete Ergebnis. Bei Auflösungsproblemen bitte zusätzlich die gewählte Auflösung und die tatsächlichen Dateidimensionen nennen. Beispielbilder nur teilen, wenn du deren Veröffentlichung erlauben kannst und sensible Inhalte entfernt hast.

**Mögliche Weiterentwicklung:** Geräteprüfung für hohe Auflösungen, nachvollziehbare Stabilisierung und schnellere Twilight-Verarbeitung. Das sind Prüf- und Entwicklungsziele, keine bereits veröffentlichten Verbesserungen.

## Open Source und Herkunft

**Ich baue auf der Arbeit anderer auf und gebe meine Arbeit offen zurück.**

LightFuse steht unter **[GPL-3.0-or-later](gpl-3.0.txt)**, einer OSI-anerkannten Copyleft-Lizenz. Die Kamerasteuerung beruht auf **Open Camera von Mark Harman und Mitwirkenden**; LightFuse ergänzt eine eigene Oberfläche und Bildverarbeitung.

[Herkunft und Änderungen](NOTICE.md) · [Drittanbieter-Lizenzen und Dienste](LICENSES.md) · [Veröffentlichungen und Versionsstände](https://github.com/RonDevDe/LightFuse/releases)

<details>
<summary><strong>Für Entwickler: APK unter Linux bauen und installieren</strong></summary>

Die folgenden Befehle gelten im Quellordner dieses Repositorys. Im lokalen CodingProjects-Arbeitsbereich liegt dieser unter `LightFuse/Code/`.

```bash
./scripts/android/build-apk.sh --check   # zeigt fehlende Voraussetzungen
./scripts/android/build-apk.sh --setup   # lädt JDK 21 und Android-SDK, etwa 3 GB
./scripts/android/build-apk.sh           # baut den aktuellen Quellstand
```

Für ein entpacktes Quellarchiv zuerst in dessen Projektordner wechseln. Der aktuelle Quellstand baut 0.5.6; er ist nicht identisch mit der oben verlinkten APK 0.5.5.

Grundpakete, falls `--check` sie anmahnt:

```bash
# Fedora
sudo dnf install curl unzip python3
# Ubuntu
sudo apt install curl unzip python3
```

APK auf das Gerät kopieren und im Dateimanager öffnen. Alternativ mit eingerichtetem USB-Debugging:

```bash
# Fedora: sudo dnf install android-tools
# Ubuntu: sudo apt install adb
./scripts/android/build-apk.sh --install
```

**Signierschlüssel erhalten und separat sichern.** Ein selbst gebautes Paket kann anders signiert sein als die veröffentlichte APK und sich dann nicht direkt darüber installieren lassen. Die lokale Schlüsselablage `~/.openbracket-android` nicht als vermeintlichen Build-Cache löschen. Schlüssel und Kennwörter niemals in das öffentliche Repository aufnehmen. SDK und Gradle-Cache können außerdem von anderen Android-Projekten verwendet werden.

</details>

<details>
<summary><strong>App entfernen und Daten aufbewahren</strong></summary>

LightFuse über die Android-Einstellungen deinstallieren oder mit eingerichtetem ADB:

```bash
adb uninstall org.lightfuse.camera
```

Fotos im gemeinsamen Ordner `DCIM/LightFuse` bleiben normalerweise erhalten; Tags, Favoriten und Ortsnamen im App-Speicher werden gelöscht. Sichere benötigte Fotos und Informationen trotzdem vorab außerhalb der App. Die Deinstallation der App erfordert kein Löschen deiner Entwicklungswerkzeuge oder Signierschlüssel.

</details>
