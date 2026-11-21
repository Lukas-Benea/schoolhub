import { Injectable, computed, inject, signal } from '@angular/core';
import { Api } from './api.service';
import { AuthService } from './auth.service';
import { ClassroomSummary } from './api.types';

/** Eigene Klassenräume – für Navigation (ungelesen-Zähler), Suche und Übersicht. */
@Injectable({ providedIn: 'root' })
export class ClassroomStore {
  private readonly api = inject(Api);
  readonly list = signal<ClassroomSummary[] | null>(null);
  readonly unread = computed(() => (this.list() ?? []).reduce((sum, c) => sum + c.unreadCount, 0));

  constructor() {
    inject(AuthService).onLogout.push(() => this.clear());
  }

  refresh(): void {
    this.api.classrooms().subscribe({ next: (l) => this.list.set(l), error: () => undefined });
  }

  /** Lokal auf "gelesen" setzen, ohne neu zu laden. */
  markRead(id: number): void {
    this.list.update((l) => l?.map((c) => (c.id === id ? { ...c, unreadCount: 0 } : c)) ?? l);
  }

  clear(): void {
    this.list.set(null);
  }
}
