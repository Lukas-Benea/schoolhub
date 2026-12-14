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
│   │   ├── absence/        # Abwesenheiten, Entschuldigungsfristen
│   │   ├── moodle/         # Moodle-Client, Mock, Aufgaben und Abgaben
│   │   ├── push/           # Web-Push (Krypto, VAPID, Versand), Erinnerungs-Scheduler
│   │   ├── calendar/       # Termine, Erinnerungen, Untis-Prüfungen
│   │   ├── chat/           # Chats, Nachrichten, WebSocket (ChatSocket, ChatHub, Tickets)
│   │   ├── classroom/      # Klassenräume, Mitglieder, Ankündigungen, Kommentare, Sync
│   │   ├── files/          # Dateiablage, Speicher, Dateitypen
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
        │   ├── absences/   # Fristen, Verlauf, Vorlage zum Drucken
        │   ├── moodle/     # Abgaben-Liste, Aufgabe mit Upload und Bestätigungsdialog
        │   ├── calendar/   # Monat, Woche, Liste, Termin-Editor, Details mit Erinnerungen
        │   ├── chats/      # Chatliste, Unterhaltung, neuer Chat
        │   ├── classrooms/ # Klassenliste, Klassenraum mit Ankündigungen, Dateien, Mitgliedern
        │   ├── more/       # „Mehr“-Seite am Handy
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
| **classroom** | id, school, name (z. B. 4BHITM, unique je Schule), long_name, untis_klasse_id |
| **classroom_member** | (classroom_id, user_id), role (`TEACHER`/`CLASS_REP`/`STUDENT`), is_head (Klassenvorstand), joined_at, last_seen_at (für „neu“) |
| **announcement** | id, classroom_id, author_id, body, pinned, created_at, edited_at |
| **announcement_comment** | id, announcement_id, author_id, body, created_at |
| **file_folder** | id, classroom_id, parent_id, name (unique je Ebene, ohne Groß/Klein), created_by |
| **stored_file** | id, classroom_id, folder_id, announcement_id (Anhang), uploader_id, original_name, content_type, size_bytes, storage_key (UUID-Dateiname) |
| **chat** | id, type (`GROUP`/`DIRECT`), classroom_id (Gruppenchat, unique), direct_key („kleinere:größere User-ID“, unique), last_message_at |
| **chat_participant** | (chat_id, user_id) – nur Einzelchats; Gruppenchats nehmen die Mitglieder des Klassenraums |
| **chat_read** | (chat_id, user_id), last_read_id – Lesestand für Ungelesen-Zähler und Lesebestätigungen |
| **chat_message** | id, chat_id, sender_id, body, created_at, deleted_at |
| **chat_attachment** | id, message_id, chat_id, original_name, content_type, size_bytes, storage_key |
| **calendar_event** | id, scope (`CLASS`/`PRIVATE`), classroom_id, owner_id, kind (`SCHULARBEIT`/`TEST`/`ABGABE`/`TERMIN`), title, subject_code, description, event_date, start_time, end_time |
| **event_reminder** | (event_id, user_id), days_before („7,3,1“) – eigene Erinnerungen je Termin |
| user_settings.**reminder_days** | Standard-Erinnerungen, z. B. „7,3,1“ |
| **absence_handed_in** | (user_id, absence_id), handed_in_at – eigene Markierung „abgegeben“; die Abwesenheiten selbst kommen live aus Untis (Cache) |
| user_settings.**excuse_deadline_days** | Frist in Tagen ab Gesundmeldung (1–30, Standard 7) |
| **moodle_account** | user_id (PK), base_url, token_enc (AES-GCM), moodle_user_id, full_name, site_name, connected_at – Aufgaben und Abgaben kommen live aus Moodle (Cache) |
| **push_subscription** | id, user_id, endpoint (unique), p256dh, auth, user_agent, last_success_at, failure_count |
| **push_log** | (user_id, dedupe_key), sent_at – verhindert doppelte Erinnerungen |
| user_settings.**push_*** | push_exams, push_excuses, push_moodle, push_timetable, push_chat, push_hour (6–21) |
| **gradebook** | id, classroom_id, owner_id, subject_code, title, grade_key („89,76,63,50“ = Prozent ab Note 1–4), show_average |
| **grade_category** | id, gradebook_id, name, weight (Prozent), position |
| **grade_column** | id, gradebook_id, category_id, name, kind, scale (`GRADE`/`POINTS`), max_points, weight, column_date, calendar_event_id, visible_to_students |
| **grade_entry** | (column_id, student_id), grade, points, absent, comment |
| **grade_final** | (gradebook_id, student_id), grade, comment – von der Lehrkraft festgelegte Note |
| **homework** | id, user_id, title, subject_code, due_date, notes, done_at |
| **chat_poll** | message_id (PK), question, multiple, anonymous, closed; **chat_poll_option** (id, message_id, text, position); **chat_poll_vote** (option_id, user_id) |
| user_settings.**ical_token** | geheimer Token für den Kalender-Abo-Link |
| **course** | id, school, school_year (Startjahr, 2026 = 2026/27), name, description, subject_code, color, owner_id, classroom_id |
| **course_member** | (course_id, user_id), role (`TEACHER`/`STUDENT`) – beim Anlegen aus der Klasse übernommen, bleibt über das Schuljahr hinaus |
| **course_section** | id, course_id, title, position, visible |
| **course_item** | id, course_id, section_id, kind (`FILE`/`ASSIGNMENT`/`TEXT`/`LINK`/`ANNOUNCEMENT`), title, description, url, position, visible (false = Entwurf), visible_from, due_at, allowed_types, max_mb, file_* (bei Dateien) |
| **course_completion** | student_id, item_id (gemeinsamer Primärschlüssel für abgehakte Materialien) |
| **course_submission** | id, item_id, student_id, submitted_at, status (`SUBMITTED`/`LATE`) – eine je Aufgabe und Person |
| **course_submission_file** | id, submission_id, original_name, content_type, size_bytes, storage_key |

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

