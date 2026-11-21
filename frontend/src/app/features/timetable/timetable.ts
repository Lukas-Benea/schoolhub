import { ChangeDetectionStrategy, Component, DestroyRef, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { Router } from '@angular/router';
import { Api } from '../../core/api.service';
import { Lesson, MetaUnit, TimetableMeta, TimetableResponse } from '../../core/api.types';
import { addDays, fmt, hm, isoWeek, mondayOf, parseIso, todayIso } from '../../core/dates';
import { errorMessage } from '../../core/errors';
import { Icon } from '../../shared/icon';
import { roomLine, teacherLine } from '../../shared/lesson-format';
import { LessonSheet } from './lesson-sheet';
import { KIND_STYLE } from '../../shared/event-kinds';
import { EventKind } from '../../core/api.types';

type View = 'WEEK' | 'DAY';

/** Eine oder mehrere aufeinanderfolgende gleiche Stunden (Doppelstunde) als ein Block. */
export interface Placed {
  id: string;
  lessons: Lesson[];
  row: number;
  span: number;
}

interface DayColumn {
  date: string;
  isToday: boolean;
  placed: Placed[];
  extra: Lesson[]; // Stunden außerhalb des Zeitrasters
}

const SETTINGS_KEY = 'schoolhub.timetable';

@Component({
  selector: 'sh-timetable',
  imports: [Icon, LessonSheet],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './timetable.html',
  styleUrl: './timetable.scss',
})
export class TimetablePage {
  private readonly api = inject(Api);
  private readonly router = inject(Router);

  /** Query-Parameter: ?datum=2026-11-23&stunde=<key> */
  readonly datum = input<string>();
  readonly stunde = input<string>();

  protected readonly anchor = signal(defaultAnchor());
  protected readonly view = signal<View>('WEEK');
  protected readonly showWeekend = signal(false);
  protected readonly meta = signal<TimetableMeta | null>(null);
  protected readonly data = signal<TimetableResponse | null>(null);
  protected readonly loading = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly toast = signal<string | null>(null);
  protected readonly selectedKey = signal<string | null>(null);
  protected readonly narrow = signal(false);

  protected readonly hm = hm;
  protected readonly today = todayIso();
  protected readonly kinds = KIND_STYLE;
  protected readonly fmt = fmt;
  protected readonly teacherLine = teacherLine;
  protected readonly roomLine = roomLine;

  /** Am Handy immer Tagesansicht. */
  protected readonly effectiveView = computed<View>(() => (this.narrow() ? 'DAY' : this.view()));
  protected readonly monday = computed(() => mondayOf(this.anchor()));
  protected readonly days = computed(() => {
    const n = this.showWeekend() ? 7 : 5;
    return Array.from({ length: n }, (_, i) => addDays(this.monday(), i));
  });

  protected readonly title = computed(() => {
    const days = this.days();
    if (this.effectiveView() === 'DAY') return fmt.long(this.anchor());
    const first = days[0];
    const last = days[days.length - 1];
    return `${fmt.dayMonthShort(first)} bis ${fmt.dayMonth(last)}`;
  });
  protected readonly week = computed(() => isoWeek(this.monday()));

  protected readonly grid = computed<MetaUnit[]>(() => this.meta()?.timegrid ?? []);

  protected readonly columns = computed<DayColumn[]>(() => {
    const lessons = this.data()?.lessons ?? [];
    const grid = this.grid();
    const today = todayIso();
    return this.days().map((date) => {
      const ofDay = lessons.filter((l) => l.date === date);
      const inGrid = ofDay.filter((l) => l.unit !== null);
      return {
        date,
        isToday: date === today,
        placed: placeLessons(inGrid, grid),
        extra: ofDay.filter((l) => l.unit === null),
      };
    });
  });

  protected readonly dayColumn = computed(() => this.columns().find((c) => c.date === this.anchor()) ?? null);

  protected readonly selected = computed(() => {
    const key = this.selectedKey();
    return key ? (this.data()?.lessons.find((l) => l.key === key) ?? null) : null;
  });

  protected readonly fetchedLabel = computed(() => {
    const f = this.data()?.fetchedAt;
    return f ? new Date(f).toLocaleTimeString('de-AT', { hour: '2-digit', minute: '2-digit' }) : '';
  });

  private loadedWeek: string | null = null;

  constructor() {
    this.restorePrefs();

    const mq = window.matchMedia('(max-width: 760px)');
    this.narrow.set(mq.matches);
    const onMq = (e: MediaQueryListEvent) => this.narrow.set(e.matches);
    mq.addEventListener('change', onMq);
    inject(DestroyRef).onDestroy(() => mq.removeEventListener('change', onMq));

    this.api.meta().subscribe({
      next: (m) => this.meta.set(m),
      error: (e) => this.error.set(errorMessage(e)),
    });

    // Query-Parameter übernehmen (z. B. aus "Heute" oder der Suche)
    effect(() => {
      const d = this.datum();
      const key = this.stunde();
      untracked(() => {
        if (d && /^\d{4}-\d{2}-\d{2}$/.test(d)) this.anchor.set(d);
        if (key) this.selectedKey.set(key);
      });
    });

    // Woche laden, wenn sie sich ändert
    effect(() => {
      const monday = this.monday();
      const weekend = this.showWeekend();
      untracked(() => this.load(monday, weekend));
    });

    // Am Wochenende auf dem Handy: nächsten Schultag zeigen
    effect(() => {
      const anchor = this.anchor();
      if (this.narrow() && !this.showWeekend()) {
        const dow = (parseIso(anchor).getDay() + 6) % 7;
        if (dow >= 5) untracked(() => this.anchor.set(addDays(anchor, 7 - dow)));
      }
    });
  }

  protected step(dir: -1 | 1): void {
    if (this.effectiveView() === 'DAY') {
      let next = addDays(this.anchor(), dir);
      if (!this.showWeekend()) {
        while (((parseIso(next).getDay() + 6) % 7) >= 5) next = addDays(next, dir);
      }
      this.anchor.set(next);
    } else {
      this.anchor.set(addDays(this.anchor(), dir * 7));
    }
  }

  protected goToday(): void {
    this.anchor.set(defaultAnchor());
  }

  protected setView(v: View): void {
    this.view.set(v);
    this.savePrefs();
  }

  protected toggleWeekend(): void {
    this.showWeekend.update((v) => !v);
    this.savePrefs();
  }

  protected pickDay(date: string): void {
    this.anchor.set(date);
  }

  protected open(l: Lesson): void {
    this.selectedKey.set(l.key);
  }

  protected closeSheet(): void {
    this.selectedKey.set(null);
    // Query-Parameter entfernen, damit "Zurück" nicht erneut öffnet
    if (this.stunde()) void this.router.navigate([], { queryParams: { stunde: null }, queryParamsHandling: 'merge', replaceUrl: true });
  }

  protected refresh(): void {
    this.api.refresh(this.anchor()).subscribe({
      next: (r) => {
        this.flash(r.message);
        if (r.refreshed) this.load(this.monday(), this.showWeekend(), true);
      },
      error: (e) => this.flash(errorMessage(e)),
    });
  }

  /** Übernimmt Änderungen aus dem Detail-Panel (Farbe, Notiz) ohne Neuladen. */
  protected onLessonChange(change: { key?: string; subject?: string; color?: string; note?: string | null }): void {
    const d = this.data();
    if (!d) return;
    const lessons = d.lessons.map((l) => {
      let next = l;
      if (change.subject && change.color && l.subject.code === change.subject) next = { ...next, color: change.color };
      if (change.key && change.note !== undefined && l.key === change.key) next = { ...next, note: change.note };
      return next;
    });
    this.data.set({ ...d, lessons });
  }

  protected isCancelled(p: Placed): boolean {
    return p.lessons.every((l) => l.status === 'CANCELLED');
  }

  protected first(p: Placed): Lesson {
    return p.lessons[0];
  }

  protected hasNote(p: Placed): boolean {
    return p.lessons.some((l) => !!l.note);
  }

  /** Klassentermin (Schularbeit, Test, Abgabe) an einer der Stunden des Blocks. */
  protected eventOf(p: Placed): { title: string; kind: EventKind } | null {
    const l = p.lessons.find((x) => x.eventTitle && x.eventKind);
    return l ? { title: l.eventTitle!, kind: l.eventKind! } : null;
  }

  protected endOf(p: Placed): string {
    return p.lessons[p.lessons.length - 1].end;
  }

  private load(monday: string, weekend: boolean, force = false): void {
    const key = `${monday}|${weekend}`;
    if (!force && key === this.loadedWeek) return;
    this.loadedWeek = key;
    this.loading.set(true);
    this.error.set(null);
    this.api.timetable(monday, addDays(monday, 6)).subscribe({
      next: (r) => {
        this.data.set(r);
        this.loading.set(false);
      },
      error: (e) => {
        this.loading.set(false);
        this.loadedWeek = null;
        this.error.set(errorMessage(e));
      },
    });
  }

  private flash(msg: string): void {
    this.toast.set(msg);
    setTimeout(() => this.toast.set(null), 4000);
  }

  private restorePrefs(): void {
    try {
      const raw = localStorage.getItem(SETTINGS_KEY);
      if (raw) {
        const p = JSON.parse(raw) as { view?: View; weekend?: boolean };
        if (p.view === 'DAY' || p.view === 'WEEK') this.view.set(p.view);
        this.showWeekend.set(!!p.weekend);
      }
    } catch {
      /* ignorieren */
    }
  }

  private savePrefs(): void {
    try {
      localStorage.setItem(SETTINGS_KEY, JSON.stringify({ view: this.view(), weekend: this.showWeekend() }));
    } catch {
      /* ignorieren */
    }
  }
}

/** Am Wochenende zeigt "Heute" schon die kommende Woche. */
function defaultAnchor(): string {
  const today = todayIso();
  const dow = (parseIso(today).getDay() + 6) % 7;
  return dow >= 5 ? addDays(today, 7 - dow) : today;
}

/** Ordnet Stunden den Zeilen des Rasters zu und fasst gleiche Folgestunden zu Doppelstunden zusammen. */
export function placeLessons(lessons: Lesson[], grid: MetaUnit[]): Placed[] {
  const rowOf = (l: Lesson) => Math.max(0, grid.findIndex((u) => u.name === l.unit));
  const sorted = [...lessons].sort((a, b) => rowOf(a) - rowOf(b) || a.subject.code.localeCompare(b.subject.code));
  const out: Placed[] = [];
  for (const l of sorted) {
    const row = rowOf(l);
    const prev = out.find((p) => p.row + p.span === row && sameBlock(p.lessons[p.lessons.length - 1], l));
    if (prev) {
      prev.lessons.push(l);
      prev.span++;
    } else {
      out.push({ id: l.key, lessons: [l], row, span: 1 });
    }
  }
  return out;
}

function sameBlock(a: Lesson, b: Lesson): boolean {
  const sig = (l: Lesson) =>
    [l.subject.code, l.status, l.teachers.map((t) => t.code + t.originalCode).join(), l.rooms.map((r) => r.code).join(), l.lessonText].join('|');
  return sig(a) === sig(b);
}
