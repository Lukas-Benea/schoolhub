import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MoodleStore } from '../../core/moodle-store.service';
import { Api } from '../../core/api.service';
import { CourseRecentFile, CourseUpcoming, FeedItem, HomeworkItem, Lesson, TodayResponse, UpcomingEvent } from '../../core/api.types';
import { KIND_STYLE, untilText } from '../../shared/event-kinds';
import { AbsenceStore } from '../../core/absence-store.service';
import { AuthService } from '../../core/auth.service';
import { addDays, fmt, hm, minutesOf, relativeMinutes, relativeTime } from '../../core/dates';
import { errorMessage } from '../../core/errors';
import { Icon } from '../../shared/icon';
import { SubjectLine } from '../../shared/subjects';
import { dueLabel, dueRelative } from '../../shared/due';
import { fileIcon } from '../../shared/files';
import { changeSentence, roomLine, teacherLine } from '../../shared/lesson-format';

const PX_PER_MIN = 1.5;

interface Block {
  lesson: Lesson;
  top: number;
  height: number;
  isCurrent: boolean;
  isPast: boolean;
  progress: number;
}

@Component({
  selector: 'sh-today',
  imports: [Icon, RouterLink, SubjectLine],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './today.html',
  styleUrl: './today.scss',
})
export class TodayPage {
  private readonly api = inject(Api);
  protected readonly tasks = inject(MoodleStore);
  protected readonly deadlines = computed(() => this.tasks.pending().filter(a => a.due).slice(0, 3));
  protected readonly auth = inject(AuthService);

  protected readonly data = signal<TodayResponse | null>(null);
  protected readonly feed = signal<FeedItem[]>([]);
  protected readonly upcoming = signal<UpcomingEvent[]>([]);
  /** Offene Hausübungen bis morgen (und überfällige). */
  protected readonly homework = signal<HomeworkItem[]>([]);
  private readonly clock = signal(new Date());
  protected readonly todayIso = computed(() => this.clock().toLocaleDateString('sv-SE', { timeZone: this.data()?.zone }));
  /** Aus Kursen: nächste Abgaben und neue Dateien. */
  protected readonly courseDue = signal<CourseUpcoming[]>([]);
  protected readonly courseFiles = signal<CourseRecentFile[]>([]);
  protected readonly dueLabel = dueLabel;
  protected readonly dueRelative = dueRelative;
  protected readonly fileIcon = fileIcon;
  protected readonly kinds = KIND_STYLE;
  protected readonly until = untilText;
  /** Termine, an die heute erinnert wird (laut eigenen Erinnerungs-Einstellungen). */
  protected readonly excuses = inject(AbsenceStore).open;
  protected readonly upcomingOpen = computed(() => this.upcoming().filter(u => !u.event.done && !this.reminders().includes(u) && !this.showsDeadline(u)));
  protected readonly reminders = computed(() => this.upcoming().filter((u) => !u.event.done && u.remindToday && u.daysUntil > 0 && !this.showsDeadline(u)));
  protected readonly rel = relativeTime;
  protected readonly error = signal<string | null>(null);
  /** Minuten seit Mitternacht, alle 30 s aktualisiert – treibt die "Jetzt"-Linie. */
  protected readonly nowMin = computed(() => minutesOf(this.clock().toLocaleTimeString('de-AT', {
    timeZone: this.data()?.zone, hour: '2-digit', minute: '2-digit', hourCycle: 'h23',
  })));

  protected readonly hm = hm;
  protected readonly teacherLine = teacherLine;
  protected readonly roomLine = roomLine;
  protected readonly changeSentence = changeSentence;
  protected readonly fmt = fmt;

  constructor() {
    this.load();
    const timer = setInterval(() => this.clock.set(new Date()), 30_000);
    // Alle 5 Minuten neu laden (Backend-Cache sorgt dafür, dass Untis max. alle 15 Min. gefragt wird)
    const reload = setInterval(() => this.load(), 5 * 60_000);
    inject(DestroyRef).onDestroy(() => {
      clearInterval(timer);
      clearInterval(reload);
    });
  }

  protected readonly greeting = computed(() => {
    const h = Math.floor(this.nowMin() / 60);
    const first = this.auth.user()?.displayName.split(' ')[0] ?? '';
    const g = h < 11 ? 'Guten Morgen' : h < 17 ? 'Hallo' : 'Guten Abend';
    return first ? `${g}, ${first}` : g;
  });

  protected readonly dayTitle = computed(() => {
    const d = this.data();
    if (!d) return '';
    if (d.isToday) return 'Heute';
    if (d.date === addDays(this.todayIso(), 1)) return 'Morgen';
    return fmt.weekday(d.date);
  });

  protected readonly summary = computed(() => {
    const d = this.data();
    if (!d || !d.lessons.length) return '';
    const s = d.summary;
    const parts: string[] = [];
    parts.push(s.lessonCount === 1 ? '1 Stunde' : `${s.lessonCount} Stunden`);
    if (s.firstStart && !d.isToday) parts.push(`Beginn ${hm(s.firstStart)}`);
    if (s.lastEnd) parts.push(`Schluss um ${hm(s.lastEnd)}`);
    let text = parts.join(', ') + '.';
    if (s.changeCount) text += s.changeCount === 1 ? ' Eine Änderung.' : ` ${s.changeCount} Änderungen.`;
    return text;
  });

