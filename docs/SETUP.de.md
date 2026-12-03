# Activity+ für Android einrichten

[English](SETUP.md)

Alles außer dem Profi-Modus funktioniert direkt nach dem ersten Start. Der Profi-Modus ist optional.

## 1. Installieren

1. Die APK von [activityplus.xyz](https://activityplus.xyz/#android) oder aus den
   [Releases](https://github.com/robbyczgw-cla/activity-plus-android/releases) laden und öffnen.
2. Android fragt, ob der Browser oder Dateimanager Apps installieren darf. Erlauben, installieren, danach
   die Erlaubnis wieder ausschalten.
3. Oder [Obtainium](https://github.com/ImranR98/Obtainium) installieren und aktualisieren lassen: [Activity+ zu Obtainium hinzufügen](https://apps.obtainium.imranr.dev/redirect.html?r=obtainium://add/https://github.com/robbyczgw-cla/activity-plus-android) oder `https://github.com/robbyczgw-cla/activity-plus-android` von Hand eintragen.

Updates installieren sich über die alte Version, solange sie von hier kommen: Alle Releases sind mit
demselben Schlüssel signiert (Zertifikat SHA-256 `07:38:FA:A1:25:50:6A:DD:65:72:8D:08:7D:DB:AE:79:CB:A8:C2:AD:87:B3:96:C0:CC:8D:15:03:32:51:C3:C1`).

## 2. Erster Start

1. **Sprache**: die erste Zeile auf dem Begrüßungsbildschirm (ab Android 13). Standard ist die Handysprache.
2. **Nutzungszugriff**: *Nutzungszugriff öffnen* antippen und Activity+ einschalten. Ohne ihn sieht
   Activity+ nicht, welche App auf dem Bildschirm ist und wie viele Daten und wie viel Speicher jede App nutzt.
3. **Benachrichtigungen**: für den Live-Wert in der Statusleiste und für Warnungen.
4. *Los geht's* antippen.

## 3. Damit im Hintergrund weiter gemessen wird

Manche Hersteller beenden Apps im Hintergrund von sich aus. Dann verschwindet der Wert in der Statusleiste,
der Verlauf bekommt Lücken und Widgets bleiben stehen. Activity+ einmal erlauben (Menünamen je nach Version):

| Hersteller | Einstellung |
|---|---|
| vivo (OriginOS, Funtouch) | Akku → Hintergrund-Stromverbrauch → Activity+ → erlauben; Autostart an; in den letzten Apps sperren |
| Xiaomi (HyperOS, MIUI) | App-Info → Akkusparmodus → Keine Einschränkungen; Autostart an |
| Samsung (One UI) | App-Info → Akku → Nicht eingeschränkt; aus „Apps im Standby“ entfernen |
| OnePlus / Oppo / Realme | App-Info → Akkunutzung → Hintergrundaktivität und automatisches Starten erlauben |
| Pixel und andere | App-Info → Akku → Uneingeschränkt |

Erscheint der Wert nicht in der Statusleiste: prüfen, ob das Handy dort Benachrichtigungssymbole anzeigt
(manche Hersteller zeigen standardmäßig nur eine Zahl).

## 4. Profi-Modus (optional)

Android lässt Apps den Hintergrundverbrauch, den Arbeitsspeicher und die CPU anderer Apps nicht sehen. Der
Profi-Modus liest die Berichte von Android einmal, wenn du *Jetzt messen* tippst (Apps oder Akku → *Genau
messen*). Er führt nur die lesenden Berichte von Android aus (`dumpsys batterystats`, `meminfo`, `cpuinfo`, `appops`,
`alarm`, `jobscheduler`, `thermalservice`, `deviceidle`) und gibt auf Wunsch nur seine eigenen festgelegten Leseberechtigungen frei; alles andere lehnt er ab. Activity+ hat keine Internet-Berechtigung, nichts davon kann das Handy verlassen.

Ohne Computer empfehlen wir den geführten Shizuku-Weg unten. Ein Computer ist die Alternative. Für Arbeitsspeicher und CPU kannst du Shizuku auch zeitweise nutzen.

| | Freigabe per PC | Shizuku |
|---|---|---|
| Akku pro App seit der letzten Ladung, mit Hintergrund | ja | ja |
| Arbeitsspeicher und CPU pro App | nein (Android hält diese Berichte für Apps verschlossen) | ja |
| Entwickleroptionen danach | aus | nach dauerhafter Einrichtung aus; für Arbeitsspeicher und CPU beim Messen an |
| Nach einem Neustart | bleibt | dauerhafte Freigabe bleibt; Shizuku für Arbeitsspeicher und CPU neu starten |

### Freigabe per PC (Akku pro App, dauerhaft)

1. Einstellungen → Über das Telefon → 7× auf die Build-Nummer tippen (vivo: Softwareversion), damit die
   Entwickleroptionen erscheinen. **USB-Debugging** einschalten.
2. Handy mit einem PC mit [adb](https://developer.android.com/tools/releases/platform-tools) verbinden und die
   Abfrage auf dem Handy bestätigen.
3. Ausführen (Activity+ zeigt diese Zeile mit Kopierknopf):
   ```
   adb shell "pm grant xyz.activityplus.android android.permission.DUMP && pm grant xyz.activityplus.android android.permission.PACKAGE_USAGE_STATS && pm grant xyz.activityplus.android android.permission.INTERACT_ACROSS_USERS && pm grant xyz.activityplus.android android.permission.BATTERY_STATS"
   ```
   Seit 0.4.0 bringt BATTERY_STATS Weckvorgänge und Wakelocks pro App sowie die Daten des Akkus selbst. Schon
   früher freigegeben? Einfach die Zeile noch einmal ausführen. Manche Android-16-Handys kennen zusätzlich
   `ACCESS_FINE_POWER_MONITORS` (genauer Verbrauch pro Bauteil); dann hängt Activity+ sie an die angezeigte Zeile an.
   Andere lehnen sie mit „Unknown permission“ ab.
4. **Etwa zehn Sekunden warten**: Android speichert die Freigabe kurz danach, ein Neustart in dieser Zeit verwirft sie.
5. USB-Debugging und Entwickleroptionen wieder ausschalten.
6. In Activity+ steht unter *Genau messen* jetzt **Bereit (PC-Freigabe, nur Akku)**.

Mit dieser Freigabe liest Activity+ den Akkubericht auch selbst: beim Einstecken, jeden Morgen und alle drei Stunden im Akkubetrieb. Daraus entstehen die Karte „Letzte Nacht“, „Gesamter Akkuverbrauch heute“ und 30 Tage Akku pro App. Ausschalten unter Einstellungen → *Automatische Akku-Messung*.

Ohne Kabel? *Debugging über WLAN* (ab Android 11) geht genauso: einmal mit `adb pair <ip>:<port> <code>` koppeln,
dann `adb connect <ip>:<port>` und die Zeile oben ausführen.
- Auf den Text *Debugging über WLAN* tippen, nicht nur auf den Schalter, dann *Gerät über einen Kopplungscode koppeln*.
- Der Kopplungsdialog hat einen eigenen Port, der sich jedes Mal ändert; IP und Port auf der Seite dahinter sind
  für `adb connect`.
- Den Kopplungsdialog offen lassen, bis `adb pair` Erfolg meldet: Sobald du die Einstellungen verlässt, schließt
  Android ihn und der Code wird ungültig. Musst du den Code vom Handy aus weitergeben, nimm den geteilten
  Bildschirm (Letzte Apps → App-Symbol → *Geteilter Bildschirm*) oder lies ihn von einem zweiten Gerät ab.

Manche Hersteller blockieren `pm grant`, bis ein Zusatzschalter an ist, nur während der Einrichtung:
Xiaomi: *USB-Debugging (Sicherheitseinstellungen)*; OnePlus/Oppo: *Berechtigungsüberwachung deaktivieren*
(neuer: *Systemoptimierung deaktivieren*).

### Shizuku: dauerhafter Zugriff ohne Computer (empfohlen)

1. Öffne *Genau messen* → *Dauerhaften Profi-Zugriff einrichten* (auch in den Einstellungen). Installiere Shizuku.
2. Schalte die Entwickleroptionen und Debugging über WLAN ein (ab Android 11). Folge in Shizuku den Anweisungen zum Koppeln und Starten und kehre zu Activity+ zurück.
3. Erlaube Activity+ in Shizuku und tippe *Dauerhaft freigeben*. Prüfe, dass jede unterstützte Berechtigung freigegeben ist. Falls es nicht klappt, folge den Herstellerhinweisen in der App oder nutze den Computer-Weg oben.
4. Warte vor einem Neustart etwa zehn Sekunden, damit Android die Freigaben speichert. Danach kannst du Shizuku und die Entwickleroptionen ausschalten; die Freigaben überstehen Neustarts. Sie öffnen den Akkuverbrauch im Hintergrund pro App, Weckvorgänge, Akkudaten und weitere unterstützte Systemberichte. Nach einer Neuinstallation von Activity+ wiederholen.

Für Arbeitsspeicher und CPU pro App muss Shizuku beim Messen weiterhin laufen. Unter Android 10 nutze den Computer-Weg.

## 5. Speicher und Medien

Die Speicher-Seite braucht nur den Nutzungszugriff. *Medien prüfen* fragt beim ersten Mal nach Zugriff auf
Fotos, Videos und Audio (ab Android 14 auch „eingeschränkter Zugriff“ auf ausgewählte Fotos). Activity+ liest
nur die Dateiliste und die Größen und löscht selbst nichts: Löschen läuft über die Bestätigung von Android.
Den Zugriff kannst du jederzeit unter App-Info → Berechtigungen zurücknehmen.

## 6. Banking-Apps und Sicherheit

- Banking- und Ausweis-Apps verweigern oft den Dienst, solange die Entwickleroptionen an sind. Nach der dauerhaften Einrichtung auf einem der beiden Wege kannst du sie ausschalten und die Profi-Akkuwerte behalten. Für Arbeitsspeicher- und CPU-Messungen mit Shizuku wieder einschalten.
- Activity+ nutzt keine Bedienungshilfen, kein Overlay und kein Root, die üblichen Auslöser solcher Prüfungen.
- Nach dem Koppeln eines Computers für Debugging über WLAN: ihn unter *Debugging über WLAN → Gekoppelte Geräte*
  entfernen und in den Entwickleroptionen *USB-Debugging-Autorisierungen aufheben* antippen.
- Die Freigabe erlaubt Activity+, Systemberichte zu lesen, die grundsätzlich mehr als Akkuwerte enthalten.
  Activity+ führt nur die lesenden Berichte aus Abschnitt 4 aus, hat keine Internet-Berechtigung, und der
  Quellcode liegt in diesem Repo.
  Mit der Deinstallation von Activity+ ist die Freigabe weg.

## 7. Wenn die Freigabe fehlt

Sie übersteht Neustarts und das Ausschalten der Entwickleroptionen. Weg ist sie nach Deinstallation oder
Neuinstallation von Activity+, nach einem Zurücksetzen und unter Android 11–14 manchmal nach einem Update von
Activity+. *Genau messen* zeigt dann *Nicht eingerichtet*; einfach Abschnitt 4 wiederholen. Alles andere
funktioniert auch ohne sie.
