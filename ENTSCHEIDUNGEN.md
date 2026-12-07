# Entscheidungsprotokoll LightFuse HDR Camera

Stand: 6. November 2026, Version 0.2.2

## Von dir entschieden

| Thema | Entscheidung |
|---|---|
| Karten | Eine App mit Internet-Berechtigung, OSM standardmäßig aus |
| Codebasis | GitHub-Spiegel 1.55, Abgleich mit 1.56.2 später |
| Wenig Licht | Bei 12,5 MP bleiben, nicht hochrechnen |
| Metadaten | Abschaltbar |
| GPS | Nachtragbar, als manuell gekennzeichnet |
| Video | Einfacher Videomodus |
| Mindest-Android | Android 10 |
| Originalbilder speichern | Standardmäßig an |
| Messzonen | Drei echte Messzonen in 0.2.0 |
| Name | LightFuse HDR Camera |
| Icon | Kamera mit Bergen und drei farbigen Lichtstrahlen, die im Objektiv verschmelzen |

## Von mir entschieden, bitte prüfen

| Nr. | Entscheidung | Grund |
|---|---|---|
| 1 | App-ID wird ab der nächsten Version `org.lightfuse.camera`, Java-Paket bleibt | Dein Wunsch. Die App gilt für Android dann als neue App, siehe Nr. 32 |
| 2 | Eigener kleiner Kartenbaustein statt Bibliothek | Keine neue Abhängigkeit, volle Kontrolle über die OSM-Regeln |
| 3 | Open-Camera-Oberfläche vollständig entfernt, eigene Oberfläche auf derselben Kamerasteuerung | Nur so verschwinden die alten Knöpfe und Einstellungen wirklich |
| 4 | Die Zonen bestimmen die Belichtung je Bild aus dem Sucherbild: Lichter das dunkle, Mitten das normale, Schatten das helle Bild | Läuft auf jedem Gerät mit manueller Belichtung ohne zusätzliche Messaufnahmen |
| 5 | Fokus für die Serie an der zuletzt angetippten Zone, gemeinsam für alle Bilder | Getrennter Fokus erschwert das Zusammenführen |
| 6 | Jede Serie kommt in die Prüfung, ein einzelnes Foto direkt zu den Filtern | Dein Ablauf |
| 7 | Bilder bleiben im Ordner `Originale`, das Ergebnis liegt erst nach dem Speichern im Hauptordner | Zurückspringen bleibt ohne Zwischendateien möglich |
| 8 | Originale werden nur gelöscht, wenn die Funktion aus ist und ein fertiges Bild gespeichert wurde | Sonst könnte ein Foto verloren gehen. Ohne Speichern bleiben die Originale erhalten |
| 9 | RAW auch bei 3×2 | Das Mockup zeigt es. Die eigene Speicherung hat die alte Warteschlange nicht mehr |
| 10 | Standardgröße bis 22 MP, in allen Modi, sonst die Wahl je Kamera | Dein Zielwert, größere Auflösungen sind wählbar, wenn das Handy sie freigibt |
| 11 | Merge verkleinert, wenn der freie Speicher nicht reicht | Verhindert Abstürze bei 50 MP |
| 12 | Oberfläche fest hochkant | Einfacher, passt zum Mockup |
| 13 | Drei Tonwert-Stile in der Prüfung: Natürlich, Filmisch, Hell | Die vorhandene HDR-Technik bietet sie |
| 14 | Automatik-Kamera wird ausgeblendet, wenn das Handy einzelne Objektive meldet, lässt sich aber einschalten | Sonst stehen doppelte Einträge da |
| 15 | Blitz als Knopf in der Kopfzeile | Sonst wäre er nach dem Entfernen der alten Oberfläche weg |
| 16 | Android-Backup aus, Tags und Favoriten nur in der lokalen Datenbank | Datenschutz |
| 17 | Keine direkte APK, nur Quell-ZIP | Google-SDK und Maven sind in der Cloud-Umgebung gesperrt |
| 18 | Drei Bildtypen: Einzelaufnahmen, HDR-Basis, HDR mit Filter, dazu Fotos | Deine Unterscheidung, so verstanden |
| 19 | HDR-Basis wird standardmäßig mitgespeichert, abschaltbar | Sonst fehlt ein Bildtyp |
| 20 | Automatische Zonen auf Knopfdruck, nicht laufend | Du wolltest übernehmen oder korrigieren |
| 21 | Fokus nach „Übernehmen“ auf der Mitten-Zone | Dort liegt meist das Hauptmotiv |
| 22 | Grafiken und nicht genutzte Texte von Open Camera entfernt | Spart Lizenzpflichten, unter anderem CC BY-SA 3.0 |
| 23 | Symbolname auf dem Handy nur „LightFuse“ | Längere Namen werden unter dem Icon abgeschnitten |
| 24 | Speicherordner ist `DCIM/LightFuse`, Originale in `DCIM/LightFuse/Originale` | Dein Wunsch, passt zur neuen App-ID. Vorhandene Fotos bleiben in `DCIM/OpenBracket` und werden nicht verschoben |
| 25 | Signierschlüssel und Werkzeuge bleiben in den alten `.openbracket`-Ordnern | Updates brauchen denselben Schlüssel |
| 26 | SuperHDR als eigene Gruppe mit zwei Filtern: Offene Schatten und Tiefe Schatten | „Überzeichnete Schatten“ passt auf beides, nicht mehr gebrauchten Filter kann ich entfernen |
| 27 | SuperHDR rechnet mit Bildpunkten statt Farbmatrix, kantenerhaltende Basisebene und Tonkurve | Eine Matrix kann Schatten nicht getrennt behandeln |
| 28 | „Automatisch“ bleibt bis 22 MP, zeigt aber die echte Größe | Der Wert ist eine Obergrenze, keine eigene Auflösung |
| 29 | Größen aus der Maximalauflösung des Sensors sind wählbar, wenn das Handy sie meldet. RAW ist dabei aus, HDR nimmt die Bilder einzeln auf | Android erlaubt in diesem Modus keinen normalen RAW-Strom und keinen schnellen Burst |
| 30 | Weitere Einträge desselben Objektivs (gleiche Richtung, Brennweite bis 6 % Abstand) sind ausgeblendet, aber einschaltbar | Vorgabe „alle Kameras wählbar“ bleibt erfüllt |
| 31 | Kamera-Knopf zeigt „GPS an“ oder „GPS aus“ | Dein Wunsch, der Zustand bleibt lesbar |
| 32 | Neue App-ID ohne Datenübernahme. OpenBracket bleibt daneben installiert, bis du es entfernst. Der Signierschlüssel bleibt | Android erlaubt kein Update über eine andere ID. Tags, Favoriten, Ortsnamen und Einstellungen bleiben in der alten App. Fotos bleiben in `DCIM/OpenBracket` |
| 33 | Luminance HDR wird nicht eingebunden. Reinhard 2005, Drago, Durand als neue Java-Fassungen, Fattal und Ferradans nicht | Deine Wahl Java. Beide letzteren enthalten Numerical-Recipes-Code |
| 34 | Eigener Merger, Geisterbilder und SuperHDR im Zahnrad sind standardmäßig aus | Du wolltest sie zuschaltbar, der Merger muss sich erst bewähren |
| 35 | Das lineare Bild liegt in einer temporären Datei | Auf Android zählt ein direkter Puffer zum App-Speicher |
| 36 | Reihe gilt ab der nächsten Aufnahme, sie sitzt trotzdem im Zahnrad | Nach dem Foto lässt sie sich nicht mehr ändern. Abstand 2 Blenden, Auto wählt 3 oder 5 |
| 37 | Mit eigenem Merger werden alle brauchbaren Bilder vorausgewählt, nicht nur das beste je Belichtung | Mittelt das Rauschen bei 3×2 |
| 38 | Rezept enthält Merger, Tonwert, Geisterbilder, SuperHDR, Filter, Stärke, vier Regler. Vier Rezepte sind eingebaut, „Als Rezept speichern“ steht bei den Filtern | Rezept wird in den Filtern gebraucht, nicht vor dem Merge |
| 39 | Filter „Reflexe mindern“ heißt jetzt „Leichter Kontrast“ | Er konnte keine Reflexe mindern |
| 40 | Größen der Maximalauflösung nur bei Ultra High Resolution | Das Pixel 10 Pro meldet dort sonst andere Modi mit 2,8 MP |
| 41 | Von mehreren Einträgen eines Objektivs gilt der zuerst gemeldete als normal | Pixel-IDs 5, 6 und 9 sind vermutlich Sonderwege desselben Objektivs |
| 42 | „6×2“ als 5×2 umgesetzt, Auswahl 3×1, 3×2, 5×1, 5×2, 7×1, Auto | Die Engine braucht eine ungerade Zahl an Belichtungen |
| 43 | Favoriten und Rezepte sind dieselbe Liste: FAV in den Filtern, ★ im Zahnrad | Damit Gespeichertes überall sichtbar ist |
| 44 | Neue Tonwerte Schatten, Klar, Nacht, nur mit eigenem Merger | Aus den veröffentlichten Verfahren, Nacht nach der Night-Sight-Beschreibung |
| 45 | Nacht: 9 Bilder, davon 2 dunkle (−2 und −4), aus der Hand bis 250 ms, ruhig bis 1 s je Bild, ISO wird dafür gesenkt | Wie Night Sight: viele kurze statt einer langen Belichtung |
| 46 | Nacht wartet höchstens 6 s auf Ruhe, dann wird trotzdem ausgelöst | Sonst bliebe die Kamera bei Wind hängen |
| 47 | Nachtserien tragen `_NIGHT` im Namen, Einzelbilder werden nach dem Speichern gelöscht, abschaltbar | Deine Vorgabe, Name als dauerhafte Markierung |
| 48 | Ohne Kontrollpunkte gilt der Lagesensor, beim Merge bleibt dann die grobe Ausrichtung und die Prüfung nennt die Zahl | Klare Rückmeldung statt stiller Unschärfe |
| 49 | Feinausrichtung in voller Auflösung für jeden eigenen Merge, auch HDR | Hebt die Schärfe auch bei normalen Reihen |
| 50 | Reflexpunkte: nur Punkte, die beim Wackeln gegen das Motiv wandern, werden aus jedem Einzelbild herausgenommen. Standard aus | Fenster und Lampen sollen nie verschwinden |
| 51 | Lichter beruhigen: Standard an für Nacht, aus für HDR | Bei Tag wirkt es nur auf die Sonne |
| 52 | RAW-Merge entwickelt selbst (Schwarzwert, Objektivschatten, Weißabgleich, Farbmatrix nach dcraw, bilineare Interpolation) | Ohne Fremdcode, RCD aus librtprocess folgt bei Bedarf |
| 53 | Karte: Antippen zeigt die Fotos in einer Leiste statt hineinzuzoomen, Doppeltippen zoomt | Dein Wunsch, Kreise 12 statt 7 dp, Trefferfläche 40 dp |
| 54 | Galerie startet im eigenen Ordner, Wahl DCIM, Pictures, Alle bleibt gespeichert | Dein Wunsch |
| 55 | Dateiname mit Platzhaltern {Datum}, {Zeit}, {Modus}, {Kamera}; endet er auf _ und 1 bis 2 Ziffern, kommt ein x dazu | Sonst wären Serien nicht mehr erkennbar |

## Paket 2

Umgesetzt in 0.4.0: RAW-Merge, Lichter beruhigen, Reflexpunkte. Offen: Mantiuk als weiteres Verfahren, Lichtbalken und Schleier, bessere Interpolation für RAW.

## Noch offen

- Mehrbild-Hochrechnung auf 50 MP: Das Pixel 10 Pro gibt 50 MP nachweislich nicht frei. Nur auf deine Entscheidung, bisher gilt „nicht hochrechnen“
- Prüfung der ID `org.lightfuse.camera` vor der ersten Veröffentlichung

- Markenprüfung für LightFuse bei DPMA, EUIPO und USPTO, auch gegen Littelfuse

- Kontaktadresse für die Kennung gegenüber dem OSM-Kartenserver
- Vertrieb und Testgeräte
- Wie der abgebrochene Datenschutz-Satz zur Kamera weitergehen sollte
