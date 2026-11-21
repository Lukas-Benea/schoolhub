import { Injectable, computed, inject, signal } from '@angular/core';
import { Api } from './api.service';
import { MoodleAssignment, MoodleStatus } from './api.types';
import { AuthService } from './auth.service';

/** Moodle-Verbindung und Aufgaben – für Badge in der Navigation und die Abgaben-Seite. */
@Injectable({ providedIn: 'root' })
export class MoodleStore {
  private readonly api = inject(Api);
  private readonly auth = inject(AuthService);

  readonly status = signal<MoodleStatus | null>(null);
  readonly assignments = signal<MoodleAssignment[] | null>(null);

  /** Offene Aufgaben, die in den nächsten 3 Tagen fällig oder schon überfällig sind. */
  readonly urgent = computed(() =>
    (this.assignments() ?? []).filter(
      (a) => a.canSubmit && (a.state === 'OVERDUE' || ((a.state === 'OPEN' || a.state === 'DRAFT') && (a.daysLeft ?? 99) <= 3)),
    ).length,
  );

  constructor() {
    this.auth.onLogout.push(() => {
      this.status.set(null);
      this.assignments.set(null);
    });
  }

  refresh(): void {
    if (this.auth.isAdmin()) return;
    this.api.moodleStatus().subscribe({
      next: (s) => {
        this.status.set(s);
        if (s.connected) this.loadAssignments();
        else this.assignments.set(null);
      },
      error: () => undefined,
    });
  }

  loadAssignments(): void {
    this.api.moodleAssignments().subscribe({ next: (l) => this.assignments.set(l.assignments), error: () => undefined });
  }
}
