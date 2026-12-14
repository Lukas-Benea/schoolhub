import { Injectable, computed, inject, signal } from '@angular/core';
import { Router } from '@angular/router';
import { Observable, tap } from 'rxjs';
import { Api } from './api.service';
import { LoginResponse, User } from './api.types';

const STORAGE_KEY = 'schoolhub.session';

interface StoredSession {
  token: string;
  expiresAt: string;
  user: User;
}

function readStored(): StoredSession | null {
  try {
    const raw = localStorage.getItem(STORAGE_KEY);
    if (!raw) return null;
    const s = JSON.parse(raw) as StoredSession;
    return new Date(s.expiresAt).getTime() > Date.now() ? s : null;
  } catch {
    return null;
  }
}

@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  private readonly session = signal<StoredSession | null>(readStored());

  readonly user = computed(() => this.session()?.user ?? null);
  readonly token = computed(() => this.session()?.token ?? null);
  readonly isLoggedIn = computed(() => this.session() !== null);
  readonly isAdmin = computed(() => this.user()?.role === 'ADMIN');
  /** Aufräumen beim Abmelden (z. B. zwischengespeicherte Listen). */
  readonly onLogout: (() => void)[] = [];

  /** Übernimmt eine Login-Antwort (egal welche Login-Art). */
  handleLogin(source: Observable<LoginResponse>): Observable<LoginResponse> {
    return source.pipe(tap((res) => this.store({ token: res.token, expiresAt: res.expiresAt, user: res.user })));
  }

  refreshUser(): void {
    if (!this.isLoggedIn()) return;
    this.api.me().subscribe({
      next: (user) => {
        const s = this.session();
        if (s) this.store({ ...s, user });
      },
    });
  }

  logout(navigate = true): void {
    if (this.isLoggedIn()) this.api.logout().subscribe({ error: () => undefined });
    this.onLogout.forEach((fn) => fn());
    this.session.set(null);
    try {
      localStorage.removeItem(STORAGE_KEY);
    } catch {
      /* Speicher nicht verfügbar – nichts zu tun */
    }
    if (navigate) void this.router.navigate(['/login']);
  }

  /** Token abgelaufen oder ungültig (401 vom Server). */
  expire(): void {
    this.onLogout.forEach(fn => fn());
    this.session.set(null);
    try {
      localStorage.removeItem(STORAGE_KEY);
    } catch {
      /* ignorieren */
    }
    void this.router.navigate(['/login'], { queryParams: { abgelaufen: 1 } });
  }

  private store(s: StoredSession): void {
    this.session.set(s);
    try {
      localStorage.setItem(STORAGE_KEY, JSON.stringify(s));
    } catch {
      /* privater Modus: Sitzung gilt nur für diesen Tab */
    }
  }
}
