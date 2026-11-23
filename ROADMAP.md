# SchoolHub – Roadmap

SchoolHub vereint Stundenplan (WebUntis), Kommunikation (wie Teams) und Lernplattform (Moodle) in einer App für Schüler:innen und Lehrkräfte.
Jede Stufe endet mit einem lauffähigen, vorführbaren Stand (Mock-Modus inklusive) und eigenen Tests.

Legende: ⬜ offen · 🟨 in Arbeit · ✅ fertig

---

## Stufe 1 – Fundament, Login, Stundenplan ✅

**Ziel:** App startet mit `docker compose up`, man meldet sich an und sieht seinen Tag und seinen Stundenplan.

- [x] Projektgerüst: `frontend/` (Angular, Standalone, Signals), `backend/` (Quarkus), `docker-compose.yml`, `.env` / `.env.example`
- [x] PostgreSQL + Flyway-Migrationen, Hibernate ORM mit Panache
- [x] Login mit JWT (SmallRye JWT), Rollen `SCHUELER`, `LEHRER`, `ADMIN`
  - Login mit Untis-Zugangsdaten (Benutzername/Passwort) **oder** Untis-Secret (OTP, für Schulen mit Microsoft-Login)
  - Lokales Admin-Konto aus `.env`
  - Mock-Modus: Demo-Konten (Schüler, Lehrer, Admin) mit einem Klick
- [x] Untis-Anbindung über die JSON-RPC-API: `authenticate`, `getTimetable`, `getSubjects`, `getTeachers`, `getRooms`, `logout`
  - Caching: höchstens alle 15 Minuten pro Benutzer und Woche
  - Untis-Zugangsdaten verschlüsselt (AES-GCM) in der DB
- [x] Mock-Modus (`UNTIS_MODE=mock`): HTL-ähnliche Schule, Klassen (z. B. 4BHITM), Lehrkräfte, Schüler, Stundenplan mit Vertretungen, Entfällen, Raumänderungen
- [x] „Heute“-Startseite: aktuelle/nächste Stunde mit Countdown, Tagesübersicht, Hinweise auf Vertretungen/Entfall
- [x] Stundenplan: Wochen- und Tagesansicht, Farben pro Fach, Notizen zu Stunden, Vertretung/Entfall hervorgehoben
- [x] Navigation: Seitenleiste (Desktop), Leiste unten (Handy), Befehlspalette mit `Cmd/Strg + K`
- [x] Design-System (eigene CSS-Variablen), Dark Mode (System + manuell), responsive
- [x] Backend-Tests (Auth, Untis-Client, Cache, Mock, Timetable-Mapping, Endpunkte)
- [x] README mit Setup, Architektur, Screenshot-Platzhaltern

## Stufe 2 – Klassenräume ✅

- [x] Klassenräume automatisch aus Untis-Klassen (Schüler:innen + Lehrkräfte der Klasse, Klassenvorstand)
  - Echter Modus: Schüler:innen kommen beim ersten Login in den Raum ihrer Klasse, Lehrkräfte in alle Klassen ihres Stundenplans (nächste 4 Wochen)
  - Demo-Modus: vollständige Klassenlisten, Klassenvorstand und Klassensprecher:in
- [x] Ankündigungen: Lehrkräfte und Klassensprecher:innen posten, alle lesen; Anpinnen, Bearbeiten, Löschen, Anhänge (bis 5), Kommentare
- [x] Gelesen-Stand pro Person, „neu“-Markierung, Zähler in der Navigation, „Neu in deinen Klassen“ auf der Startseite
- [x] Dateiablage pro Klassenraum: Ordner (3 Ebenen), Upload per Knopf oder Drag & Drop mit Fortschritt, Vorschau für PDF, Bilder, Text, Audio, Video
- [x] Rollen im Klassenraum: Lehrkraft, Klassensprecher:in, Schüler:in; Lehrkräfte ernennen Klassensprecher:innen
- [x] Speicherung im Docker-Volume, Limit pro Datei (`FILES_MAX_MB`), sichere Auslieferung (kein HTML/SVG im Browser)

## Stufe 3 – Chats (WebSockets) ✅

- [x] Klassen-Gruppenchat (automatisch je Klassenraum) und Einzelchats (Schüler↔Lehrer, Schüler↔Schüler, Lehrer↔Lehrer)
  - Einzelchats mit allen, die eine Klasse mit dir teilen; Lehrkräfte erreichen alle Lehrkräfte der Schule