### Stufe 2

| Methode | Pfad | Wer | Zweck |
|---|---|---|---|
| GET | `/api/classrooms` | alle | eigene Klassenräume (Admin: alle) mit ungelesen-Zähler |
| GET | `/api/classrooms/feed?limit=` | alle | neueste Ankündigungen aus allen eigenen Klassen |
| GET | `/api/classrooms/{id}` | Mitglieder | Details und eigene Rechte |
| GET | `/api/classrooms/{id}/members` | Mitglieder | Lehrkräfte, Klassensprecher:innen, Schüler:innen |
| PUT | `/api/classrooms/{id}/members/{userId}/role` | Lehrkraft | Klassensprecher:in ernennen/entfernen |
| POST | `/api/classrooms/{id}/seen` | Mitglieder | alles als gelesen markieren |
| GET/POST | `/api/classrooms/{id}/announcements` | lesen: alle, schreiben: Lehrkraft, Klassensprecher:in | Ankündigungen (POST als multipart mit `files`) |
| PUT/DELETE | `/api/announcements/{id}` | Verfasser:in / Lehrkraft | bearbeiten / löschen |
| PUT | `/api/announcements/{id}/pin` | Lehrkraft | anpinnen |
| POST | `/api/announcements/{id}/comments`, DELETE `/api/comments/{id}` | Mitglieder | Kommentare |
| GET | `/api/classrooms/{id}/files?folder=` | Mitglieder | Ordnerinhalt (`folder=attachments`: alle Anhänge) |
| POST | `/api/classrooms/{id}/files` | Mitglieder | Datei hochladen (multipart `file`, `folderId`) |
| POST | `/api/classrooms/{id}/folders`, DELETE `/api/folders/{id}` | Lehrkraft, Klassensprecher:in | Ordner |
| GET | `/api/files/{id}/content[?download=true]` | Mitglieder | Inhalt (nur PDF, Bilder, Text, Audio, Video inline) |
| DELETE | `/api/files/{id}` | Hochladende:r / Lehrkraft | Datei löschen |

Fremde Klassenräume antworten mit **404** (nicht 403), damit ihre IDs nicht erratbar sind.

### Stufe 3

