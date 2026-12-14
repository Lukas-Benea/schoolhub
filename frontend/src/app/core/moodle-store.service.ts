import { Injectable, computed, inject, signal } from '@angular/core';
import { Subscription } from 'rxjs';
import { Api } from './api.service';
import { MoodleAssignment, MoodleStatus } from './api.types';
import { AuthService } from './auth.service';
import { LocalAssignment, assignmentEntries, isSubmitted } from './assignment-entry';
import { errorMessage } from './errors';

@Injectable({ providedIn: 'root' })
export class MoodleStore {
  private readonly api = inject(Api);
  private readonly auth = inject(AuthService);
  private statusRequest?: Subscription;
  private moodleRequest?: Subscription;
  private localRequest?: Subscription;

  readonly status = signal<MoodleStatus | null>(null);
  readonly assignments = signal<MoodleAssignment[] | null>(null);
  readonly local = signal<LocalAssignment[] | null>(null);
  readonly localError = signal('');
  readonly moodleError = signal('');
  readonly entries = computed(() => assignmentEntries(this.local() ?? [], this.assignments() ?? []));
  readonly pending = computed(() => this.entries().filter(a => !isSubmitted(a) && a.state !== 'CLOSED'));
  readonly urgent = computed(() => this.pending().filter(a => a.state === 'OVERDUE' ||
    (a.state !== 'NOT_OPEN' && a.due && Date.parse(a.due) <= Date.now() + 3 * 86400_000)).length);
  readonly loading = computed(() => (!this.local() && !this.localError()) ||
    (!this.moodleError() && (!this.status() || (this.status()!.connected && !this.assignments()))));

  constructor() {
    this.auth.onLogout.push(() => {
      this.statusRequest?.unsubscribe(); this.moodleRequest?.unsubscribe(); this.localRequest?.unsubscribe();
      this.status.set(null); this.assignments.set(null); this.local.set(null);
      this.localError.set(''); this.moodleError.set('');
    });
  }

  refresh(): void {
    if (this.auth.isAdmin()) return;
    this.loadLocal();
    this.statusRequest?.unsubscribe();
    this.moodleError.set('');
    this.statusRequest = this.api.moodleStatus().subscribe({
      next: s => {
        this.status.set(s);
        if (s.connected) this.loadAssignments();
        else { this.moodleRequest?.unsubscribe(); this.assignments.set(null); }
      },
      error: e => { this.moodleError.set(errorMessage(e)); this.assignments.set(null); },
    });
  }

  loadLocal(): void {
    this.localRequest?.unsubscribe();
    this.localError.set('');
    this.localRequest = this.api.courseAssignments().subscribe({
      next: rows => this.local.set(rows),
      error: e => { this.local.set(null); this.localError.set(errorMessage(e)); },
    });
  }

  loadAssignments(): void {
    this.moodleRequest?.unsubscribe();
    this.moodleError.set('');
    this.moodleRequest = this.api.moodleAssignments().subscribe({
      next: list => this.assignments.set(list.assignments),
      error: e => { this.assignments.set(null); this.moodleError.set(errorMessage(e)); },
    });
  }
}
