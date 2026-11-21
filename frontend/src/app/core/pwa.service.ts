import { Injectable, inject, signal } from '@angular/core';
import { SwUpdate } from '@angular/service-worker';
import { filter } from 'rxjs';
import { AuthService } from './auth.service';

interface InstallPromptEvent extends Event {
  prompt(): Promise<void>;
  userChoice: Promise<{ outcome: 'accepted' | 'dismissed' }>;
}

/** Installieren, Offline-Status, neue Version, Cache beim Abmelden leeren. */
@Injectable({ providedIn: 'root' })
export class PwaService {
  private readonly updates = inject(SwUpdate);
  private deferred: InstallPromptEvent | null = null;

  readonly online = signal(typeof navigator === 'undefined' ? true : navigator.onLine);
  readonly canInstall = signal(false);
  readonly installed = signal(typeof window !== 'undefined' && window.matchMedia('(display-mode: standalone)').matches);
  readonly updateReady = signal(false);

  constructor() {
    window.addEventListener('online', () => this.online.set(true));
    window.addEventListener('offline', () => this.online.set(false));
    window.addEventListener('beforeinstallprompt', (e) => {
      e.preventDefault();
      this.deferred = e as InstallPromptEvent;
      this.canInstall.set(true);
    });
    window.addEventListener('appinstalled', () => {
      this.installed.set(true);
      this.canInstall.set(false);
    });
    if (this.updates.isEnabled) {
      this.updates.versionUpdates.pipe(filter((e) => e.type === 'VERSION_READY')).subscribe(() => this.updateReady.set(true));
    }
    // Zwischengespeicherte Daten gehören der angemeldeten Person – beim Abmelden löschen
    inject(AuthService).onLogout.push(() => void this.clearDataCache());
  }

  async install(): Promise<void> {
    if (!this.deferred) return;
    await this.deferred.prompt();
    const choice = await this.deferred.userChoice;
    if (choice.outcome === 'accepted') this.canInstall.set(false);
    this.deferred = null;
  }

  reload(): void {
    void this.updates.activateUpdate().finally(() => document.location.reload());
  }

  private async clearDataCache(): Promise<void> {
    if (typeof caches === 'undefined') return;
    for (const key of await caches.keys()) {
      if (key.includes(':data:')) await caches.delete(key);
    }
  }
}
