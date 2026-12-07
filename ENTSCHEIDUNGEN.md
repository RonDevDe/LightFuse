# Entscheidungsprotokoll LightFuse HDR Camera

Stand: 7. Dezember 2026, Version 0.5.6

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
| Nachtmodus RAW (0.5.0) | RAW standardmäßig an, abschaltbar |
| RAW (0.5.3) | Standard RAW+JPEG mit höchstens 3 RAW in unterschiedlichen Helligkeiten; wählbar „Nur JPEG“ und „Nur RAW“, letzteres höchstens 5 Bilder |
| HDR aus der Hand (0.5.3) | Kein Einzelbild länger als 1/4 s |
| Twilight (0.5.5) | Früher „Nacht“; Testfunktion, standardmäßig aus, Schalter unter Entwickleroptionen |
| Automatik (0.5.3) | Rote Abweichungsflächen (je größer, desto schlechter), Ausrichtung und Schärfe entscheiden über die Bilder |
| Nachtpunkte (0.5.3) | Feste Ringe an den gespeicherten markanten Punkten, Pfeil zur Abweichung je Punkt, damit Drehung sichtbar wird |
| Nachtserie (0.5.0) | 5 Belichtungsstufen × 3 Bilder als Standard, einstellbar |
| Automatische Wahl (0.5.0) | Die Automatik wählt die Variante, die bei Verwacklung am nächsten am Normalbild liegt, aber deutlich heller ist und mehr Details in Schatten und dunklen Bereichen zeigt |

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
| 56 | Standardstärke 70 % gilt für Filter, SuperHDR und die lokalen Tonverfahren Detail, Schatten, Klar; gespeicherte Einstellungen mit 100 % werden einmalig auf 70 % gesetzt | Deine Vorgabe „höchstens 70 %“; Natürlich, Filmisch, Hell und Nacht sind Grundkurven ohne Stärke |
| 57 | Fokusanzeige über dem Sucher statt neuer Fokuslogik; die Fokuslogik von Open Camera (Antippen, Doppeltippen zurück) bleibt | Der Fokus funktionierte vermutlich schon, war aber unsichtbar |
| 58 | Merge-Angaben stehen in ImageDescription und UserComment, Belichtungszeit und ISO bleiben die des Referenzbilds; bei „Keine Metadaten“ wird nichts geschrieben | Programme lesen diese Felder, Datenschutzschalter hat Vorrang |
| 59 | Galerie-Kopfleiste: Ordnername als Titel, Ordnersymbol, Sortieren, Karte, ⋮; die Leiste scrollt notfalls seitlich | Dein Vorschlag |
| 60 | Verschieben nur nach DCIM und Pictures (Android erlaubt für Fotos nur diese Wurzeln), Umbenennen mehrerer Bilder mit _01, _02 … in angezeigter Reihenfolge | Android-Regeln, gleiche Logik wie die Serien |
| 61 | Wischen wird vor allen Ansichten ausgewertet | Die Scrollansicht hatte die Wischbewegung übernommen |
| 62 | Merger: Bilder der hellsten Stufe behalten bis Schwarz volles Gewicht, die der dunkelsten Stufe in ausgefressenen Lichtern; bei Equal-Stacks wird damit gemittelt | Ursache der Flecken in sehr dunklen Szenen |
| 63 | Belichtungsverhältnis aus EXIF (Zeit × ISO) übernimmt, wenn zu wenige vergleichbare Tonwerte da sind; die Farbbalance bleibt gemessen | In sehr dunklen Szenen versagt die Messung |
| 64 | Rauschminderung im Dunkeln: Farbe aus einer Kopie in Viertelgröße, Helligkeit nur in den dunkelsten Stellen und nicht an Kanten geglättet; Standard an für HDR und Nacht | Farbrauschen war die Hauptursache der Magenta-/Gelbflecken |
| 65 | In sehr dunklen Szenen öffnen sich die Grenzen von Filmisch, Hell und Nacht; Lampen dürfen dort ausfressen | Sonst blieben diese Verfahren fast schwarz |
| 66 | Schärfe = Mittel der stärksten 1 % Kanten in halber Größe, nur innerhalb einer Belichtungsstufe verglichen; Ausrichtung in dunklen Bildern an den hellsten 7 % | Bisher maß die Schärfe Rauschen und die Ausrichtung fand nichts |
| 67 | Automatik in zwei Schritten: erst die Bildauswahl (am nächsten am Normalbild, bei Gleichstand mehr Bilder), dann das Tonverfahren (mindestens 1 EV heller, Ziel mittlere Helligkeit 60–95 von 255, meiste echte Schattendetails, wenig Körnung) | Umsetzung deiner Vorgabe; Tonverfahren ändern Geister und Verwacklung nicht, deshalb getrennt |
| 68 | Normalbild = schärfstes Bild der mittleren Stufe | Es entspricht der normalen Belichtung |
| 69 | Nachtstufen −2, −1, 0, +1, +2 EV bei 5 Stufen (bei 3 Stufen −2, 0, +2), dunkle zuerst; hellere Stufen erst längere Zeit bis zur Grenze, dann höhere ISO | Mehr Tonwerte im JPEG ohne längere Verwacklung |
| 70 | Phase 1 = 3 × 1,2 s Sucher dunkel, hell, normal; Phase 2 nimmt jedes Bild, sobald Punkte grün und 0,3 s ruhig sind, höchstens 4 s Wartezeit pro Bild | Dein Ablauf; die Wartegrenze verhindert ein Hängenbleiben |
| 71 | Ampel: grün unter 0,75, gelb unter 2, rot ab 2 Pixel im 192 Pixel breiten Sucherbild; rote Bilder wählt die Prüfung ab | Etwa 0,4 % und 1 % der Bildbreite |
| 72 | RAW bei Nachtserien bis 21 Bilder; ersetzt durch Nr. 87 (0.5.3) | Die DNG bleiben bis zum Serienende im Speicher |
| 74 | Nachtpunkte zeigen die gemeinsame Bewegung (Median, dann Mittel der Punkte innerhalb 1,5 Pixel davon), geglättet; abweichende Punkte grau und ersetzt; ruhiger Lagesensor überstimmt einen einzelnen zweifelhaften Punkt | Echte Verwacklung bewegt alle Punkte gleich; einzelne springende Punkte waren Rauschen (0.5.1) |
| 75 | Verfolgung mit 13×13-Feldern auf gleich aufgehelltem Bild, Mindestkontrast höher | Weniger Treffer im Rauschen (0.5.1) |
| 76 | Nacht zielt wieder auf die Startpunkte, aber ohne Lagesensor; grün bis 1,5 Pixel (192 breit) und ruhig; Freigabe nach 120 ms; Phase 1 3 × 0,8 s; höchstens 2 s Warten pro Bild | Dein Feedback: Sensor erschwerte das Treffen, Aufnahme dauerte zu lange; der Rest wird über die gespeicherte Verschiebung ausgeglichen (0.5.2) |
| 77 | Verschiebung, Ruhe und Lichtwert jeder Nachtserie als kleine Textdatei im App-Ordner, nicht im Bild | Unsichtbare Koordinaten, wie gewünscht |
| 78 | Merger übernimmt die gemessene Verschiebung als grobe Ausrichtung, Feinausrichtung ab dort | Grobausrichtung findet in sehr dunklen Bildern wenig |
| 79 | Tonkurve nach Robertson aus der Serie, nur wenn Belichtungen bekannt sind, die Serie mindestens 1,5 EV umfasst und die Kurve plausibel ist; sonst wie bisher | Gemessen 2026-11-08: falsche Stufen bei Pixel-JPEGs |
| 80 | Ausrichtung auf 1/16 Pixel über eine Parabel durch die Kosten, Bilder werden linear zwischen Nachbarpixeln gemischt | Weichere Ecken bei HDR |
| 81 | RAW: Malvar-He-Cutler, danach Sättigung 1,22, S-Kurve 0,14, Nachschärfung 0,7 mit Rauschschwelle; nur bei RAW | Kamera-JPEGs haben das bereits |
| 82 | Nacht gilt als hell, wenn ISO × Belichtungszeit unter 1 liegt (Tag etwa 0,2, Zimmer etwa 3, Nacht ab 50); dann Merge aus JPEG | Am Tag ist der RAW-Weg schlechter |
| 83 | HDR-Standard ohne gespeicherte Einstellung: Klar 70 %; lokale Tonverfahren auf mittleres Grau 0,45 angehoben (0,8–3×); Klar behält mehr Farbe | Näher an HDR+, siehe Vergleichsbild 0.5.2 |
| 84 | Fotoansicht: Zoom bis 12×; Bildvergleich untereinander, gemeinsame Position über Bildmitte und Zoom relativ zur Bildgröße | Funktioniert auch bei Bildern verschiedener Größe |
| 85 | HDR: hellere Stufen über höhere ISO statt längerer Zeit, sobald 1/4 s erreicht ist; gleiche Anfrage-Logik wie Nacht | Vorher bis 4,3 s je Bild im Dunkeln (0.5.3) |
| 86 | Nachthelligkeit: Ziel mittleres Grau 0,45 − 0,25 × Dunkelheit, Reinhard-Eingang um bis zu 80 % gedämpft, Schatten entsättigt; Automatik zielt auf Helligkeit 55–80 statt 60–95 | LightFuse war etwa doppelt so hell wie Pixel, Schatten 3–10×, violettes Farbrauschen (0.5.3) |
| 87 | RAW+JPEG: RAW nur für das mittlere Bild der dunkelsten, mittleren und hellsten Stufe; HDR mit RAW ebenso höchstens 3 RAW; „Nur RAW“ nimmt eine Aufnahme je Stufe, höchstens 5 Stufen (bei 7 Stufen werden es 5) | Deine Vorgabe; die Kamera hängt die RAW-Ausgabe nur an diese Anfragen (0.5.3) |
| 88 | Wer den alten RAW-Schalter aus hatte, bekommt „Nur JPEG“ | Einstellung bleibt sinngemäß erhalten (0.5.3) |
| 89 | Neuer Schalter „RAW-Dateien behalten“, Standard aus: DNG werden gelöscht, sobald das Bild gespeichert ist, auch wenn die JPEG-Einzelbilder bleiben | Dein Wunsch „RAW nach dem Merge löschen, außer behalten“; ohne Speichern bleibt alles (Nr. 8) (0.5.3) |
| 90 | Gemischter Merge in Sensor-Ausrichtung: Plan und Feinausrichtung aus den JPEGs, Bilder mit DNG liefern ihre Pixel aus dem RAW. Das RAW wird über eine Helligkeitskurve (Viertelblenden) und eine 3×3-Farbmatrix an das JPEG desselben Bildes angeglichen | Gemessen an 175157_8: JPEG und DNG pixelgenau deckungsgleich; Kamera-JPEG tiefe Schatten etwa 7× dunkler, Mitten 1,3× heller, gesättigter. Restabweichung R 9 %, G 8 %, B 17 % statt 28/49 % mit einem Faktor (0.5.3) |
| 91 | Gemischter Merge ohne die Nachtpunkt-Verschiebung als Startwert | Sie ist in Sucher-Ausrichtung gemessen, der gemischte Merge rechnet in Sensor-Ausrichtung; die Feinausrichtung bleibt (0.5.3) |
| 92 | Passen JPEG und DNG nicht in der Größe, wird nur aus JPEG gemerged | Sicherer Rückfall (0.5.3) |
| 93 | Jede RAW-Zeile wird nur einmal entwickelt (Zwischenspeicher für zwei Zeilen), kleine Kopie und Halbbild für die Ausrichtung in einem Durchlauf | Vorher bis zu 4 Entwicklungen je Bild (0.5.3) |
| 94 | Automatik: ein Merge mit 4 Tonverfahren statt 3 Probe-Merges plus 7 Tonverfahren; Bild fällt raus bei roter Fläche über max(3 %, 2 × Median), Schärfe unter 70 % der besten seiner Stufe oder Bewegung ab 1,2 px; jede Stufe behält ihr bestes Bild | Deine Vorgabe; schneller (0.5.3) |
| 95 | Vergleichsbild der Automatik: ist das mittlere Bild fast schwarz (Helligkeit unter 25), das hellste nicht ausgefressene Bild; unter Helligkeit 4 heißt es „nicht messbar“ statt 0 % oder +6 EV | Graue Vorschau und „+6 EV“ in der Nachtserie vom 8.11. (0.5.3) |
| 96 | Freigabe pro Nachtbild: 75 % der Punkte innerhalb der Grenze (nicht der Mittelwert); Verschiebung für den Merger nur, wenn mindestens 2 Punkte sie messen; Merger verwirft eine Verschiebung über 3 % der Bildbreite | Ein verdrehtes Handy trifft nicht alle Punkte gleich; falsche Startwerte machten Doppelbilder (0.5.3) |
| 97 | (ersetzt durch Nr. 104) Aufgehellter Nachtsucher: unter mittlerer Helligkeit 35 erscheint ein gemitteltes (etwa 4 Bilder), auf Mitte 100 angehobenes Bild über dem Sucher, aus über 55 verschwindet es; alle 0,2 s, 480 Pixel breit. Die Bildrate des Suchers bleibt, Open Camera nimmt schon den Bereich mit der niedrigsten Mindestrate | Längere Sucherbelichtung bieten die meisten Geräte nicht an (0.5.3) |
| 98 | Fotoansicht merkt sich den zuletzt gewählten Tab, solange die App läuft, auch beim Öffnen aus Galerie oder Karte; beim Wischen bleibt die Scroll-Position | Dein Wunsch (Metadaten offen lassen) (0.5.3) |
| 99 | Ausrichtung in Kacheln (etwa 30 je Bildbreite, Suche ±32 Pixel um die Gesamtverschiebung). Daraus Bewegung 2. Ordnung (Verschiebung, Drehung, Perspektive) ab 20 übereinstimmenden Kacheln über mindestens 40 % des Bildes, sonst affin ab 6, sonst nur Verschiebung. Ausreißer werden stufenweise bei 4, 2 und 1,5 Pixel verworfen, Drehung/Maßstab höchstens etwa 3 %. Angewandt, sobald es am Rand mindestens 0,5 Pixel ausmacht, auch bei HDR | Gemessen an 5dfb8a4f/daa8bf07: 56 Pixel Versatz in 1 s, eine reine Verschiebung ließ 36 Pixel am Rand; mit Kacheln 0,4 Pixel Rest (0.5.4) |
| 100 | Pixelweise Prüfung gegen das Referenzbild nur bei Nacht: Toleranz 15 % plus Grundrauschen, das mit der Verstärkung dunkler Bilder wächst; ab der dreifachen Toleranz zählt das Bild an dieser Stelle nicht. Das Referenzbild wird nie geprüft | Wie HDR+/Night Sight; HDR bleibt wie in 0.5.3, weil du es für gut befunden hast (0.5.4) |
| 101 | RAW: ab 85 % Sensorfüllung laufen die Farben zu Weiß | Ausgebrannte Lampen wurden magenta (0.5.4) |
| 102 | Nachtserie: Fokus bleibt für alle Bilder auf der Entfernung, die der Sucher zuletzt hatte; HDR unverändert | Ein Bild der Serie war komplett unscharf, der Fokus hat im Dunkeln gesucht (0.5.4) |
| 103 | Belichtung nach der Szene: liegt die mittlere Helligkeit des Suchers beim Auslösen unter 45, bekommt die Serie bis zu 4× (2 Blenden) mehr Licht; die ISO darf dafür über die gemessene steigen | Die Kamera hatte auf die Laterne gemessen, Bilder mit 1/32 s und ISO 178 (0.5.4) |
| 104 | Nachtsucher: Aufhellung über den Grafikchip mit einem Faktor 1–4 auf mittlere Helligkeit 90, ohne Mittelung, kein Rechnen auf dem Hauptthread | 0.5.3 hat geruckelt und beim Bewegen verschmiert (0.5.4) |
| 105 | Nachtpunkte: weißer Ring an der Startstelle, farbiger Kreis an der aktuellen Stelle (wie bis 0.5.2), Pfeil dazwischen | Dein Wunsch: Pfeile behalten, Punkt mit Kreis zurück (0.5.4) |
| 106 | Der Nachtmodus heißt jetzt „Twilight“ (Dämmerung): Mehrfachaufnahme mit Ankerpunkten für Dämmerung und Restlicht, nicht für völlige Dunkelheit | Deine Wahl; der Name setzt die Erwartung richtig, weil ohne erkennbare Bildpunkte nicht stabilisiert werden kann (0.5.5) |
| 107 | Twilight ist eine Testfunktion: Schalter unter Einstellungen › Entwickleroptionen, standardmäßig aus. Aus: Modus in der Modusleiste und seine Einstellungen ausgeblendet, die Werte bleiben gespeichert; stand die App auf Twilight, wechselt sie auf Foto | Deine Vorgabe (0.5.5) |
| 108 | Neue Serien bekommen `_TWILIGHT` statt `_NIGHT` im Dateinamen; ältere `_NIGHT`-Serien werden weiter erkannt, geprüft und zusammengeführt, auch wenn der Schalter aus ist | Name passend zum Modus, alte Serien bleiben nutzbar (0.5.5) |
| 109 | Umbenannt sind nur die Texte des Modus (Modusleiste, Einstellungen, Bildbeschreibung, Hinweise). Das Tonverfahren und die Filterkategorie „Nacht“ heißen weiter so, weil sie einen Bildlook beschreiben und auch für HDR nutzbar sind; intern bleibt der Schlüssel `night` | Keine Einstellungen gehen beim Update verloren (0.5.5) |
| 110 | Quellcode liegt auf GitHub unter RonDevDe/LightFuse (zunächst privat), Verlauf 0.4.0 bis 0.5.5 als einzelne Versionen mit Tags; Commits mit der anonymen noreply-Adresse | Dein Wunsch; keine private E-Mail im Verlauf (0.5.6) |
| 111 | F-Droid-Metadaten im Fastlane-Format: Titel, Kurz- und Langbeschreibung Deutsch und Englisch, Symbol 512 px aus dem App-Symbol, 5 Bildschirmfotos aus deinen Aufnahmen vom 14., 28. Nov. und 7. Dez. (Statusleisten entfernt, Galerie auf die Baumbilder zugeschnitten) | Von dir freigegeben, Baumbilder ausdrücklich gewünscht (0.5.6) |
| 112 | Kurzbeschreibung „HDR-Kamera mit eigenem Merger, Belichtungsreihen und Bildvergleich“ | Mein Vorschlag, mit „erstelle alles“ übernommen; jederzeit änderbar (0.5.6) |
| 113 | AppCompat und Legacy Support bleiben vorerst eingebunden | Ohne Android-SDK in dieser Umgebung nicht prüfbar; Entfernen als eigener Schritt mit Testbau (0.5.6) |
| 114 | 0.5.6 ändert keinen Java-Code: nur Texte, Lizenzübersicht, README, Store-Daten, `.gitignore` | Kein Kompilierrisiko vor der F-Droid-Anmeldung; Knopf-Umbruch „Bearbeiten“ und Randstreifen bei Twilight folgen in 0.5.7 (0.5.6) |
| 115 | F-Droid-Kategorien Graphics und Multimedia, Updates automatisch über neue Tags (`UpdateCheckMode: Tags`) | Üblich für Kamera-Apps (0.5.6) |
| 116 | Der Name des weiteren Projekts wird aus README und INSTALL entfernt, auch rückwirkend in allen Versionen ab 0.4.0; die Versionsgeschichte wurde dafür neu geschrieben und erzwungen hochgeladen | Dein Wunsch: das Projekt wird zum Release nur angedeutet (0.5.6) |
| 73 | Neues `build-and-deliver.sh` im Paket, Version immer aus `app/build.gradle` | Fehler aus deinem Buildprotokoll 0.4.0 |

## Paket 2

Umgesetzt in 0.4.0: RAW-Merge, Lichter beruhigen, Reflexpunkte. Offen: Mantiuk als weiteres Verfahren, Lichtbalken und Schleier, bessere Interpolation für RAW.

## Noch offen

- Mehrbild-Hochrechnung auf 50 MP: Das Pixel 10 Pro gibt 50 MP nachweislich nicht frei. Nur auf deine Entscheidung, bisher gilt „nicht hochrechnen“
- Prüfung der ID `org.lightfuse.camera` vor der ersten Veröffentlichung

- Markenprüfung für LightFuse bei DPMA, EUIPO und USPTO, auch gegen Littelfuse

- Kontaktadresse für die Kennung gegenüber dem OSM-Kartenserver
- Vertrieb und Testgeräte
- Wie der abgebrochene Datenschutz-Satz zur Kamera weitergehen sollte
