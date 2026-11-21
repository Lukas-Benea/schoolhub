import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { AbsenceStore } from '../../core/absence-store.service';
import { Api } from '../../core/api.service';
import { Absence, AbsenceResponse, AbsenceStats } from '../../core/api.types';
import { AuthService } from '../../core/auth.service';
import { ClassroomStore } from '../../core/classroom-store.service';
import { fmt, hm, parseIso } from '../../core/dates';
import { errorMessage } from '../../core/errors';
import { Icon } from '../../shared/icon';

const MONTH = new Intl.DateTimeFormat('de-AT', { month: 'long', year: 'numeric' });

@Component({
  selector: 'sh-absences',
  imports: [Icon, RouterLink, FormsModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './absences.html',
  styleUrl: './absences.scss',
})
export class AbsencesPage {
  private readonly api = inject(Api);
  private readonly store = inject(AbsenceStore);
  private readonly auth = inject(AuthService);
  private readonly classrooms = inject(ClassroomStore);

  protected readonly data = signal<AbsenceResponse | null>(null);
  protected readonly stats = signal<AbsenceStats | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly busy = signal<number | null>(null);
  protected readonly letter = signal<{ absence: Absence; text: string } | null>(null);
  protected readonly fmt = fmt;
  protected readonly hm = hm;

  /** Offene, überfällige und abgegebene (noch nicht verbuchte) – oben als Karten. */
  protected readonly pending = computed(() =>
    (this.data()?.absences ?? [])
      .filter((a) => a.state === 'OPEN' || a.state === 'OVERDUE' || a.state === 'HANDED_IN' || a.state === 'ONGOING')
      .sort((a, b) => a.deadline.localeCompare(b.deadline)),
  );

  protected readonly history = computed(() => {
    const groups: { month: string; items: Absence[] }[] = [];
    for (const a of this.data()?.absences ?? []) {
      const m = MONTH.format(parseIso(a.startDate));
      let g = groups.find((x) => x.month === m);
      if (!g) groups.push((g = { month: m, items: [] }));
      g.items.push(a);
    }
    return groups;
  });

  protected readonly schoolYear = computed(() => {
    const from = this.data()?.from;
    if (!from) return '';
    const y = Number(from.slice(0, 4));
    return `${y}/${String(y + 1).slice(2)}`;
  });

  constructor() {
    this.load();
    if (!this.classrooms.list()) this.classrooms.refresh();
  }

  private load(): void {
    this.api.absences().subscribe({
      next: (d) => {
        this.data.set(d);
        this.error.set(null);
      },
      error: (e) => this.error.set(errorMessage(e)),
    });
    this.api.absenceStats().subscribe({ next: (s) => this.stats.set(s), error: () => this.stats.set(null) });
  }

  /** Balken bis zur Grenze, darüber voll. */
  protected barWidth(percent: number, limit: number): number {
    return Math.min(100, (percent / limit) * 100);
  }

  protected range(a: Absence): string {
    const sameDay = a.startDate === a.endDate;
    const time = !a.fullDays && a.startTime ? `, ${hm(a.startTime)} bis ${hm(a.endTime)}` : '';
    if (sameDay) return `${fmt.weekday(a.startDate)}, ${fmt.dayMonth(a.startDate)}${time}`;
    return `${fmt.weekdayShort(a.startDate)} ${fmt.dayMonth(a.startDate)} bis ${fmt.weekdayShort(a.endDate)} ${fmt.dayMonth(a.endDate)}`;
  }

  protected countdown(a: Absence): { big: string; small: string } {
    if (a.state === 'OVERDUE') return { big: String(-a.daysLeft), small: -a.daysLeft === 1 ? 'Tag drüber' : 'Tage drüber' };
    if (a.daysLeft === 0) return { big: 'Heute', small: 'letzter Tag' };
    return { big: String(a.daysLeft), small: a.daysLeft === 1 ? 'Tag Zeit' : 'Tage Zeit' };
  }

  protected stateLabel(a: Absence): string {
    switch (a.state) {
      case 'EXCUSED': return 'Entschuldigt';
      case 'HANDED_IN': return 'Abgegeben';
      case 'ONGOING': return 'Läuft noch';
      case 'OPEN': return 'Offen';
      case 'OVERDUE': return 'Frist vorbei';
    }
  }

  protected markHandedIn(a: Absence): void {
    this.busy.set(a.id);
    this.api.markHandedIn(a.id).subscribe({
      next: () => this.after(),
      error: (e) => {
        this.busy.set(null);
        this.error.set(errorMessage(e));
      },
    });
  }

  protected undo(a: Absence): void {
    this.busy.set(a.id);
    this.api.undoHandedIn(a.id).subscribe({ next: () => this.after(), error: (e) => this.error.set(errorMessage(e)) });
  }

  private after(): void {
    this.busy.set(null);
    this.load();
    this.store.refresh();
  }

  // ── Vorlage ───────────────────────────────────────────────

  protected openLetter(a: Absence): void {
    const user = this.auth.user();
    const klasse = user?.klasse ?? '';
    const room = this.classrooms.list()?.find((c) => c.name === klasse);
    const head = room?.headTeacher ? `, ${room.headTeacher}` : '';
    const when = a.startDate === a.endDate
      ? `am ${fmt.long(a.startDate)} ${parseIso(a.startDate).getFullYear()}${!a.fullDays && a.startTime ? ` von ${hm(a.startTime)} bis ${hm(a.endTime)} Uhr` : ''}`
      : `von ${fmt.long(a.startDate)} bis ${fmt.long(a.endDate)} ${parseIso(a.endDate).getFullYear()}`;
    const text = [
      `An den Klassenvorstand der ${klasse}${head}`,
      '',
      'Entschuldigung',
      '',
      `Ich bitte, das Fernbleiben von ${user?.displayName ?? ''}, Klasse ${klasse}, vom Unterricht ${when} zu entschuldigen.`,
      `Grund: ${a.reason ?? '…'}${a.text ? ` (${a.text})` : ''}.`,
      '',
      '',
      `Ort, Datum: ______________________`,
      '',
      'Unterschrift (Erziehungsberechtigte:r bzw. volljährige:r Schüler:in):',
      '',
      '______________________________________',
    ].join('\n');
    this.letter.set({ absence: a, text });
  }

  protected print(): void {
    setTimeout(() => window.print());
  }
}