| Methode | Pfad | Zweck |
|---|---|---|
| POST | `/api/chats/ws-ticket` | Einmal-Ticket für den WebSocket (30 s gültig) |
| GET | `/api/chats` | eigene Chats mit letzter Nachricht und ungelesen-Zähler (Klassenchats werden bei Bedarf angelegt) |
| GET | `/api/chats/contacts` | Personen, denen man schreiben darf |
| POST | `/api/chats/direct` | Einzelchat öffnen oder anlegen (`{ "userId": … }`) |
| GET | `/api/chats/{id}`, `/api/chats/{id}/messages?before=` | Chat, Nachrichten (40 pro Seite) und Lesestände |
| POST | `/api/chats/{id}/messages` | Nachricht senden (multipart: `body`, `files`) |
| POST | `/api/chats/{id}/read` | Lesestand setzen (`{ "lastReadId": … }`) |
| DELETE | `/api/chat-messages/{id}` | eigene Nachricht löschen |
| GET | `/api/chats/search?q=` | Volltextsuche (ab 2 Zeichen) in eigenen Chats |
| GET | `/api/chat-files/{id}/content` | Anhang (nur für Chat-Mitglieder) |
| WS | `/ws/chat?ticket=…` | Live-Ereignisse |

### Stufe 4

| Methode | Pfad | Zweck |
|---|---|---|
| GET | `/api/calendar?from=&to=` | Klassen- und private Termine plus Prüfungen aus Untis (max. 92 Tage) |
| GET | `/api/calendar/upcoming?days=` | kommende Termine mit „in X Tagen“ und `remindToday` |
| GET | `/api/calendar/options` | Klassen, in denen man eintragen darf, Fächer, Arten, Standard-Erinnerungen |
| POST/PUT/DELETE | `/api/calendar/events[/{id}]` | Termin anlegen, ändern, löschen |
| PUT | `/api/calendar/events/{id}/reminders` | eigene Erinnerungen (`{ "days": [7,3,1] }`, `null` = Standard) |

### Stufe 5

| Methode | Pfad | Zweck |
|---|---|---|
| GET | `/api/absences` | Abwesenheiten des Schuljahres mit Gesundmeldung, Frist, Resttagen und Zustand (nur Schüler:innen) |
| GET | `/api/absences/reminders` | offene und überfällige Entschuldigungen, nach Frist sortiert |
| POST/DELETE | `/api/absences/{id}/handed-in` | „abgegeben“ markieren bzw. zurücknehmen |

### Stufe 6

| Methode | Pfad | Zweck |
|---|---|---|
| GET | `/api/moodle/status` | Modus, verbunden?, Seite, Name |
| POST/DELETE | `/api/moodle/connect` | verbinden (`baseUrl` + `username`/`password` oder `token`; Demo: leer) bzw. trennen |
| GET | `/api/moodle/assignments` | Aufgaben mit Frist, Zustand, Resttagen (15-Minuten-Cache) |
| GET | `/api/moodle/assignments/{id}` | Beschreibung, eigene Dateien, Limits, Erklärung |
| POST | `/api/moodle/assignments/{id}/draft` | Dateien als Entwurf speichern (multipart `files`, ersetzt den Entwurf) |
| POST | `/api/moodle/assignments/{id}/submit` | endgültig abgeben – nur mit `{"confirmed": true}` (+ `acceptStatement`) |

### Stufe 7

| Methode | Pfad | Zweck |
|---|---|---|
| GET | `/api/push/config` | Push eingerichtet?, öffentlicher VAPID-Schlüssel, Anzahl eigener Geräte |
| POST | `/api/push/subscriptions` | Gerät anmelden (Format von `PushSubscription.toJSON()`) |
| POST | `/api/push/unsubscribe` | Gerät abmelden (`{ "endpoint": … }`) |
| POST | `/api/push/test` | Testnachricht an alle eigenen Geräte |
| GET/PUT | `/api/settings` (`push`) | Kategorien und Uhrzeit |

### Stufe 8

