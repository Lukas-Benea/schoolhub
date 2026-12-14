import { Injectable, computed, inject, signal } from '@angular/core';
import { Subscription } from 'rxjs';
import { errorMessage } from './errors';
import { Api } from './api.service';
import { ChatSummary } from './api.types';
import { AuthService } from './auth.service';
import { RealtimeService } from './realtime.service';

/** Chatliste mit Ungelesen-Zählern, live aktualisiert über den WebSocket. */
@Injectable({ providedIn: 'root' })
export class ChatStore {
  private readonly api = inject(Api);
  private readonly auth = inject(AuthService);
  private readonly realtime = inject(RealtimeService);

  private request?: Subscription;
  readonly error = signal('');
  readonly list = signal<ChatSummary[] | null>(null);
  /** Gerade geöffneter Chat – dort zählen neue Nachrichten nicht als ungelesen. */
  readonly activeChatId = signal<number | null>(null);
  readonly unread = computed(() => (this.list() ?? []).reduce((n, c) => n + c.unreadCount, 0));

  constructor() {
    this.auth.onLogout.push(() => {
      this.request?.unsubscribe(); this.list.set(null); this.error.set(''); this.activeChatId.set(null);
    });
    this.realtime.reconnected.subscribe(() => this.refresh());
    this.realtime.events.subscribe((e) => {
      const me = this.auth.user()?.id;
      switch (e.type) {
        case 'message': {
          const known = this.list()?.some((c) => c.id === e.chatId);
          if (!known) {
            this.refresh();
            return;
          }
          const m = e.message;
          const mine = m.sender.id === me;
          this.update(e.chatId, (c) => ({
            ...c,
            lastMessage: {
              id: m.id,
              senderName: m.sender.name,
              mine,
              preview: m.poll ? `Umfrage: ${m.poll.question}` : m.body ?? (m.attachments.length === 1 ? 'Datei gesendet' : `${m.attachments.length} Dateien gesendet`),
              createdAt: m.createdAt,
            },
            unreadCount: mine || this.activeChatId() === e.chatId ? c.unreadCount : c.unreadCount + 1,
          }));
          this.sort();
          break;
        }
        case 'read':
          if (e.userId === me) this.update(e.chatId, (c) => ({ ...c, unreadCount: 0 }));
          break;
        case 'chat':
          this.refresh();
          break;
      }
    });
  }

  refresh(): void {
    this.request?.unsubscribe();
    this.request = this.api.chats().subscribe({
      next: rows => { this.list.set(rows); this.error.set(''); },
      error: e => this.error.set(errorMessage(e)),
    });
  }

  /** Nach dem Öffnen/Anlegen eines Chats sicherstellen, dass er in der Liste steht. */
  upsert(chat: ChatSummary): void {
    this.list.update((l) => {
      const rest = (l ?? []).filter((c) => c.id !== chat.id);
      return [chat, ...rest];
    });
    this.sort();
  }

  markRead(chatId: number): void {
    this.update(chatId, (c) => ({ ...c, unreadCount: 0 }));
  }

  byClassroom(classroomId: number): ChatSummary | undefined {
    return this.list()?.find((c) => c.classroomId === classroomId);
  }

  private update(chatId: number, fn: (c: ChatSummary) => ChatSummary): void {
    this.list.update((l) => l?.map((c) => (c.id === chatId ? fn(c) : c)) ?? l);
  }

  private sort(): void {
    this.list.update((l) =>
      l ? [...l].sort((a, b) => (b.lastMessage?.createdAt ?? '').localeCompare(a.lastMessage?.createdAt ?? '')) : l,
    );
  }
}
