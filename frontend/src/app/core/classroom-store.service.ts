import { Injectable, computed, inject, signal } from '@angular/core';
import { Subscription } from 'rxjs';
import { errorMessage } from './errors';
import { Api } from './api.service';
import { AuthService } from './auth.service';
import { ClassroomSummary } from './api.types';

/** Eigene Klassenräume – für Navigation (ungelesen-Zähler), Suche und Übersicht. */
@Injectable({ providedIn: 'root' })
export class ClassroomStore {
  private readonly api = inject(Api);
  private request?: Subscription;
  readonly error = signal('');
  readonly list = signal<ClassroomSummary[] | null>(null);
  readonly unread = computed(() => (this.list() ?? []).reduce((sum, c) => sum + c.unreadCount, 0));

  constructor() {
    inject(AuthService).onLogout.push(() => this.clear());
  }

  refresh(): void {
    this.request?.unsubscribe();
    this.request = this.api.classrooms().subscribe({
      next: rows => { this.list.set(rows); this.error.set(''); },
      error: e => this.error.set(errorMessage(e)),
    });
  }

  /** Lokal auf "gelesen" setzen, ohne neu zu laden. */
  markRead(id: number): void {
    this.list.update((l) => l?.map((c) => (c.id === id ? { ...c, unreadCount: 0 } : c)) ?? l);
  }

  clear(): void {
    this.request?.unsubscribe();
    this.error.set('');
    this.list.set(null);
  }
}