| Methode | Pfad | Zweck |
|---|---|---|
| GET/POST | `/api/gradebooks` | eigene Notenbücher / neues anlegen (`classroomId`, `subjectCode`, `title`) |
| GET | `/api/gradebooks/options` | Klassen (als Lehrkraft) und Fächer aus Untis |
| GET/PUT/DELETE | `/api/gradebooks/{id}` | ganze Tabelle mit Schnitten / Titel, Notenschlüssel, `showAverage` / löschen |
| POST, PUT/DELETE | `/api/gradebooks/{id}/categories`, `…/categories/{cid}` | Bereiche und Gewichtung |
| POST, PUT/DELETE | `/api/gradebooks/{id}/columns`, `…/columns/{colId}` | Leistungen |
| PUT | `/api/gradebooks/{id}/entries` | Noten speichern (Liste, leer = löschen) |
| PUT | `/api/gradebooks/{id}/final/{studentId}` | festgelegte Note |
| GET | `/api/gradebooks/{id}/events` | Kalendereinträge der Klasse, die noch keine Leistung sind |
| GET | `/api/gradebooks/{id}/export.csv` | Export für Excel |
| GET | `/api/grades/me` | eigene freigegebene Noten (Schüler:innen) |
| GET | `/api/absences/stats` | Fehlstunden pro Fach im laufenden Semester |
| GET/POST, PUT/DELETE | `/api/homework`, `/api/homework/{id}` | Hausübungen (`?all=true` inkl. erledigter) |
| GET | `/api/rooms/free?date=` | Raumintervalle, Tagesraster, Datenstand, Quelle und Schulzeitzone. Fehlende Raumpläne haben `known=false`. |
| POST | `/api/chats/{id}/polls` | Umfrage starten |
| POST | `/api/polls/{messageId}/vote`, `…/close` | abstimmen (Liste, leer = zurückziehen) / beenden |
| GET/POST/DELETE | `/api/ical` | Abo-Link anzeigen / neu erzeugen / löschen |
| GET | `/api/ical/feed/{token}.ics` | Kalender-Feed (ohne Login, nur mit Token) |

### Stufe 8b

| Methode | Pfad | Zweck |
|---|---|---|
| GET | `/api/courses?year=&q=` | Kurse eines Schuljahrs mit Reitern und offenen Aufgaben |
| GET | `/api/courses/options` | Klassen, in denen ich unterrichte |
| POST | `/api/courses` | Kurs anlegen (Lehrkraft), Teilnehmende aus der Klasse |
| GET/PUT/DELETE | `/api/courses/{id}` | Kursseite (je nach Rolle gefiltert) / ändern / löschen |
| POST | `/api/courses/{id}/enroll` | neue Schüler:innen der Klasse übernehmen |
| POST, PUT/DELETE | `/api/courses/{id}/sections`, `…/sections/{sid}` | Abschnitte |
| PUT | `/api/courses/{id}/sections/order`, `…/items/order` | Reihenfolge (Inhalte auch in andere Abschnitte) |
| POST | `/api/courses/{id}/sections/{sid}/items` | Aufgabe, Text oder Link |
| POST | `/api/courses/{id}/sections/{sid}/files` | Datei hochladen (multipart) |
| PUT/DELETE | `/api/courses/{id}/items/{iid}` | Inhalt ändern / löschen |
| GET | `/api/courses/{id}/items/{iid}/file` | Datei eines Inhalts |
| POST/DELETE | `/api/courses/{id}/items/{iid}/submission` | eigene Abgabe (multipart `files`) / zurückziehen |
| GET | `/api/courses/{id}/items/{iid}/submissions` | Abgabenliste (Lehrkraft) |
| GET | `/api/course-files/{fid}` | Datei einer Abgabe (Lehrkraft oder eigene) |
| GET | `/api/courses/assignments` | Sichtbare Kursaufgaben mit dem persönlichen Abgabestatus |
| PUT | `/api/courses/{id}/items/{iid}/completion` | Lernmaterial für die angemeldete Person abhaken oder wieder öffnen |
| GET | `/api/courses/upcoming`, `/api/courses/recent-files` | für „Heute“ |
| GET | `/api/timetable/element?type=klasse\|lehrer\|raum&name=&from=&to=` | fremder Stundenplan (15 min Cache je Woche und Element) |

## Klassenräume (Stufe 2)

