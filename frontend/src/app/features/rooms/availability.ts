import { FreeRooms } from '../../core/api.types';
import { minutesOf } from '../../core/dates';

export type Availability = 'Frei' | 'Belegt' | 'Unbekannt';
export interface Window { start: number; end: number; }

export function availability(room: FreeRooms['rooms'][number], window: Window) {
  if (!room.known) return { status: 'Unbekannt' as Availability, next: null };
  const intervals = room.intervals.map(i => ({ start: minutesOf(i.start), end: minutesOf(i.end) }))
    .sort((a, b) => a.start - b.start);
  const clash = intervals.find(i => i.start < window.end && i.end > window.start);
  if (!clash) return { status: 'Frei' as Availability, next: null };
  // Frühester Start, an dem das gesamte gewählte Zeitfenster Platz hat.
  let start = window.start;
  const duration = window.end - window.start;
  for (const i of intervals) {
    if (i.start >= start + duration) break;
    if (i.end > start) start = i.end;
  }
  return { status: 'Belegt' as Availability, next: start + duration <= 1440 ? start : null };
}

export function clockLabel(minutes: number): string {
  return [Math.floor(minutes / 60), minutes % 60].map(n => String(n).padStart(2, '0')).join(':');
}