- [x] Echtzeit über Quarkus WebSockets Next; Anmeldung am Socket per Einmal-Ticket (kein JWT in der URL)
- [x] Gelesen-Status („Zugestellt“, „Gelesen“, „Gelesen von 5“), Tipp-Anzeige, Online-Punkt, ungelesen-Zähler in Navigation und Tab-Titel
- [x] Dateianhänge (Bilder als Vorschau im Verlauf), eigene Nachrichten löschen, Nachrichten-Suche über alle eigenen Chats
- [x] Automatisches Wiederverbinden mit Nachladen verpasster Nachrichten

## Stufe 4 – Prüfungskalender & Termine ✅

- [x] Kalender pro Klasse: Schularbeiten, Tests, Abgaben, Termine (anlegen: Lehrkräfte + Klassensprecher:innen; ändern: wer eingetragen hat + Lehrkräfte der Klasse)
- [x] Private Termine (nur für einen selbst sichtbar)
- [x] Prüfungen aus dem Untis-Stundenplan erscheinen automatisch (ohne Doppelte, wenn die Klasse sie selbst einträgt)
- [x] Erinnerungen frei einstellbar: Standard in den Einstellungen (z. B. 7 / 3 / 1 Tage vorher), pro Termin änderbar
  - Bis Stufe 7 (Web-Push) erscheinen fällige Erinnerungen auf der „Heute“-Seite
- [x] Monats-, Wochen- und Listenansicht, Filter nach Art; Prüfungen im Stundenplan markiert
- [x] „Demnächst“ auf der Startseite; am Handy neue „Mehr“-Seite für Klassen, Suche und Einstellungen

## Stufe 5 – Abwesenheiten & Entschuldigungen ✅

- [x] Abwesenheiten aus Untis (Web-Klassenbuch, über den 15-Minuten-Cache) inkl. Mock-Daten relativ zu heute
- [x] Entschuldigungsfrist einstellbar (Standard 7 Tage ab Gesundmeldung)
  - Gesundmeldung = nächster Schultag; bei kurzen Abwesenheiten (ein Tag, endet vor 13 Uhr) derselbe Tag
- [x] Hinweis „Noch 5 Tage: Entschuldigung abgeben“ auf „Heute“ und Zähler in der Navigation; verschwindet, sobald entschuldigt
- [x] Eigene Markierung „Abgegeben“, bis Untis die Entschuldigung verbucht (rückgängig machbar)
- [x] Übersicht des Schuljahres nach Monaten und druckbare Vorlage für die schriftliche Entschuldigung

## Stufe 6 – Moodle-Anbindung ✅

- [x] Verbindung über die Moodle-Web-Services (wie die Moodle-App): Benutzername/Passwort oder Sicherheitsschlüssel (für Microsoft-Login)
- [x] Aufgaben aller Kurse mit Frist und eigenem Stand: offen, Entwurf, überfällig, abgegeben, bewertet
- [x] Fristen im Kalender und unter „Demnächst“ auf der Startseite
- [x] Dateien direkt hochladen (Entwurf) und endgültig abgeben – nur nach Bestätigungsdialog, inkl. Eigenständigkeitserklärung, falls Moodle sie verlangt
- [x] Mock-Modus mit Demo-Kursen der 4BHITM (`MOODLE_MODE=mock`)

## Stufe 7 – Benachrichtigungen & PWA ✅

- [x] PWA: Manifest, eigene Icons (auch „maskable“ und Apple), Service Worker, installierbar, Kurzbefehle
- [x] Offline: Heute, Stundenplan und Kalender zeigen den zuletzt geladenen Stand; Hinweis „Du bist offline“
- [x] Hinweis bei neuer Version mit „Jetzt neu laden“
- [x] Web-Push mit eigener Umsetzung von RFC 8291 (Verschlüsselung) und RFC 8292 (VAPID), Schlüssel in `.env`
- [x] Quarkus Scheduler: stündlich, je Person zur gewählten Uhrzeit (Standard 17 Uhr): Prüfungen/Termine, Moodle-Abgaben,
      Entschuldigungsfristen, Stundenplan-Änderungen für den nächsten Schultag – jede Nachricht nur einmal
- [x] Chat-Nachrichten als Push, wenn die App nicht offen ist
- [x] Einstellungen pro Kategorie und Gerät, Testnachricht; beim Abmelden werden Push-Abo und Offline-Daten des Geräts gelöscht

## Stufe 8 – Notenbuch & Extras ✅

- [x] Notenbuch für Lehrkräfte pro Klasse und Fach, ersetzt die Excel-Liste
  - Bereiche mit Gewichtung (Start: Schularbeiten 50 %, Tests und Abgaben 30 %, Mitarbeit 20 %), frei änderbar und erweiterbar
  - Leistungen als Note (1–5, auch 2,5) oder Punkte mit Notenschlüssel; einzeln gewichtbar (z. B. zählt doppelt)
  - Leistungen direkt aus dem Klassenkalender übernehmen (Schularbeit, Test, Abgabe)
  - Tabelle wie ein Notenheft: Tastatur (Enter, Pfeile), speichert sofort, `f` = gefehlt (zählt nicht)
  - Schnitt je Bereich, Gesamtschnitt, Notenvorschlag (x,5 zugunsten), eigene Note pro Schüler:in, Klassenschnitt
  - Freigabe pro Leistung: Schüler:innen sehen nur ihre eigenen freigegebenen Noten, Schnitt nur wenn erlaubt
  - Export als CSV für Excel (Semikolon, Dezimalkomma, Schutz vor Formel-Injektion)
