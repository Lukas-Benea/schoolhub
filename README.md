# SchoolHub

**Die Schulplattform für Schüler:innen und Lehrkräfte.** SchoolHub bündelt Stundenplan (WebUntis),
Klassenkommunikation (wie Teams) und Abgaben (wie Moodle) in einer App: am Desktop und am Handy,
hell und dunkel.

> Status: **Stufe 1 von 9** ist fertig: Login, Untis-Anbindung, „Heute“-Startseite und Stundenplan.
> Was noch kommt, steht in der [Roadmap](ROADMAP.md).

<!-- Screenshots: Bilder in docs/screenshots/ ablegen, dann die Platzhalter ersetzen -->
| Heute | Stundenplan | Handy |
|---|---|---|
| ![Heute-Startseite](docs/screenshots/heute.png) | ![Wochenansicht](docs/screenshots/stundenplan.png) | ![Tagesansicht am Handy](docs/screenshots/mobil.png) |

---

## Funktionen (Stufe 1)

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
- **Demo-Modus**: eine erfundene Beispielschule (HTL, Klasse 4BHITM, 13 Lehrkräfte, Vertretungen
  und Entfälle jede Woche). So lässt sich die App ganz ohne Untis-Zugang vorführen.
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
| Lehrer | `lehrer` | `demo` | `JBSWY3DPEHPK3PXP` |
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

## Entwicklung

| Teil | Befehl | Adresse |
|---|---|---|
| Backend (Live-Reload, startet Postgres selbst per Docker) | `cd backend && mvn quarkus:dev` | http://localhost:8081 |
| Frontend (leitet `/api` an das Backend weiter) | `cd frontend && npm install && npm start` | http://localhost:4200 |
| API-Dokumentation (Swagger UI) | – | http://localhost:8081/api/docs |

```bash
cd backend && mvn test        # 61 Tests: Untis-Client (WireMock), Cache, Auth, Stundenplan, Heute …
```

```bash
cd frontend && npx ng test --watch=false
```

## Architektur

```
Browser / Handy ──► nginx (frontend) ──/api──► Quarkus (backend) ──► PostgreSQL
                                                    │
                                                    └──► WebUntis JSON-RPC  (oder Mock)
```

- **Frontend**: Angular 22 mit Standalone Components, Signals und neuem Control Flow. Eigenes
  Design-System mit CSS-Variablen, Dark Mode, lokal gebündelte Schrift (keine Anfragen an
  Google Fonts).
- **Backend**: Quarkus 3 (Java 21), REST, Hibernate ORM mit Panache, Flyway, SmallRye JWT.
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
- SchoolHub ist ein privates Portfolio-Projekt und steht in keiner Verbindung zu Untis GmbH
  oder Moodle.