  /** Was als Nächstes kommt – für die große Karte. */
  protected readonly spotlight = computed(() => {
    const d = this.data();
    if (!d) return null;
    const now = this.nowMin();
    const active = d.lessons.filter((l) => l.status !== 'CANCELLED');
    const current = d.isToday ? active.find((l) => minutesOf(l.start) <= now && now < minutesOf(l.end)) : undefined;
    const next = d.isToday ? active.find((l) => minutesOf(l.start) > now) : active[0];
    if (current) {
      const left = minutesOf(current.end) - now;
      return { label: 'Gerade', lesson: current, when: `noch ${left} Min.`, then: next ?? null };
    }
    if (next) {
      const when = d.isToday ? relativeMinutes(minutesOf(next.start) - now) : `${this.dayTitle()} um ${hm(next.start)}`;
      return { label: 'Als Nächstes', lesson: next, when, then: null };
    }
    return null;
  });

  protected readonly timeline = computed(() => {
    const d = this.data();
    if (!d || !d.lessons.length) return null;
    const start = Math.min(...d.lessons.map((l) => minutesOf(l.start)));
    const end = Math.max(...d.lessons.map((l) => minutesOf(l.end)));
    const from = Math.floor(start / 60) * 60;
    const to = Math.ceil(end / 60) * 60;
    const now = this.nowMin();
    const blocks: Block[] = d.lessons.map((l) => {
      const s = minutesOf(l.start);
      const e = minutesOf(l.end);
      const isCurrent = d.isToday && s <= now && now < e && l.status !== 'CANCELLED';
      return {
        lesson: l,
        top: (s - from) * PX_PER_MIN,
        height: (e - s) * PX_PER_MIN - 4,
        isCurrent,
        isPast: d.isToday && e <= now,
        progress: isCurrent ? Math.round(((now - s) / (e - s)) * 100) : 0,
      };
    });
    const hours: { label: string; top: number }[] = [];
    for (let m = from; m <= to; m += 60) {
      hours.push({ label: `${String(m / 60).padStart(2, '0')}:00`, top: (m - from) * PX_PER_MIN });
    }
    const showNow = d.isToday && now >= from && now <= to;
    return { blocks, hours, height: (to - from) * PX_PER_MIN, nowTop: showNow ? (now - from) * PX_PER_MIN : null };
  });

  protected readonly nowLabel = computed(() => {
    const m = this.nowMin();
    return `${String(Math.floor(m / 60)).padStart(2, '0')}:${String(m % 60).padStart(2, '0')}`;
  });

  protected readonly fetchedLabel = computed(() => {
    const f = this.data()?.fetchedAt;
    if (!f) return '';
    return new Date(f).toLocaleTimeString('de-AT', { hour: '2-digit', minute: '2-digit' });
  });

  private readonly absenceStore = inject(AbsenceStore);

  protected excuseText(daysLeft: number): string {
    if (daysLeft < 0) return `Frist seit ${-daysLeft} ${-daysLeft === 1 ? 'Tag' : 'Tagen'} vorbei`;
    if (daysLeft === 0) return 'Heute letzter Tag';
    return `Noch ${daysLeft} ${daysLeft === 1 ? 'Tag' : 'Tage'}`;
  }

  protected load(): void {
    this.absenceStore.refresh();
    this.api.upcomingEvents(14).subscribe({ next: (u) => this.upcoming.set(u), error: () => this.upcoming.set([]) });
    this.api.classroomFeed(4).subscribe({ next: (f) => this.feed.set(f), error: () => this.feed.set([]) });
    if (this.auth.user()?.role === 'LEHRER') this.api.courseUpcoming(3).subscribe({ next: (u) => this.courseDue.set(u), error: () => this.courseDue.set([]) });
    this.api.courseRecentFiles(7, 4).subscribe({ next: (f) => this.courseFiles.set(f), error: () => this.courseFiles.set([]) });
    if (this.auth.user()?.role === 'SCHUELER') {
      const tomorrow = addDays(this.todayIso(), 1);
      this.api.homework().subscribe({
        next: (h) => this.homework.set(h.filter((x) => !x.done && x.dueDate && x.dueDate <= tomorrow)),
        error: () => this.homework.set([]),
      });
    }
    this.api.today().subscribe({
      next: (d) => {
        this.data.set(d);
        this.error.set(null);
      },
      error: (e) => this.error.set(errorMessage(e)),
    });
  }

  private showsDeadline(u: UpcomingEvent): boolean {
    return this.deadlines().some(a => a.source === 'Moodle' && u.event.key === 'moodle-' + a.id);
  }

  protected doneHomework(h: HomeworkItem): void {
    this.homework.update((l) => l.filter((x) => x.id !== h.id));
    this.api.updateHomework(h.id, { done: true }).subscribe({ error: () => this.homework.update((l) => [h, ...l]) });
  }
}
