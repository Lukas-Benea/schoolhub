import { ChangeDetectionStrategy, Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { Api } from '../../core/api.service';
import { AssignmentEntry, isSubmitted } from '../../core/assignment-entry';
import { dueLabel } from '../../shared/due';
import { AuthService } from '../../core/auth.service';
import { errorMessage } from '../../core/errors';
import { MoodleStore } from '../../core/moodle-store.service';
import { ConfirmService } from '../../shared/confirm.service';
import { AssignmentSheet } from './assignment-sheet';
import { SubjectLine } from '../../shared/subjects';

@Component({
  selector: 'sh-assignments',
  imports: [FormsModule, AssignmentSheet, SubjectLine],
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
  protected readonly open = signal<number | null>(null);
  protected baseUrl = '';
  protected username = '';
  protected password = '';
  protected token = '';

  protected readonly course = signal('');
  protected readonly view = signal<'Offen' | 'Abgegeben' | 'Geschlossen'>('Offen');
  protected readonly views = ['Offen', 'Abgegeben', 'Geschlossen'] as const;
  protected readonly due = dueLabel;
  protected readonly courses = computed(() => {
    const courses = new Map(this.store.entries().map(a => [a.courseKey, a.courseName + ' · ' + a.source]));
    return [...courses].sort((a, b) => a[1].localeCompare(b[1], 'de'));
  });
  protected readonly filtered = computed(() => this.store.entries().filter(a => !this.course() || a.courseKey === this.course()));
  protected readonly groups = computed(() => {
    const rows = this.filtered();
    return {
      Offen: rows.filter(a => !isSubmitted(a) && a.state !== 'CLOSED'),
      Abgegeben: rows.filter(isSubmitted),
      Geschlossen: rows.filter(a => a.state === 'CLOSED'),
    };
  });

  constructor() {
    this.store.refresh();
    effect(() => {
      const s = this.store.status();
      if (s && !this.baseUrl) this.baseUrl = s.baseUrl ?? s.defaultUrl;
    });
    effect(() => {
      const id = this.aufgabe();
      untracked(() => {
        this.open.set(id && /^\d+$/.test(id) ? Number(id) : null);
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
    this.api.moodleDisconnect().subscribe({ next: () => this.store.refresh(), error: e => this.error.set(errorMessage(e)) });
  }

  protected openAssignment(a: AssignmentEntry): void {
    if (a.source === 'SchoolHub') {
      void this.router.navigate(['/kurse', a.courseId], { queryParams: { inhalt: a.id } });
    } else {
      void this.router.navigate([], { queryParams: { aufgabe: a.id }, queryParamsHandling: 'merge' });
    }
  }

  protected closeSheet(): void {
    this.open.set(null);
    if (this.aufgabe()) void this.router.navigate([], { queryParams: { aufgabe: null }, queryParamsHandling: 'merge', replaceUrl: true });
  }

  protected onChanged(): void {
    this.store.loadAssignments();
  }

}
