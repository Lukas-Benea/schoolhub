# SchoolHub

**Die Schulplattform für Schüler:innen und Lehrkräfte.** SchoolHub bündelt Stundenplan (WebUntis),
Klassenkommunikation (wie Teams) und Abgaben (wie Moodle) in einer App: am Desktop und am Handy,
hell und dunkel.

> Status: **Stufe 8 von 9** ist fertig: Login, Untis-Anbindung, „Heute“-Startseite, Stundenplan,
> Klassenräume, Chats in Echtzeit, Prüfungskalender, Abwesenheiten, Moodle-Abgaben,
> Push-Benachrichtigungen, installierbare App (PWA), Notenbuch und Extras.
> Was noch kommt, steht in der [Roadmap](ROADMAP.md).

<!-- Screenshots: Bilder in docs/screenshots/ ablegen, dann die Platzhalter ersetzen -->
| Heute | Stundenplan | Kalender |
|---|---|---|
| ![Heute-Startseite](docs/screenshots/heute.png) | ![Wochenansicht](docs/screenshots/stundenplan.png) | ![Prüfungskalender](docs/screenshots/kalender.png) |

| Klassenraum | Chat | Handy |
|---|---|---|
| ![Klassenraum](docs/screenshots/klassenraum.png) | ![Klassenchat](docs/screenshots/chat.png) | ![Tagesansicht am Handy](docs/screenshots/mobil.png) |

---

## Funktionen

- **Anmelden mit WebUntis**: mit Benutzername und Passwort oder mit dem **Untis-Secret**
  (für Schulen mit Microsoft-Login). Die Rolle (Schüler:in oder Lehrkraft) kommt automatisch aus Untis.
  Dazu gibt es ein lokales Admin-Konto.
- **„Heute“-Startseite**: was gerade läuft und was als Nächstes kommt, ein Tagesband mit
  mitlaufender „Jetzt“-Linie und alle Vertretungen, Entfälle und Raumänderungen auf einen Blick.
  Nach Schulschluss und am Wochenende zeigt sie automatisch den nächsten Schultag.
- **Stundenplan**: Wochen- und Tagesansicht, Doppelstunden zusammengefasst, Vertretung, Entfall,
  Raumänderung und Prüfung deutlich markiert.
- **Anpassbar**: eigene Farben pro Fach und private Notizen zu jeder einzelnen Stunde.
- **Navigation**: Seitenleiste am Desktop, Leiste unten am Handy und eine Befehlspalette mit
  <kbd>⌘</kbd>/<kbd>Strg</kbd> + <kbd>K</kbd> für Fächer, Lehrkräfte, Räume und Befehle.
- **Klassenräume**: entstehen automatisch aus den Untis-Klassen. Darin gibt es Ankündigungen mit
  Anhängen, Kommentaren und angepinnten Beiträgen, eine Dateiablage mit Ordnern, Drag & Drop und
  Vorschau (PDF, Bilder, Text) sowie eine Mitgliederliste. Lehrkräfte ernennen Klassensprecher:innen,
  die dann ebenfalls posten dürfen. Neues ist in der Navigation und auf der Startseite markiert.
- **Chats in Echtzeit**: Klassenchat für jede Klasse und Einzelchats (Schüler:innen, Lehrkräfte,
  untereinander). Mit Lesebestätigung, „… schreibt“-Anzeige, Online-Punkt, Bildern und Dateien,
  Suche über alle Chats und automatischem Wiederverbinden. Läuft über WebSockets.
- **Prüfungskalender**: Schularbeiten, Tests und Abgaben pro Klasse (eingetragen von Lehrkräften
  und Klassensprecher:innen), private Termine und automatisch übernommene Prüfungen aus Untis.
  Monats-, Wochen- und Listenansicht. Erinnerungen sind frei einstellbar (z. B. 7, 3 und 1 Tag
  vorher). Prüfungen sind im Stundenplan markiert, und „Demnächst“ steht auf der Startseite.
- **Abwesenheiten**: Fehlzeiten aus Untis mit Entschuldigungsfrist (einstellbar, Standard 7 Tage
  ab Gesundmeldung). Auf der Startseite steht dann z. B. „Noch 5 Tage: Entschuldigung abgeben“; der
  Hinweis verschwindet, sobald die Abwesenheit entschuldigt ist. Mit Vorlage zum Ausdrucken.
- **Aufgaben und Abgaben** bündelt persönliche SchoolHub-Aufgaben und verbundene Moodle-Aufgaben
  nach Fälligkeit. Die Übersicht lässt sich nach Kurs, offenem Status, Abgabe oder geschlossener
  Frist filtern. Dateien werden direkt im jeweiligen System abgegeben.
