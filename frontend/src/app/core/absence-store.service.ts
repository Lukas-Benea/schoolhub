import { Injectable, inject, signal } from '@angular/core';
import { Api } from './api.service';
import { Absence } from './api.types';
import { AuthService } from './auth.service';

/** Offene Entschuldigungen – für Badge in der Navigation und die Startseite. */
@Injectable({ providedIn: 'root' })
export class AbsenceStore {
  private readonly api = inject(Api);
  private readonly auth = inject(AuthService);
  readonly open = signal<Absence[]>([]);

  constructor() {
    this.auth.onLogout.push(() => this.open.set([]));
  }

  refresh(): void {
    if (this.auth.user()?.role !== 'SCHUELER') return;
    this.api.absenceReminders().subscribe({ next: (l) => this.open.set(l), error: () => undefined });
  }
}
