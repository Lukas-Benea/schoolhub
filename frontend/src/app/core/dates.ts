/** Datums-Hilfen ohne Zeitzonen-Fallen: gerechnet wird mit lokalen Kalendertagen (yyyy-MM-dd). */

export function isoDate(d: Date): string {
  const y = d.getFullYear();
  const m = String(d.getMonth() + 1).padStart(2, '0');
  const day = String(d.getDate()).padStart(2, '0');
  return `${y}-${m}-${day}`;
}

export function parseIso(s: string): Date {
  const [y, m, d] = s.split('-').map(Number);
  return new Date(y, m - 1, d);
}

export function addDays(s: string, days: number): string {
  const d = parseIso(s);
  d.setDate(d.getDate() + days);
  return isoDate(d);
}

export function mondayOf(s: string): string {
  const d = parseIso(s);
  const dow = (d.getDay() + 6) % 7; // Mo = 0
  d.setDate(d.getDate() - dow);
  return isoDate(d);
}

export function todayIso(): string {
  return isoDate(new Date());
}

/** "08:00:00" → "08:00" */
export function hm(t: string | null | undefined): string {
  return t ? t.slice(0, 5) : '';
}

export function minutesOf(t: string): number {
  const [h, m] = t.split(':').map(Number);
  return h * 60 + m;
}

const WEEKDAY = new Intl.DateTimeFormat('de-AT', { weekday: 'long' });
const WEEKDAY_SHORT = new Intl.DateTimeFormat('de-AT', { weekday: 'short' });
const DAY_MONTH = new Intl.DateTimeFormat('de-AT', { day: 'numeric', month: 'long' });
const DAY_MONTH_SHORT = new Intl.DateTimeFormat('de-AT', { day: 'numeric', month: 'numeric' });

export const fmt = {
  weekday: (s: string) => WEEKDAY.format(parseIso(s)),
  weekdayShort: (s: string) => WEEKDAY_SHORT.format(parseIso(s)).replace('.', ''),
  dayMonth: (s: string) => DAY_MONTH.format(parseIso(s)),
  dayMonthShort: (s: string) => DAY_MONTH_SHORT.format(parseIso(s)),
  long: (s: string) => `${WEEKDAY.format(parseIso(s))}, ${DAY_MONTH.format(parseIso(s))}`,
};

/** ISO-Kalenderwoche. */
export function isoWeek(s: string): number {
  const d = parseIso(s);
  const target = new Date(d.valueOf());
  const dayNr = (d.getDay() + 6) % 7;
  target.setDate(target.getDate() - dayNr + 3);
  const firstThursday = new Date(target.getFullYear(), 0, 4);
  const diff = (target.valueOf() - firstThursday.valueOf()) / 86400000;
  return 1 + Math.round((diff - 3 + ((firstThursday.getDay() + 6) % 7)) / 7);
}

/** Relativ: "in 12 Min.", "in 1 Std. 5 Min." */
export function relativeMinutes(mins: number): string {
  if (mins <= 0) return 'jetzt';
  if (mins < 60) return `in ${mins} Min.`;
  const h = Math.floor(mins / 60);
  const m = mins % 60;
  return m ? `in ${h} Std. ${m} Min.` : `in ${h} Std.`;
}

const SHORT_DATE = new Intl.DateTimeFormat('de-AT', { day: 'numeric', month: 'short' });
const SHORT_DATE_YEAR = new Intl.DateTimeFormat('de-AT', { day: 'numeric', month: 'short', year: 'numeric' });

/** "gerade eben", "vor 5 Min.", "vor 3 Std.", "gestern", "vor 4 Tagen", sonst Datum. */
export function relativeTime(iso: string, now: Date = new Date()): string {
  const then = new Date(iso);
  const mins = Math.floor((now.getTime() - then.getTime()) / 60000);
  if (mins < 1) return 'gerade eben';
  if (mins < 60) return `vor ${mins} Min.`;
  const hours = Math.floor(mins / 60);
  const dayDiff = Math.round((parseIso(isoDate(now)).getTime() - parseIso(isoDate(then)).getTime()) / 86400000);
  if (dayDiff === 0) return `vor ${hours} Std.`;
  if (dayDiff === 1) return 'gestern';
  if (dayDiff < 7) return `vor ${dayDiff} Tagen`;
  return then.getFullYear() === now.getFullYear() ? SHORT_DATE.format(then) : SHORT_DATE_YEAR.format(then);
}

/** Dateigröße lesbar: "820 KB", "1,4 MB". */
export function fileSize(bytes: number): string {
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${Math.round(bytes / 1024)} KB`;
  return `${(bytes / 1024 / 1024).toLocaleString('de-AT', { maximumFractionDigits: 1 })} MB`;
}