- **Mitgliedschaft:** `ClassroomSync` läuft nach jedem Untis-Login. Schüler:innen landen im Raum ihrer Untis-Klasse; wechselt die Klasse, wechselt der Raum. Lehrkräfte kommen in alle Klassen, die sie laut Stundenplan in den nächsten vier Wochen unterrichten. Untis gibt Schülerkonten keine Klassenlisten, daher erscheinen Mitglieder im echten Modus erst nach ihrem ersten Login. Im Demo-Modus legt `MockSeeder` vollständige Klassenlisten an.
- **Rechte** (`ClassroomAccess`):

  | | Lehrkraft / Admin | Klassensprecher:in | Schüler:in |
  |---|---|---|---|
  | lesen, kommentieren, Dateien hochladen | ✓ | ✓ | ✓ |
  | Ankündigungen schreiben, Ordner anlegen | ✓ | ✓ | – |
  | anpinnen, fremde Inhalte löschen, Klassensprecher:innen ernennen | ✓ | – | – |

- **Dateien:** liegen unter einem zufälligen UUID-Namen in `FILES_DIR` (Docker-Volume `files-data`), der Originalname steht nur in der Datenbank. Platte und Datenbank bleiben konsistent: neue Dateien werden bei einem Rollback wieder entfernt, gelöschte erst nach dem Commit. Ausgeliefert wird mit `X-Content-Type-Options: nosniff`; im Browser angezeigt werden nur PDF, Bilder (ohne SVG), Text, Audio und Video, alles andere wird heruntergeladen.

## Chats (Stufe 3)

```
Client ──POST /api/chats/ws-ticket──► Backend (Ticket, 30 s, einmalig)
Client ──WS /ws/chat?ticket=…───────► ChatSocket ──► ChatHub (Verbindungen je Person)
Client ──POST /api/chats/{id}/messages► ChatResource ──(nach Commit)──► ChatHub ──► alle Mitglieder
```

- **Senden per REST, Empfangen per WebSocket.** Validierung, Anhänge und Rechte laufen über die normale REST-API; der Socket verteilt nur Ereignisse: `message`, `message-deleted`, `read`, `typing`, `chat`. Vom Client nimmt er nur `typing` an.
- **Anmeldung am Socket:** Browser können beim WebSocket keinen `Authorization`-Header setzen. Statt das JWT in die URL zu schreiben (landet in Logs), holt der Client ein Einmal-Ticket. Ungültige Tickets schließen die Verbindung mit Code 4401.
- **Ereignisse erst nach dem Commit:** `ChatHub.sendAfterCommit` hängt sich an die Transaktion, damit niemand eine Nachricht sieht, die dann doch nicht gespeichert wurde.
- **Wiederverbinden:** Der Client verbindet sich mit wachsender Pause neu (1 s bis 30 s) und lädt danach Liste und offenen Chat nach. Der Server pingt alle 30 s, nginx hält die Verbindung bis zu 1 h offen.
- **Skalierung:** Die Verbindungen liegen im Speicher einer Backend-Instanz. Für mehrere Instanzen bräuchte es einen Pub/Sub-Kanal (z. B. PostgreSQL `LISTEN/NOTIFY`).
- **Datenschutz:** Admin-Konten nehmen nicht an Chats teil und können sie nicht lesen.

## Kalender (Stufe 4)

- **Quellen:** in SchoolHub eingetragene Termine (Klasse oder privat) und Prüfungen aus dem Untis-Stundenplan (`lstype = ex`). Untis-Prüfungen sind nur lesbar und fallen weg, sobald die Klasse für dasselbe Fach am selben Tag selbst einen Termin einträgt.
- **Rechte:** Klassentermine sehen alle Mitglieder; eintragen dürfen Lehrkräfte und Klassensprecher:innen; ändern und löschen die Person, die eingetragen hat, sowie Lehrkräfte der Klasse. Private Termine sieht nur ihr:e Besitzer:in (fremde → 404).
- **Erinnerungen:** pro Person Standard-Tage (Einstellungen) oder eigene Tage je Termin. `/api/calendar/upcoming` meldet `remindToday`, wenn heute einer dieser Tage ist. In Stufe 7 verschickt der Quarkus-Scheduler daraus Web-Push-Nachrichten.
- **Stundenplan:** `TimetableService` hängt passende Klassentermine (gleicher Tag, gleiches Fach, Uhrzeit überschneidet sich) als `eventTitle`/`eventKind` an die Stunde.

