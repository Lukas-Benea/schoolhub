# SchoolHub – Architektur

## Überblick

```
 Browser / PWA (Angular)
        │  HTTPS (REST, JSON)   +   WebSocket (ab Stufe 3)
        ▼
 nginx (Frontend-Container)  ── /api, /ws ──►  Quarkus (Backend-Container)
                                                  │            │
                                                  │ JDBC       │ HTTPS JSON-RPC
                                                  ▼            ▼
                                            PostgreSQL     WebUntis  (oder Mock)
                                                           Moodle    (ab Stufe 6)
```

- **Frontend:** Angular (Standalone Components, Signals, neue Control-Flow-Syntax), eigenes Design-System mit CSS-Variablen, kein UI-Framework. Wird von nginx ausgeliefert, nginx leitet `/api` und `/ws` an das Backend weiter → keine CORS-Probleme.
- **Backend:** Quarkus 3.40 (Java 21), REST mit `quarkus-rest` + Jackson, Hibernate ORM mit Panache, Flyway, SmallRye JWT. Ab späteren Stufen: Scheduler, WebSockets Next.
- **Datenbank:** PostgreSQL 17.
- **Start:** `docker compose up --build` – alle Werte aus `.env`.

## Ordnerstruktur

```
schoolhub/
├── docker-compose.yml
├── .env.example            # Vorlage, ins Repo
├── .env                    # echte Werte, in .gitignore
├── scripts/setup-env.sh    # erzeugt .env mit Zufalls-Secrets
├── README.md · ROADMAP.md · ARCHITECTURE.md
├── backend/
│   ├── pom.xml
│   ├── src/main/docker/Dockerfile
│   ├── src/main/resources/
│   │   ├── application.properties
│   │   └── db/migration/V1__init.sql …
│   ├── src/main/java/at/schoolhub/
│   │   ├── auth/           # Login, JWT, Passwort-Hashing, Rollen
│   │   ├── user/           # User-Entity, Profil, Einstellungen
│   │   ├── untis/
│   │   │   ├── client/     # JSON-RPC-Client, OTP-Login, DTOs
│   │   │   ├── mock/       # Mock-Schule mit Testdaten
│   │   │   ├── UntisGateway.java      # Interface: real oder mock
│   │   │   └── UntisCache.java        # 15-Minuten-Cache
│   │   ├── timetable/      # Mapping → Lessons, REST, Fachfarben, Notizen
│   │   ├── today/          # Aggregation für die Startseite
│   │   ├── search/         # Daten für die Befehlspalette
│   │   ├── admin/          # System-Status
│   │   └── common/         # Konfiguration, Fehlerbehandlung, Krypto (AES-GCM), Zeitquelle
│   └── src/test/java/…     # JUnit 5, QuarkusTest, RestAssured, WireMock
└── frontend/
    ├── Dockerfile · nginx.conf
    └── src/app/
        ├── core/           # Auth-Service, Interceptor, Guards, Theme, API-Client
        ├── layout/         # Shell, Sidebar, Bottom-Bar, Command-Palette
        ├── features/
        │   ├── login/
        │   ├── today/
        │   ├── timetable/  # Woche, Tag, Stunden-Detail mit Farbe und Notiz
        │   ├── settings/
        │   └── admin/
        └── shared/         # Icons, Formatierung von Stunden
    (globale Styles und Design-Tokens: src/styles.scss)
```

## Untis-Anbindung

- Endpunkt: `https://{UNTIS_SERVER}/WebUntis/jsonrpc.do?school={UNTIS_SCHOOL}`
- Ablauf: `authenticate` → Session-Cookie `JSESSIONID` → `getTimetable` / `getSubjects` / `getTeachers` / `getRooms` / `getKlassen` → `logout`.
- **Login per Secret (OTP):** Aus dem Untis-Secret wird ein TOTP-Code (RFC 6238, 30 s, 6 Stellen) berechnet und über die interne Schnittstelle `jsonrpc_intern.do` (`getUserData2017`) angemeldet. Danach gilt dieselbe Session. Fehlen in der Antwort Personendaten, liest der Client sie aus `/WebUntis/api/daytimetable/config`. *Hinweis:* Diese Schnittstelle ist nicht offiziell dokumentiert. Der Ablauf ist mit WireMock getestet, gegen einen echten Untis-Server aber noch nicht.
- **Gateway-Muster:** `UntisGateway` hat zwei Implementierungen – `RealUntisGateway` und `MockUntisGateway`; gewählt über `UNTIS_MODE=real|mock`.
- **Cache:** `UntisCache` speichert Antworten pro (Benutzer, Methode, Zeitraum) in der Tabelle `untis_cache`. Liegt der letzte Abruf weniger als 15 Minuten (`UNTIS_CACHE_MINUTES`) zurück, wird Untis nicht angefragt. Stammdaten (Fächer, Räume, Lehrer) werden 24 h gecacht. Ein manuelles „Aktualisieren“ respektiert die 15-Minuten-Grenze ebenfalls.
- **Rollen aus Untis:** `personType 5` → `SCHUELER`, `personType 2` → `LEHRER`. `ADMIN` gibt es nur lokal.
- **Zugangsdaten:** werden mit AES-GCM (`APP_ENCRYPTION_KEY` aus `.env`) verschlüsselt gespeichert, damit das Backend nach Ablauf der Untis-Session (≈10 min) neu anmelden kann. Sie verlassen nie das Backend.