- **Benachrichtigungen und App**: SchoolHub lässt sich am Handy und Computer installieren und zeigt
  Stundenplan, Heute und Kalender auch offline. Jeden Tag zur gewünschten Uhrzeit kommen Erinnerungen
  per Push: Prüfungen, Moodle-Abgaben, Entschuldigungsfristen und Änderungen für morgen. Chat-Nachrichten
  kommen sofort. Die Verschlüsselung (RFC 8291/8292) ist selbst umgesetzt und mit den offiziellen
  Testvektoren geprüft.
- **Notenbuch für Lehrkräfte**: statt Excel. Bereiche mit Gewichtung (z. B. Schularbeiten 50 %,
  Tests 30 %, Mitarbeit 20 %), eigene Bereiche und Leistungen dazu, Noten oder Punkte mit
  Notenschlüssel, Schularbeiten und Tests direkt aus dem Kalender übernehmen. Die Tabelle rechnet
  live Schnitte und einen Notenvorschlag; die Note legt die Lehrkraft selbst fest. Export für Excel.
- **Meine Noten und Notenrechner**: Schüler:innen sehen freigegebene Noten und rechnen aus, was sie
  für ihre Wunschnote brauchen („Was brauche ich bei der SA für eine 2?“).
- **Kurse**: wie Moodle, nur aufgeräumter. Abschnitte mit Ankündigungen, Dateien, Aufgaben, Texten und Links, Abgabe per
  Ziehen und Ablegen mit Prüfung von Typ und Größe, Entwürfe und geplante Freigaben, Abgabenliste für Lehrkräfte.
  Nach Schuljahr gefiltert („1. Jahr“ bis „4. Jahr“).
- **Kursfortschritt** zeigt abgehakte Lernmaterialien und eingereichte Aufgaben. Bei externen Kursen erscheint der von Moodle bereitgestellte Aktivitätsabschluss.
- **Raumsuche** prüft Räume für einen Zeitpunkt, eine Unterrichtsstunde oder einen ganzen Zeitraum und zeigt die nächste passende Lücke. Fehlende oder veraltete Raumpläne erscheinen als unbekannt.
- **Stundenplan anderer**: mit „Stundenplan wechseln“ zu jeder Klasse, Lehrkraft oder jedem Raum (auch mehreren Räumen);
  freie Stunden eines Raums sind markiert.
- **Extras**: Fehlstunden-Ampel pro Fach, Hausübungs-Tracker mit Erinnerung,
  Umfragen im Chat und ein Abo-Link für den eigenen Kalender (Apple, Google, Outlook).
- **Demo-Modus**: eine erfundene Beispielschule (HTL, vier Klassen, 13 Lehrkräfte, Vertretungen
  und Entfälle jede Woche, Klassenlisten, Beispiel-Ankündigungen und Unterlagen). So lässt sich die
  App ganz ohne Untis-Zugang vorführen.
- **Schonend zu Untis**: Antworten werden in PostgreSQL zwischengespeichert. Untis wird pro
  Benutzer höchstens alle 15 Minuten gefragt. Ist Untis nicht erreichbar, zeigt die App den
  letzten bekannten Stand.

## Schnellstart

