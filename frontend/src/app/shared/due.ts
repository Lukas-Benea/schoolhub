import { CourseAssignmentState } from '../core/api.types';

const DAY = new Intl.DateTimeFormat('de-AT', { weekday: 'short', day: 'numeric', month: 'numeric' });
const TIME = new Intl.DateTimeFormat('de-AT', { hour: '2-digit', minute: '2-digit' });

/** "Mo 23.11., 23:59" */
export function dueLabel(iso: string): string {
  const d = new Date(iso);
  return `${DAY.format(d).replace('.,', '').replace(/\.$/, '')}., ${TIME.format(d)}`;
}

/** Relative Angabe zur Frist: "heute", "morgen", "in 3 Tagen", "seit 2 Tagen überfällig". */
export function dueRelative(iso: string, now = new Date()): string {
  const due = new Date(iso);
  const startOf = (d: Date) => new Date(d.getFullYear(), d.getMonth(), d.getDate()).getTime();
  const days = Math.round((startOf(due) - startOf(now)) / 86_400_000);
  if (due.getTime() < now.getTime()) {
    if (days === 0) return 'heute abgelaufen';
    return days === -1 ? 'seit gestern überfällig' : `seit ${-days} Tagen überfällig`;
  }
  if (days === 0) {
    const mins = Math.round((due.getTime() - now.getTime()) / 60_000);
    return mins < 60 ? `in ${mins} Min.` : `heute, ${TIME.format(due)}`;
  }
  if (days === 1) return 'morgen';
  return `in ${days} Tagen`;
}

export const STATE_LABEL: Record<CourseAssignmentState, string> = {
  OPEN: 'Offen',
  SUBMITTED: 'Abgegeben',
  LATE: 'Zu spät abgegeben',
  OVERDUE: 'Überfällig',
};

/** Prüft Dateien vor dem Hochladen (dieselben Regeln wie im Backend). Liefert eine Fehlermeldung oder null. */
export function checkUpload(files: File[], allowed: string[], maxMb: number, maxFiles = 10): string | null {
  if (!files.length) return 'Bitte mindestens eine Datei auswählen.';
  if (files.length > maxFiles) return `Höchstens ${maxFiles} Dateien pro Abgabe.`;
  for (const f of files) {
    const ext = f.name.includes('.') ? f.name.split('.').pop()!.toLowerCase() : '';
    if (allowed.length && !allowed.includes(ext)) return `„${f.name}“ hat den falschen Dateityp. Erlaubt: ${allowed.join(', ')}.`;
    if (f.size > maxMb * 1024 * 1024) return `„${f.name}“ ist größer als ${maxMb} MB.`;
  }
  return null;
}
