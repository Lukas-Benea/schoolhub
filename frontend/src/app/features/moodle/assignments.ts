import { ChangeDetectionStrategy, Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { NgTemplateOutlet } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { Api } from '../../core/api.service';
import { MoodleAssignment } from '../../core/api.types';
import { AuthService } from '../../core/auth.service';
import { fmt, isoDate, relativeTime } from '../../core/dates';
import { errorMessage } from '../../core/errors';
import { MoodleStore } from '../../core/moodle-store.service';
import { ConfirmService } from '../../shared/confirm.service';
import { Icon } from '../../shared/icon';
import { AssignmentSheet } from './assignment-sheet';

@Component({
  selector: 'sh-assignments',
  imports: [FormsModule, NgTemplateOutlet, Icon, AssignmentSheet],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './assignments.html',
  styleUrl: './assignments.scss',
})
export class AssignmentsPage {
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  private readonly confirm = inject(ConfirmService);
  protected readonly store = inject(MoodleStore);
  protected readonly auth = inject(AuthService);

  /** ?aufgabe=<id> öffnet die Aufgabe (z. B. aus dem Kalender). */
  readonly aufgabe = input<string>();

  protected readonly mode = signal<'PASSWORD' | 'TOKEN'>('PASSWORD');
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly showDone = signal(false);
  protected readonly open = signal<number | null>(null);
  protected baseUrl = '';
  protected username = '';
  protected password = '';
  protected token = '';

  protected readonly todo = computed(() =>
    (this.store.assignments() ?? []).filter((a) => ['OPEN', 'DRAFT', 'OVERDUE', 'NOT_OPEN'].includes(a.state)),
  );
  protected readonly done = computed(() =>
    (this.store.assignments() ?? []).filter((a) => ['SUBMITTED', 'GRADED', 'CLOSED'].includes(a.state)).reverse(),
  );

  protected readonly fmt = fmt;
  protected readonly rel = relativeTime;

  constructor() {
    this.store.refresh();
    effect(() => {
      const s = this.store.status();
      if (s && !this.baseUrl) this.baseUrl = s.baseUrl ?? s.defaultUrl;
    });
    effect(() => {
      const id = this.aufgabe();
      untracked(() => {
        if (id && /^\d+$/.test(id)) this.open.set(Number(id));
      });
    });
  }

  protected connect(demo = false): void {
    this.busy.set(true);
    this.error.set(null);
    const body = demo ? {}
      : this.mode() === 'TOKEN'
        ? { baseUrl: this.baseUrl, token: this.token }
        : { baseUrl: this.baseUrl, username: this.username, password: this.password };
    this.api.moodleConnect(body).subscribe({
      next: (s) => {
        this.busy.set(false);
        this.password = '';
        this.token = '';
        this.store.status.set(s);
        this.store.loadAssignments();
      },
      error: (e) => {
        this.busy.set(false);
        this.error.set(errorMessage(e));
      },
    });
  }

  protected async disconnect(): Promise<void> {
    const ok = await this.confirm.ask({
      title: 'Moodle-Verbindung trennen?',
      message: 'Dein Zugang wird aus SchoolHub gelöscht. In Moodle selbst ändert sich nichts.',
      confirmLabel: 'Trennen',
    });
    if (!ok) return;
    this.api.moodleDisconnect().subscribe(() => this.store.refresh());
  }

  protected openAssignment(a: MoodleAssignment): void {
    this.open.set(a.id);
  }

  protected closeSheet(): void {
    this.open.set(null);
    if (this.aufgabe()) void this.router.navigate([], { queryParams: { aufgabe: null }, queryParamsHandling: 'merge', replaceUrl: true });
  }

  protected onChanged(): void {
    this.store.loadAssignments();
  }

  protected due(a: MoodleAssignment): { day: string; date: string; time: string } {
    if (!a.dueDate) return { day: '', date: 'ohne Frist', time: '' };
    const d = new Date(a.dueDate);
    const iso = isoDate(d);
    return {
      day: fmt.weekdayShort(iso),
      date: fmt.dayMonthShort(iso),
      time: d.toLocaleTimeString('de-AT', { hour: '2-digit', minute: '2-digit' }),
    };
  }

  protected countdown(a: MoodleAssignment): string {
    const n = a.daysLeft;
    if (n === null) return '';
    if (a.state === 'OVERDUE') return n === -1 ? 'seit gestern überfällig' : `seit ${-n} Tagen überfällig`;
    if (n === 0) return 'heute fällig';
    if (n === 1) return 'morgen fällig';
    return `in ${n} Tagen fällig`;
  }

  protected stateLabel(a: MoodleAssignment): string {
    switch (a.state) {
      case 'OPEN': return 'Offen';
      case 'DRAFT': return 'Entwurf';
      case 'OVERDUE': return a.canSubmit ? 'Überfällig' : 'Frist vorbei';
      case 'SUBMITTED': return 'Abgegeben';
      case 'GRADED': return a.grade ? `Bewertet: ${a.grade}` : 'Bewertet';
      case 'CLOSED': return 'Geschlossen';
      case 'NOT_OPEN': return 'Noch nicht freigeschaltet';
    }
  }
}