Voraussetzung: [Docker Desktop](https://www.docker.com/products/docker-desktop/).

```bash
./scripts/setup-env.sh
```

```bash
docker compose up --build
```

Dann im Browser http://localhost:8080 öffnen und einen der Demo-Zugänge anklicken.

`setup-env.sh` erzeugt eine `.env` mit zufälligen Passwörtern und Schlüsseln. Eine vorhandene
`.env` wird nie überschrieben. Standardmäßig läuft die App im Demo-Modus (`UNTIS_MODE=mock`).

| Demo-Zugang | Benutzername | Passwort | Untis-Secret |
|---|---|---|---|
| Schülerin (4BHITM) | `schueler` | `demo` | `JBSWY3DPEHPK3PXP` |
| Klassensprecher (4BHITM) | `schueler2` | `demo` | `JBSWY3DPEHPK3PXP` |
| Lehrer und Klassenvorstand der 4BHITM | `lehrer` | `demo` | `JBSWY3DPEHPK3PXP` |
| Admin | Wert von `ADMIN_USERNAME` | Wert von `ADMIN_PASSWORD` in `.env` | – |

## Mit der echten WebUntis-Anbindung

1. In der `.env` eintragen:
   ```dotenv
   UNTIS_MODE=real
   UNTIS_SERVER=neilo.webuntis.com     # aus der Adresszeile von WebUntis
   UNTIS_SCHOOL=htl-beispiel           # der Wert hinter ?school=
   ```
2. Neu starten:
   ```bash
   docker compose up -d --build backend
   ```
3. In der App mit den eigenen Untis-Zugangsdaten anmelden.
   - **Passwort-Login**: Untis-Benutzername und -Passwort.
   - **Secret-Login** (bei Microsoft-Login): In der Untis-App unter *Profil → Freigaben* den
     Benutzernamen und das Secret anzeigen lassen und beides eintragen.

Benutzername, Passwort und Secret stehen **nicht** in der `.env`. Sie werden beim Login eingegeben
und im Backend mit AES-256-GCM verschlüsselt gespeichert, damit es sich nach Ablauf der
Untis-Sitzung selbst neu anmelden kann. Sie erreichen nie das Frontend und stehen nie in Logs.

## Push-Benachrichtigungen

`./scripts/setup-env.sh` erzeugt die nötigen VAPID-Schlüssel automatisch. Bei einer älteren `.env`
fügt `./scripts/setup-vapid.sh` sie nachträglich hinzu. Danach das Backend neu starten und in der App
unter **Einstellungen → Benachrichtigungen** einschalten.

- Push und Offline funktionieren nur im Produktions-Build (Docker, http://localhost:8080), nicht mit `ng serve`.
- iPhone/iPad (ab iOS 16.4): nur als installierte App (Safari → Teilen → Zum Home-Bildschirm).
- Für andere Geräte im WLAN braucht es HTTPS (Browser erlauben Service Worker sonst nur auf `localhost`).

## Mit Moodle verbinden

1. In der `.env` `MOODLE_MODE=real` und `MOODLE_URL=https://moodle.eure-schule.at` eintragen und das Backend neu starten.
2. In der App unter **Abgaben** verbinden: mit Moodle-Benutzername und -Passwort, oder bei
   Microsoft-Login mit dem **Sicherheitsschlüssel** (Moodle → Profil → Einstellungen →
   Sicherheitsschlüssel → „Moodle mobile web service“).

Voraussetzung: Die Schule hat die Moodle-App freigeschaltet (dann sind die Web-Services aktiv).

## Entwicklung

| Teil | Befehl | Adresse |
|---|---|---|
| Backend (Live-Reload, startet Postgres selbst per Docker) | `cd backend && mvn quarkus:dev` | http://localhost:8081 |
| Frontend (leitet `/api` an das Backend weiter) | `cd frontend && npm install && npm start` | http://localhost:4200 |
| API-Dokumentation (Swagger UI) | – | http://localhost:8081/api/docs |

```bash
cd backend && mvn test        # 156 Tests: Untis-/Moodle-Client (WireMock), Auth, Stundenplan, Klassen, Dateien, Chats inkl. WebSocket, Kalender, Abwesenheiten, Abgaben, Push (Ende-zu-Ende) …
```

```bash
cd frontend && npx ng test --watch=false
```

## Architektur

```
Browser / Handy ──► nginx (frontend) ──/api, /ws──► Quarkus (backend) ──► PostgreSQL
                                                    │        └──► Dateien (Volume)
                                                    └──► WebUntis JSON-RPC  (oder Mock)
```

- **Frontend**: Angular 22 mit Standalone Components, Signals und neuem Control Flow. Eigenes
  Design-System mit CSS-Variablen, Dark Mode, lokal gebündelte Schrift (keine Anfragen an
  Google Fonts).
- **Backend**: Quarkus 3 (Java 21), REST, WebSockets Next, Hibernate ORM mit Panache, Flyway, SmallRye JWT.
- **Untis**: `UntisGateway` mit zwei Umsetzungen, `RealUntisGateway` (JSON-RPC: `authenticate`,
  `getTimetable`, `getSubjects`, `getTeachers`, `getRooms`, `logout`) und `MockUntisGateway`.
  Welche aktiv ist, entscheidet `UNTIS_MODE`.
- **Sicherheit**: JWT (HS256) mit Rollen `SCHUELER`, `LEHRER`, `ADMIN`. Alle Secrets stehen nur in `.env`.

Details zu Ordnerstruktur, Datenmodell und API stehen in [ARCHITECTURE.md](ARCHITECTURE.md).

## Projektstruktur

```
schoolhub/
├── backend/            Quarkus-Anwendung (Java)
├── frontend/           Angular-Anwendung
├── scripts/            Hilfsskripte (z. B. .env erzeugen)
├── docker-compose.yml  startet db, backend, frontend
├── .env.example        Vorlage für die Konfiguration
├── ROADMAP.md          alle Ausbaustufen
└── ARCHITECTURE.md     Aufbau, Datenmodell, API
```

## Hinweise

- Die Beispielschule und alle Namen im Demo-Modus sind erfunden.
- Im echten Untis-Modus erscheinen Mitschüler:innen im Klassenraum erst, wenn sie sich einmal bei
  SchoolHub angemeldet haben, denn Untis gibt Schülerkonten keine Klassenlisten heraus.
- Zum Ausprobieren der Live-Chats mit zwei Konten gleichzeitig: ein Konto unter
  http://localhost:8080 und das andere unter http://127.0.0.1:8080 anmelden. Der Browser
  speichert die Anmeldung je Adresse getrennt.
- Hochgeladene Dateien liegen im Docker-Volume `files-data`. `docker compose down -v` löscht sie
  zusammen mit der Datenbank.
- SchoolHub ist ein privates Portfolio-Projekt und steht in keiner Verbindung zu Untis GmbH
  oder Moodle.
