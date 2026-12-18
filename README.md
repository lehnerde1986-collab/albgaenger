# Albgänger

Spazier-App für die Schwäbische Alb: Spaziergänge und Läufe kommen automatisch über Health Connect von Uhr und Handy, die Karte liegt im Nebel und wird Stück für Stück freigelaufen, dazu Punkte, Level, Serie und ein Kinderwagen-Modus.

## Installieren

Neueste Version: unter **Releases** die Datei `Albgaenger.apk` auf dem Handy herunterladen und öffnen.
Danach meldet die App neue Versionen selbst („Neue Version da · Aktualisieren“).

## Wie gebaut wird

Jeder Push auf `main` baut die App über GitHub Actions und veröffentlicht sie als neues Release.
Die Versionsnummer ist die Nummer des Build-Laufs.

Der Signaturschlüssel liegt nicht im Projekt, sondern im Repository-Secret `SIGNING`
(erste Zeile: Passwort, danach der Schlüssel als Base64). Ohne dieses Secret schlägt der Build fehl.

## Punkte

- 10 Punkte pro km gehen, 15 pro km joggen
- ab dem 7. km 5 Punkte extra pro km
- Einheiten von vor dem ersten App-Start zählen nur für die Statistik

Karten: © OpenStreetMap-Mitwirkende, Stil © CARTO.
