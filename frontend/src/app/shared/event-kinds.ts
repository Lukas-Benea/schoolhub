import { EventKind } from '../core/api.types';

/** Farbe und Kurzlabel je Terminart – überall gleich verwendet. */
export const KIND_STYLE: Record<EventKind, { color: string; soft: string; short: string; label: string }> = {
  SCHULARBEIT: { color: 'var(--cancel)', soft: 'var(--cancel-soft)', short: 'SA', label: 'Schularbeit' },
  TEST: { color: 'var(--exam)', soft: 'var(--exam-soft)', short: 'Test', label: 'Test' },
  ABGABE: { color: 'var(--room)', soft: 'var(--room-soft)', short: 'Abgabe', label: 'Abgabe' },
  TERMIN: { color: 'var(--accent)', soft: 'var(--accent-soft)', short: 'Termin', label: 'Termin' },
};

/** Auswahl für Erinnerungen. */
export const REMINDER_CHOICES: { days: number; label: string }[] = [
  { days: 14, label: '2 Wochen' },
  { days: 7, label: '1 Woche' },
  { days: 3, label: '3 Tage' },
  { days: 2, label: '2 Tage' },
  { days: 1, label: '1 Tag' },
  { days: 0, label: 'Am Tag' },
];

export function reminderText(days: number[]): string {
  if (!days.length) return 'Keine Erinnerung';
  const label = (d: number) => REMINDER_CHOICES.find((c) => c.days === d)?.label ?? `${d} Tage`;
  const before = days.filter((d) => d > 0).map(label);
  const parts = before.length ? `${before.join(', ')} vorher` : '';
  if (!days.includes(0)) return parts;
  return parts ? `${parts} und am Tag` : 'Am Tag selbst';
}

export function untilText(days: number): string {
  if (days === 0) return 'Heute';
  if (days === 1) return 'Morgen';
  if (days < 7) return `In ${days} Tagen`;
  if (days === 7) return 'In einer Woche';
  if (days < 14) return `In ${days} Tagen`;
  return `In ${Math.round(days / 7)} Wochen`;
}
