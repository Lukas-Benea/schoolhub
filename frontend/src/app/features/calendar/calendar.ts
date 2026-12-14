import { ChangeDetectionStrategy, Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { NgTemplateOutlet } from '@angular/common';
import { Router } from '@angular/router';
import { Api } from '../../core/api.service';
import { CalendarEvent, CalendarOptions, EventKind } from '../../core/api.types';
import { addDays, fmt, hm, isoWeek, mondayOf, parseIso, todayIso } from '../../core/dates';
import { errorMessage } from '../../core/errors';
import { KIND_STYLE, untilText } from '../../shared/event-kinds';
import { Icon } from '../../shared/icon';
import { EventEditor } from './event-editor';
import { EventSheet } from './event-sheet';

type View = 'MONTH' | 'WEEK' | 'LIST';
type Filter = EventKind | 'PRIVATE';

interface DayCell {
  date: string;
  inMonth: boolean;
  isToday: boolean;
  events: CalendarEvent[];
}

const PREFS = 'schoolhub.calendar';
const MONTHS = new Intl.DateTimeFormat('de-AT', { month: 'long', year: 'numeric' });

@Component({
  selector: 'sh-calendar',
  imports: [Icon, EventEditor, EventSheet, NgTemplateOutlet],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './calendar.html',
  styleUrl: './calendar.scss',
})
export class CalendarPage {
  private readonly api = inject(Api);
  private readonly router = inject(Router);

  /** ?neu=1 öffnet direkt den Editor (z. B. aus der Befehlspalette), ?datum= springt zu einem Tag. */
  readonly neu = input<string>();
  readonly datum = input<string>();

  protected readonly view = signal<View>(window.matchMedia('(max-width: 600px)').matches ? 'LIST' : 'MONTH');
  protected readonly anchor = signal(todayIso());
  protected readonly selected = signal(todayIso());
  protected readonly events = signal<CalendarEvent[]>([]);
  protected readonly loading = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly untis = signal(true);
  protected readonly options = signal<CalendarOptions | null>(null);
  protected readonly hidden = signal<Set<Filter>>(new Set());
  protected readonly editor = signal<{ event: CalendarEvent | null; date: string } | null>(null);
  protected readonly detail = signal<CalendarEvent | null>(null);

  protected readonly kinds = KIND_STYLE;
  protected readonly fmt = fmt;
  protected readonly hm = hm;
  protected readonly until = untilText;
  protected readonly today = todayIso();
  protected readonly filters: { key: Filter; label: string }[] = [
    { key: 'SCHULARBEIT', label: 'Schularbeiten' },
    { key: 'TEST', label: 'Tests' },
    { key: 'ABGABE', label: 'Abgaben' },
    { key: 'TERMIN', label: 'Termine' },
    { key: 'PRIVATE', label: 'Privat' },
  ];
  protected readonly weekdays = ['Mo', 'Di', 'Mi', 'Do', 'Fr', 'Sa', 'So'];

  /** Sichtbarer Zeitraum je Ansicht. */
  protected readonly range = computed(() => {
    const a = this.anchor();
    if (this.view() === 'WEEK') {
      const mo = mondayOf(a);
      return { from: mo, to: addDays(mo, 6) };
    }
    if (this.view() === 'LIST') return { from: this.today, to: addDays(this.today, 90) };
    const first = parseIso(a);
    first.setDate(1);
    const start = mondayOf(isoOf(first));
    return { from: start, to: addDays(start, 41) };
  });

  protected readonly title = computed(() => {
    const v = this.view();
    if (v === 'LIST') return 'Demnächst';
    if (v === 'WEEK') {
      const r = this.range();
      return `KW ${isoWeek(r.from)}: ${fmt.dayMonthShort(r.from)} bis ${fmt.dayMonth(r.to)}`;
    }
    const s = MONTHS.format(parseIso(this.anchor()));
    return s.charAt(0).toUpperCase() + s.slice(1);
  });

  protected readonly visible = computed(() => {
    const hidden = this.hidden();
    return this.events().filter((e) => !hidden.has(e.scope === 'PRIVATE' ? 'PRIVATE' : e.kind) && !hidden.has(e.kind));
  });

  protected readonly cells = computed<DayCell[]>(() => {
    const r = this.range();
    const month = parseIso(this.anchor()).getMonth();
    const byDay = this.byDay();
    const out: DayCell[] = [];
    for (let d = r.from; d <= r.to; d = addDays(d, 1)) {
      out.push({ date: d, inMonth: parseIso(d).getMonth() === month, isToday: d === this.today, events: byDay.get(d) ?? [] });
    }
    return out;
  });

  protected readonly byDay = computed(() => {
    const map = new Map<string, CalendarEvent[]>();
    for (const e of this.visible()) {
      const list = map.get(e.date) ?? [];
      list.push(e);
      map.set(e.date, list);
    }
    return map;
  });

  protected readonly listGroups = computed(() =>
    [...this.byDay().entries()].filter(([d]) => d >= this.today).sort(([a], [b]) => a.localeCompare(b))
      .map(([date, events]) => ({ date, events, days: daysBetween(this.today, date) })),
  );

  protected readonly selectedEvents = computed(() => this.byDay().get(this.selected()) ?? []);

  constructor() {
    try {
      const p = JSON.parse(localStorage.getItem(PREFS) ?? '{}') as { view?: View; hidden?: Filter[] };
      if (p.view) this.view.set(p.view);
      if (p.hidden) this.hidden.set(new Set(p.hidden));
    } catch {
      /* ignorieren */
    }
    this.api.calendarOptions().subscribe({ next: (o) => this.options.set(o), error: () => undefined });

    effect(() => {
      const r = this.range();
      untracked(() => this.load(r.from, r.to));
    });
    effect(() => {
      const d = this.datum();
      const n = this.neu();
      untracked(() => {
        if (d && /^\d{4}-\d{2}-\d{2}$/.test(d)) {
          this.anchor.set(d);
          this.selected.set(d);
        }
        if (n) this.openEditor(null, this.selected());
      });
    });
  }

  private load(from: string, to: string): void {
    this.loading.set(true);
    this.api.calendar(from, to).subscribe({
      next: (r) => {
        this.events.set(r.events);
        this.untis.set(r.untisIncluded);
        this.loading.set(false);
        this.error.set(null);
      },
      error: (e) => {
        this.loading.set(false);
        this.error.set(errorMessage(e));
      },
    });
  }

  protected retry(): void {
    this.reload();
  }

  private reload(): void {
    const r = this.range();
    this.load(r.from, r.to);
  }

  protected setView(v: View): void {
    this.view.set(v);
    this.savePrefs();
  }

  protected step(dir: -1 | 1): void {
    const a = parseIso(this.anchor());
    if (this.view() === 'WEEK') {
      this.anchor.set(addDays(this.anchor(), dir * 7));
    } else {
      a.setDate(1);
      a.setMonth(a.getMonth() + dir);
      this.anchor.set(isoOf(a));
    }
  }

  protected goToday(): void {
    this.anchor.set(this.today);
    this.selected.set(this.today);
  }

  protected select(date: string): void {
    this.selected.set(date);
  }

  protected toggleFilter(f: Filter): void {
    this.hidden.update((s) => {
      const n = new Set(s);
      if (n.has(f)) n.delete(f);
      else n.add(f);
      return n;
    });
    this.savePrefs();
  }

  protected openEditor(event: CalendarEvent | null, date: string): void {
    if (!this.options()) {
      this.api.calendarOptions().subscribe((o) => {
        this.options.set(o);
        this.editor.set({ event, date });
      });
      return;
    }
    this.editor.set({ event, date });
  }

  protected closeEditor(): void {
    this.editor.set(null);
    if (this.neu()) void this.router.navigate([], { queryParams: { neu: null }, queryParamsHandling: 'merge', replaceUrl: true });
  }

  protected onSaved(e: CalendarEvent): void {
    this.closeEditor();
    this.detail.set(null);
    this.selected.set(e.date);
    if (e.date < this.range().from || e.date > this.range().to) this.anchor.set(e.date);
    else this.reload();
  }

  protected onChanged(e: CalendarEvent | null): void {
    if (e) {
      this.detail.set(e);
      this.events.update((l) => l.map((x) => (x.key === e.key ? e : x)));
    } else {
      this.detail.set(null);
      this.reload();
    }
  }

  protected editFromSheet(e: CalendarEvent): void {
    this.detail.set(null);
    this.openEditor(e, e.date);
  }

  protected color(kind: string): string {
    return KIND_STYLE[kind as EventKind]?.color ?? 'var(--ink-2)';
  }

  protected soft(kind: string): string {
    return KIND_STYLE[kind as EventKind]?.soft ?? 'var(--surface-2)';
  }

  protected timeOf(e: CalendarEvent): string {
    if (!e.startTime) return '';
    return e.endTime ? `${hm(e.startTime)} bis ${hm(e.endTime)}` : hm(e.startTime);
  }

  private savePrefs(): void {
    try {
      localStorage.setItem(PREFS, JSON.stringify({ view: this.view(), hidden: [...this.hidden()] }));
    } catch {
      /* ignorieren */
    }
  }
}

function isoOf(d: Date): string {
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

function daysBetween(a: string, b: string): number {
  return Math.round((parseIso(b).getTime() - parseIso(a).getTime()) / 86400000);
}
