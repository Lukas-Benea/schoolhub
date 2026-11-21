import { DestroyRef, Injectable, inject, signal } from '@angular/core';
import { Subject } from 'rxjs';
import { Api } from './api.service';
import { ChatEvent } from './api.types';
import { AuthService } from './auth.service';

type State = 'offline' | 'connecting' | 'online';

/**
 * Eine WebSocket-Verbindung pro Tab. Holt vor jedem Aufbau ein Einmal-Ticket per REST
 * (Browser können beim WebSocket keinen Authorization-Header setzen) und verbindet sich nach
 * Abbrüchen mit wachsender Wartezeit neu.
 */
@Injectable({ providedIn: 'root' })
export class RealtimeService {
  private readonly api = inject(Api);
  private readonly auth = inject(AuthService);

  readonly events = new Subject<ChatEvent>();
  /** Feuert nach jedem (Wieder-)Verbinden – Listen sollten dann neu laden, um Verpasstes nachzuholen. */
  readonly reconnected = new Subject<void>();
  readonly state = signal<State>('offline');

  private socket: WebSocket | null = null;
  private retry = 0;
  private timer: ReturnType<typeof setTimeout> | null = null;
  private wanted = false;
  private everConnected = false;

  constructor() {
    this.auth.onLogout.push(() => this.stop());
    inject(DestroyRef).onDestroy(() => this.stop());
    document.addEventListener('visibilitychange', () => {
      if (document.visibilityState === 'visible' && this.wanted && this.state() === 'offline') this.connect();
    });
  }

  start(): void {
    this.wanted = true;
    if (this.state() === 'offline') this.connect();
  }

  stop(): void {
    this.wanted = false;
    if (this.timer) clearTimeout(this.timer);
    this.socket?.close(1000, 'logout');
    this.socket = null;
    this.state.set('offline');
  }

  typing(chatId: number): void {
    if (this.socket?.readyState === WebSocket.OPEN) {
      this.socket.send(JSON.stringify({ type: 'typing', chatId }));
    }
  }

  private connect(): void {
    if (!this.wanted || !this.auth.isLoggedIn()) return;
    this.state.set('connecting');
    this.api.wsTicket().subscribe({
      next: ({ ticket }) => this.open(ticket),
      error: () => this.scheduleReconnect(),
    });
  }

  private open(ticket: string): void {
    const proto = location.protocol === 'https:' ? 'wss' : 'ws';
    const ws = new WebSocket(`${proto}://${location.host}/ws/chat?ticket=${encodeURIComponent(ticket)}`);
    this.socket = ws;
    ws.onmessage = (e) => {
      let event: ChatEvent;
      try {
        event = JSON.parse(e.data as string) as ChatEvent;
      } catch {
        return;
      }
      if (event.type === 'hello') {
        this.state.set('online');
        this.retry = 0;
        if (this.everConnected) this.reconnected.next();
        this.everConnected = true;
      }
      this.events.next(event);
    };
    ws.onclose = () => {
      if (this.socket === ws) this.socket = null;
      this.state.set('offline');
      this.scheduleReconnect();
    };
  }

  private scheduleReconnect(): void {
    this.state.set('offline');
    if (!this.wanted) return;
    const delays = [1000, 2000, 5000, 10000, 30000];
    const delay = delays[Math.min(this.retry, delays.length - 1)];
    this.retry++;
    if (this.timer) clearTimeout(this.timer);
    this.timer = setTimeout(() => this.connect(), delay);
  }
}