## Datenmodell (Stufe 1 fett, Rest geplant)

| Tabelle | Wichtige Spalten |
|---|---|
| **app_user** | id, auth_source (`LOCAL`/`UNTIS`), school, username (unique je Quelle + Schule), display_name, role, password_hash (nur lokal), untis_person_id, untis_person_type, klasse, created_at, last_login_at |
| **untis_credential** | user_id (PK/FK), server, school, login_type (`PASSWORD`/`SECRET`), username, secret_enc (= base64(IV ‖ Chiffrat)), updated_at |
| **untis_cache** | id, user_id, cache_key, payload (jsonb), fetched_at |
| **subject_style** | id, user_id, subject_code, color, short_label |
| **lesson_note** | id, user_id, lesson_key (Datum + Startzeit + Fach), text, updated_at |
| **user_settings** | user_id, theme, default_view (`WEEK`/`DAY`), show_weekend, excuse_deadline_days (ab Stufe 5) |
| classroom, classroom_member | Stufe 2 |
| announcement, stored_file | Stufe 2 |
| chat, chat_member, message, message_read | Stufe 3 |
| calendar_event, reminder | Stufe 4 |
| absence, excuse | Stufe 5 |
| moodle_account, moodle_submission | Stufe 6 |
| push_subscription, notification | Stufe 7 |
| grade_entry, homework, poll, poll_vote, ical_token | Stufe 8 |

## API-Übersicht

Alle Endpunkte unter `/api`, JSON, Auth per `Authorization: Bearer <JWT>` (außer Login).

### Stufe 1

| Methode | Pfad | Rolle | Zweck |
|---|---|---|---|
| GET | `/api/auth/config` | – | Mock-Modus aktiv? Schulname, Login-Varianten |
| POST | `/api/auth/login/untis` | – | Login mit Schule, Benutzer, Passwort **oder** Secret |
| POST | `/api/auth/login/local` | – | Lokales Konto (Admin) |
| POST | `/api/auth/login/demo` | – | Demo-Konto im Mock-Modus (`{ "persona": "schueler" }`) |
| GET | `/api/auth/me` | alle | aktueller Benutzer |
| POST | `/api/auth/logout` | alle | Untis-Session schließen |
| GET | `/api/timetable?from=&to=` | alle | Stunden inkl. Status (`NORMAL`, `SUBSTITUTION`, `CANCELLED`, `ROOM_CHANGE`, `EXAM`) |
| GET | `/api/timetable/meta` | alle | Fächer, Lehrer, Räume, Zeitraster |
| POST | `/api/timetable/refresh` | alle | Neu laden (max. alle 15 min) |
| GET/PUT | `/api/subject-styles` | alle | Fachfarben |
| GET/PUT/DELETE | `/api/lesson-notes/{lessonKey}` | alle | Notizen zu Stunden |
| GET | `/api/today` | alle | Startseite: aktuelle/nächste Stunde, Tagesplan, Hinweise |
| GET | `/api/search?q=` | alle | Befehlspalette (Fächer, Lehrer, Räume, Seiten) |
| GET/PUT | `/api/settings` | alle | Benutzereinstellungen |
| GET | `/api/admin/status` | ADMIN | Untis-Modus, Cache-Statistik |

### Später (Auszug)
`/api/classrooms/**` · `/api/chats/**` + `ws /ws/chat` · `/api/calendar/**` · `/api/absences/**` · `/api/moodle/**` · `/api/push/**` · `/api/tools/**` · `/api/ical/{token}.ics`

## Sicherheit

- JWT mit HS256. Der Schlüssel `JWT_SECRET` (Base64URL, ≥ 32 Byte) steht in `.env`, Laufzeit 8 h. smallrye-jwt bekommt ihn als JWK (`{"kty":"oct","k":…}`).
- CORS ist in Produktion aus: nginx liefert Frontend und API unter derselben Adresse aus.
- Passwörter lokaler Konten mit BCrypt.
- Untis-Zugangsdaten AES-GCM-verschlüsselt, nie im Frontend oder in Logs.
- Alle Secrets ausschließlich in `.env`.