## Abwesenheiten (Stufe 5)

- **Quelle:** `GET /WebUntis/api/classreg/absences/students?studentId=…&startDate=…&endDate=…&excuseStatusId=-1` mit der Sitzung aus `authenticate` bzw. dem Secret-Login. Nicht offiziell dokumentiert; mit WireMock getestet. Lehrkräfte und Admins bekommen `supported: false`.
- **Fristen** (`ExcuseRules`): Gesundmeldung = nächster Werktag nach dem letzten Fehltag (kurze Abwesenheit, d. h. ein Tag und Ende vor 13 Uhr: derselbe Tag). Frist = Gesundmeldung + `excuse_deadline_days` Kalendertage. Zustände: `ONGOING` → `OPEN` → `OVERDUE`; `HANDED_IN` (eigene Markierung) und `EXCUSED` (laut Untis) beenden die Erinnerung.
- **Stufe 7** schickt aus `/api/absences/reminders` tägliche Push-Erinnerungen.

## Moodle (Stufe 6)

- **Schnittstelle:** Moodle-Web-Services wie in der Moodle-App: Token über `/login/token.php?service=moodle_mobile_app`, dann `core_webservice_get_site_info`, `core_enrol_get_users_courses`, `mod_assign_get_assignments`, `mod_assign_get_submission_status`, Upload über `/webservice/upload.php` in den Entwurfsbereich, `mod_assign_save_submission`, `mod_assign_submit_for_grading`.
- **Anmeldung:** Das Passwort wird nicht gespeichert, nur der Token (verschlüsselt). Bei Microsoft-Login kopiert man den Schlüssel aus Moodle (Profil → Einstellungen → Sicherheitsschlüssel).
- **Abgeben in zwei Schritten:** Hochladen speichert einen Entwurf; die endgültige Abgabe verlangt im Backend `confirmed: true` und im Frontend einen Dialog mit Häkchen (plus Eigenständigkeitserklärung, falls die Aufgabe sie fordert).
- **Cache:** Aufgabenliste inkl. Abgabestand höchstens alle 15 Minuten; nach eigenem Upload oder Abgabe sofort neu.
- **Kalender:** Fristen erscheinen als Quelle `MOODLE`; bereits abgegebene sind als `done` markiert und erinnern nicht mehr.

## Push & PWA (Stufe 7)

```
Scheduler (jede volle Stunde) ──► ReminderJob ──► Kalender, Abwesenheiten, Stundenplan, Moodle
                                        │  push_log (einmalig je Nachricht)
                                        ▼
                                   PushService ──► WebPushCrypto (RFC 8291) + VAPID (RFC 8292)
                                        │
                                        ▼
                     Push-Dienst des Browsers (FCM, Mozilla, Apple) ──► Service Worker ──► Benachrichtigung
```

- **Verschlüsselung:** eigene Umsetzung mit JDK-Kryptografie (ECDH P-256, HKDF-SHA256, AES-128-GCM), geprüft mit dem Testvektor aus RFC 8291. Der Push-Dienst sieht nur verschlüsselte Daten.
- **VAPID:** ES256-JWT mit `aud` = Push-Dienst, 12 h gültig. Schlüssel aus `.env` (`scripts/setup-vapid.sh`); fehlen sie, ist Push im Betrieb aus.
- **Schutz:** Endpunkte nur von bekannten Push-Diensten (Allowlist, HTTPS). Antwortet ein Dienst mit 404/410, wird das Abo gelöscht; nach 10 Fehlschlägen in Folge ebenfalls.
- **Inhalt:** im Format des Angular-Service-Workers (`notification` + `onActionClick`), Antippen öffnet die passende Seite (z. B. `/abwesenheiten`).
- **Chat:** Push nur an Mitglieder ohne offene WebSocket-Verbindung; gleiche Chats ersetzen ihre Benachrichtigung (`tag`).
- **PWA:** `@angular/service-worker`. App-Shell wird vorab geladen; `/api/today`, `/api/timetable*`, `/api/calendar*`, `/api/settings`, `/api/auth/me` nach „Netz zuerst, sonst Cache“ (14 Tage). nginx liefert `ngsw-worker.js`, `ngsw.json` und das Manifest ohne Cache aus. Beim Abmelden werden Daten-Caches und Push-Abo des Geräts entfernt.

