import { Lesson } from '../core/api.types';

/** Lehrkraft-Zeile, z. B. "WAG statt HUB". */
export function teacherLine(l: Lesson, long = false): string {
  return l.teachers
    .map((t) => {
      const name = long ? t.name : t.code;
      return t.originalCode ? `${name} statt ${t.originalCode}` : name;
    })
    .join(', ');
}

export function roomLine(l: Lesson): string {
  return l.rooms.map((r) => (r.originalCode ? `${r.code} statt ${r.originalCode}` : r.code)).join(', ');
}

/** Kurzer Satz zur Änderung, z. B. für die "Heute"-Seite. */
export function changeSentence(l: Lesson): string {
  switch (l.status) {
    case 'CANCELLED':
      return l.info ? `Entfällt: ${l.info}` : 'Entfällt';
    case 'SUBSTITUTION': {
      const t = l.teachers.find((x) => x.originalCode);
      return t ? `${t.name} vertritt ${t.originalCode}` : (l.substText ?? 'Vertretung');
    }
    case 'ROOM_CHANGE': {
      const r = l.rooms.find((x) => x.originalCode);
      return r ? `Neuer Raum: ${r.code} statt ${r.originalCode}` : 'Raumänderung';
    }
    case 'EXAM':
      return l.lessonText ?? 'Prüfung';
    default:
      return '';
  }
}