- [x] „Meine Noten“ mit Notenrechner („Was brauche ich bei der SA für eine 2?“) und „Was wäre, wenn“
- [x] Fehlstunden-Ampel pro Fach und Semester (gelb ab 15 %, rot ab 25 %, Grenze 30 %)
- [x] Hausübungs-Tracker mit Erinnerung am Vorabend per Push und Abschnitt auf „Heute“
- [x] Freie Räume finden (aus der Untis-Raumbelegung, pro Stunde filterbar)
- [x] Umfragen im Chat (eine oder mehrere Antworten, anonym möglich, live, beendbar)
- [x] iCal-Abo-Link (Stundenplan der nächsten Wochen und Termine), neu erzeugbar und löschbar

## Stufe 8b – Kurse & Stundenplan-Ansichten ✅

- [x] Kurse im Moodle-Aufbau: Kurs → Abschnitte → Inhalte (Datei, Aufgabe, Text, Link) → Abgaben
  - Schuljahr-Reiter (Schüler:innen: „1. Jahr“ bis aktueller Jahrgang, Lehrkräfte: Schuljahre), Suche, Kacheln
  - Abschnitte aufklappbar, Navigation links (am Handy ausklappbar), Brotkrümel, Deep Links (`?abschnitt=`, `?inhalt=`, `?abgaben=`)
  - Abgabe per Ziehen oder Auswahl, Prüfung von Typ, Größe und Anzahl (Browser und Backend), Bestätigung, Zurückziehen bis zur Frist
  - Lehrkraft: Bearbeiten-Schalter, Abschnitte/Inhalte anlegen, umbenennen, per Ziehen oder Pfeilen sortieren, Entwurf / freigegeben / „freigeben ab“, Abgabenliste mit Download
  - Rechte im Backend: Schüler:innen sehen keine Entwürfe, keine fremden Abgaben; fremde Kurse liefern 404
  - „Heute“: nächste Abgaben und neue Dateien aus Kursen; Stunden-Detail zeigt fällige Kurs-Aufgaben im Fach
- [x] Stundenplan: „Stundenplan wechseln“ zu Klasse, Lehrkraft oder Raum (Suche, Vorschläge, zuletzt angesehen), mehrere Räume gleichzeitig, freie Stunden im Raumplan markiert, Datumsauswahl, alles als URL (`?typ=raum&name=LAB1,LAB2&datum=…`)
- [x] Freie Räume mit teilbarem Link (`?datum=…&stunde=…`) und Sprung zum Raumplan
- [ ] Offen: zwei Pläne nebeneinander vergleichen, Filter nach Gebäude/Stockwerk (Untis liefert dazu keine Daten), Import aus Moodle

## Stufe 9 – Feinschliff & Veröffentlichung ⬜

- [ ] E2E-Tests (Playwright), Barrierefreiheit (WCAG AA), Performance
- [ ] Screenshots / Demo-GIF für README
- [ ] GitHub-Repository + CI (erst nach Rückfrage)
- [ ] Optional: Deployment-Anleitung

---

## Offene Risiken

| Thema | Risiko | Umgang |
|---|---|---|
| Untis-Rechte | Schülerkonten dürfen `getTeachers` / `getRooms` oft nicht aufrufen (Fehler `-8509`). | Fehler abfangen, Lehrkräfte/Räume aus den Elementen des Stundenplans ableiten. |
| Microsoft-Login | Kein Passwort vorhanden. | Login per Untis-Secret (in der Untis-App unter Profil → Freigaben → „Anzeigen“ erhältlich), daraus OTP. Mit WireMock getestet, noch nicht gegen echtes Untis. |
| Abwesenheiten | Nicht Teil der öffentlichen JSON-RPC-API. | `/WebUntis/api/classreg/absences/students` mit derselben Sitzung; mit WireMock getestet, noch nicht gegen echtes Untis. Mock-Modus als Fallback. |
| Moodle | Schule muss den Web-Service für die Moodle-App aktiviert haben; bei Microsoft-Login kein Passwort. | Anmeldung per Sicherheitsschlüssel, Mock-Modus, klare Fehlermeldung. Mit WireMock getestet, noch nicht gegen echtes Moodle. |