## Notenbuch & Extras (Stufe 8)

- **Berechnung:** Punkte → Note über den Notenschlüssel; je Bereich gewichteter Schnitt der Leistungen; Gesamtschnitt = gewichteter Schnitt der Bereiche, die schon Noten haben (Gewichte müssen nicht 100 ergeben). Vorschlag rundet x,5 zugunsten der Schüler:innen. `GradeCalculator` (Java) und `shared/grades.ts` (Notenrechner im Browser) folgen denselben Regeln.
- **Rechte:** Nur die Lehrkraft, die das Notenbuch angelegt hat, sieht und ändert es (sie muss Lehrkraft im Klassenraum sein). Schüler:innen bekommen nur eigene Noten aus freigegebenen Leistungen, Schnitt und Vorschlag nur bei `showAverage`.
- **Fehlstunden-Ampel:** gehaltene Stunden aus dem Stundenplan (ohne Entfall), versäumte aus den Abwesenheiten, jeweils pro Fach im laufenden Semester.
- **Freie Räume:** Real: Untis-Stundenplan je Raum (Typ 4), gecacht; Mock: aus allen Klassenplänen. Fehlt das Recht in Untis, kommt `403 NO_RIGHT`.
- **Umfragen:** eine Chatnachricht mit angehängter Umfrage. Änderungen gehen per WebSocket als `poll`-Ereignis an alle; die eigenen Stimmen kommen nur in der eigenen Antwort mit.
- **iCal:** RFC 5545, Zeiten in UTC, Text maskiert, Zeilen nach 75 Byte gefaltet. Der Token ist 24 Byte zufällig (SecureRandom); neu erzeugen macht den alten Link ungültig.

## Kurse (Stufe 8b)

- **Rechte** prüft `CourseService` in jeder Methode: Lehrkraft des Kurses (oder Admin) sieht und bearbeitet alles; Schüler:innen sehen nur freigegebene Inhalte (`visible` und `visible_from` erreicht) in sichtbaren Abschnitten und nur die eigene Abgabe. Fremde Kurse und versteckte Inhalte liefern 404, Bearbeiten durch Schüler:innen 403. Löschen darf nur, wer den Kurs angelegt hat.
- **Schuljahr:** beginnt im September (`SchoolYear`). Reiter für Schüler:innen aus dem Jahrgang im Klassennamen (4BHITM → „1. Jahr“ bis „4. Jahr“), für Lehrkräfte die Schuljahre mit Kursen.
- **Abgaben:** bis 10 Dateien, Typ und Größe werden vor dem Speichern geprüft; eine neue Abgabe ersetzt die alte. Nach der Frist: Status `LATE`, Zurückziehen nicht mehr möglich.
- **Dateien** liegen hinter dem Interface `BlobStore` (heute `FileStorage` auf der Platte). Gelöschte Inhalte entfernen ihre Dateien erst nach erfolgreichem Commit.
- **Stundenplan anderer:** `UntisGateway.elementTimetable` (Real: `getTimetable` mit Elementtyp 1/2/4, Mock: aus allen Klassenplänen). Darf das Konto einen Plan nicht sehen, kommt `403 NO_RIGHT`.

## Sicherheit

- JWT mit HS256. Der Schlüssel `JWT_SECRET` (Base64URL, ≥ 32 Byte) steht in `.env`, Laufzeit 8 h. smallrye-jwt bekommt ihn als JWK (`{"kty":"oct","k":…}`).
- CORS ist in Produktion aus: nginx liefert Frontend und API unter derselben Adresse aus.
- Passwörter lokaler Konten mit BCrypt.
- Untis-Zugangsdaten AES-GCM-verschlüsselt, nie im Frontend oder in Logs.
- Alle Secrets ausschließlich in `.env`.
