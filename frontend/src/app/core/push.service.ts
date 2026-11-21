import { Injectable, computed, inject, signal } from '@angular/core';
import { SwPush } from '@angular/service-worker';
import { firstValueFrom } from 'rxjs';
import { Api } from './api.service';
import { AuthService } from './auth.service';

type State = 'unsupported' | 'server-off' | 'denied' | 'off' | 'on';

/** Push-Benachrichtigungen auf diesem Gerät ein- und ausschalten. */
@Injectable({ providedIn: 'root' })
export class PushNotifications {
  private readonly swPush = inject(SwPush);
  private readonly api = inject(Api);
  private readonly auth = inject(AuthService);

  private readonly serverEnabled = signal<boolean | null>(null);
  private readonly subscribed = signal(false);
  private publicKey: string | null = null;

  /** Nur im Produktions-Build (Service Worker) und in Browsern mit Push-Unterstützung. */
  readonly supported = this.swPush.isEnabled && typeof window !== 'undefined' && 'PushManager' in window;

  readonly state = computed<State>(() => {
    if (!this.supported) return 'unsupported';
    if (this.serverEnabled() === false) return 'server-off';
    if (typeof Notification !== 'undefined' && Notification.permission === 'denied') return 'denied';
    return this.subscribed() ? 'on' : 'off';
  });

  /** iPhone/iPad: Push nur als installierte App (Home-Bildschirm). */
  readonly iosNeedsInstall =
    /iPhone|iPad|iPod/.test(navigator.userAgent) && !window.matchMedia('(display-mode: standalone)').matches;

  constructor() {
    if (this.supported) this.swPush.subscription.subscribe((s) => this.subscribed.set(!!s));
    // Beim Abmelden: Gerät abmelden, damit niemand anderer die Nachrichten bekommt
    this.auth.onLogout.push(() => void this.disable(true));
  }

  refresh(): void {
    this.api.pushConfig().subscribe({
      next: (c) => {
        this.serverEnabled.set(c.enabled);
        this.publicKey = c.publicKey;
      },
      error: () => this.serverEnabled.set(false),
    });
  }

  async enable(): Promise<void> {
    if (!this.publicKey) {
      const c = await firstValueFrom(this.api.pushConfig());
      this.serverEnabled.set(c.enabled);
      this.publicKey = c.publicKey;
      if (!c.publicKey) throw new Error('Push ist auf dem Server nicht eingerichtet.');
    }
    const sub = await this.swPush.requestSubscription({ serverPublicKey: this.publicKey! });
    await firstValueFrom(this.api.pushSubscribe(sub.toJSON()));
    this.subscribed.set(true);
  }

  async disable(silent = false): Promise<void> {
    if (!this.supported) return;
    const sub = await firstValueFrom(this.swPush.subscription);
    if (!sub) return;
    try {
      await firstValueFrom(this.api.pushUnsubscribe(sub.endpoint));
    } catch {
      if (!silent) throw new Error('Abmelden am Server fehlgeschlagen.');
    }
    await this.swPush.unsubscribe().catch(() => undefined);
    this.subscribed.set(false);
  }

  test() {
    return firstValueFrom(this.api.pushTest());
  }
}
