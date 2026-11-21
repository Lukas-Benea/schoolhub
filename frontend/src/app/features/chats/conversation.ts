import { HttpEventType } from '@angular/common/http';
import {
  ChangeDetectionStrategy, Component, DestroyRef, ElementRef, computed, effect, inject, input, output, signal, untracked, viewChild,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { Api } from '../../core/api.service';
import { Attachment, ChatMessage, ChatSummary, Poll, ReadState } from '../../core/api.types';
import { AuthService } from '../../core/auth.service';
import { ChatStore } from '../../core/chat-store.service';
import { fileSize, fmt, isoDate, todayIso, addDays } from '../../core/dates';
import { errorMessage } from '../../core/errors';
import { RealtimeService } from '../../core/realtime.service';
import { ChatImage } from '../../shared/chat-image';
import { ConfirmService } from '../../shared/confirm.service';
import { FilePreview, PreviewTarget } from '../../shared/file-preview';
import { avatarColor, downloadFile, fileIcon, initials, linkify } from '../../shared/files';
import { Icon } from '../../shared/icon';

/** Eine Nachricht mit Darstellungs-Infos (Gruppierung, Tagestrenner). */
interface Row {
  m: ChatMessage;
  mine: boolean;
  dayLabel: string | null;
  firstOfRun: boolean;
  lastOfRun: boolean;
}

const RUN_GAP_MS = 5 * 60 * 1000;

@Component({
  selector: 'sh-conversation',
  imports: [FormsModule, RouterLink, Icon, ChatImage, FilePreview],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './conversation.html',
  styleUrl: './conversation.scss',
})
export class Conversation {
  private readonly api = inject(Api);
  private readonly auth = inject(AuthService);
  private readonly store = inject(ChatStore);
  private readonly realtime = inject(RealtimeService);
  private readonly confirm = inject(ConfirmService);

  readonly chatId = input.required<number>();
  /** Nachricht, zu der gesprungen werden soll (aus der Suche). */
  readonly focusMessage = input<number | null>(null);
  readonly back = output<void>();

  protected readonly chat = signal<ChatSummary | null>(null);
  protected readonly messages = signal<ChatMessage[]>([]);
  protected readonly reads = signal<ReadState[]>([]);
  protected readonly hasMore = signal(false);
  protected readonly loading = signal(true);
  protected readonly loadingOlder = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly typing = signal<Record<number, { name: string; until: number }>>({});
  protected readonly highlight = signal<number | null>(null);
  protected readonly preview = signal<PreviewTarget | null>(null);

  protected draft = '';
  protected readonly files = signal<File[]>([]);
  protected readonly sending = signal<number | null>(null);
  protected readonly pollDialog = signal(false);
  protected pollForm = { question: '', options: ['', ''], multiple: false, anonymous: false };
  protected readonly votingOn = signal<number | null>(null);
  private lastTypingSent = 0;

  private readonly scroller = viewChild<ElementRef<HTMLElement>>('scroller');
  private readonly composer = viewChild<ElementRef<HTMLTextAreaElement>>('composer');
  private readonly fileInput = viewChild<ElementRef<HTMLInputElement>>('fileInput');

  protected readonly me = computed(() => this.auth.user()?.id ?? -1);
  protected readonly isGroup = computed(() => this.chat()?.type === 'GROUP');
  protected readonly initials = initials;
  protected readonly color = avatarColor;
  protected readonly linkify = linkify;
  protected readonly size = fileSize;
  protected readonly icon = fileIcon;

  protected readonly rows = computed<Row[]>(() => {
    const list = this.messages();
    const me = this.me();
    const today = todayIso();
    const yesterday = addDays(today, -1);
    return list.map((m, i) => {
      const prev = list[i - 1];
      const next = list[i + 1];
      const day = isoDate(new Date(m.createdAt));
      const prevDay = prev ? isoDate(new Date(prev.createdAt)) : null;
      const sameRun = (a?: ChatMessage, b?: ChatMessage) =>
        !!a && !!b && a.sender.id === b.sender.id &&
        Math.abs(new Date(b.createdAt).getTime() - new Date(a.createdAt).getTime()) < RUN_GAP_MS &&
        isoDate(new Date(a.createdAt)) === isoDate(new Date(b.createdAt));
      return {
        m,
        mine: m.sender.id === me,
        dayLabel: day !== prevDay ? (day === today ? 'Heute' : day === yesterday ? 'Gestern' : fmt.long(day)) : null,
        firstOfRun: !sameRun(prev, m),
        lastOfRun: !sameRun(m, next),
      };
    });
  });

  /** Lesebestätigung unter meiner letzten Nachricht. */
  protected readonly receipt = computed(() => {
    const me = this.me();
    const mine = [...this.messages()].reverse().find((m) => m.sender.id === me && !m.deleted);
    if (!mine) return null;
    const last = this.messages()[this.messages().length - 1];
    if (last && last.sender.id !== me) return null; // nur zeigen, wenn meine Nachricht die letzte ist
    const readers = this.reads().filter((r) => r.userId !== me && r.lastReadId >= mine.id);
    if (!this.isGroup()) return { id: mine.id, text: readers.length ? 'Gelesen' : 'Zugestellt', names: '' };
    return {
      id: mine.id,
      text: readers.length ? `Gelesen von ${readers.length}` : 'Zugestellt',
      names: readers.map((r) => r.name).join(', '),
    };
  });

  protected readonly typingText = computed(() => {
    const names = Object.values(this.typing()).map((t) => t.name.split(' ')[0]);
    if (!names.length) return '';
    return names.length === 1 ? `${names[0]} schreibt …` : `${names.join(' und ')} schreiben …`;
  });

  constructor() {
    effect(() => {
      const id = this.chatId();
      untracked(() => this.load(id));
    });

    const sub = this.realtime.events.subscribe((e) => {
      if (!('chatId' in e) || e.chatId !== this.chatId()) return;
      switch (e.type) {
        case 'message':
          if (!this.messages().some((m) => m.id === e.message.id)) {
            const stick = this.nearBottom();
            this.messages.update((l) => [...l, e.message]);
            this.clearTyping(e.message.sender.id);
            if (stick || e.message.sender.id === this.me()) this.scrollToBottom();
            this.markRead();
          }
          break;
        case 'message-deleted':
          this.messages.update((l) => l.map((m) => (m.id === e.messageId ? { ...m, deleted: true, body: null, attachments: [] } : m)));
          break;
        case 'read':
          this.reads.update((r) => {
            const rest = r.filter((x) => x.userId !== e.userId);
            const old = r.find((x) => x.userId === e.userId);
            return [...rest, { userId: e.userId, name: old?.name ?? '', lastReadId: e.lastReadId }];
          });
          break;
        case 'poll':
          // Das Ereignis ist für alle gleich: eigene Stimmen und "beenden"-Recht bleiben von hier.
          this.messages.update((l) => l.map((m) => (m.id === e.messageId && m.poll
            ? { ...m, poll: { ...e.poll, myVotes: m.poll.myVotes, canClose: m.poll.canClose && !e.poll.closed } }
            : m)));
          break;
        case 'typing':
          this.typing.update((t) => ({ ...t, [e.userId]: { name: e.name, until: Date.now() + 4000 } }));
          break;
      }
    });
    const resync = this.realtime.reconnected.subscribe(() => this.load(this.chatId(), true));
    const tick = setInterval(() => {
      const now = Date.now();
      const t = this.typing();
      if (Object.values(t).some((x) => x.until < now)) {
        this.typing.set(Object.fromEntries(Object.entries(t).filter(([, x]) => x.until >= now)));
      }
    }, 1000);
    const onVisible = () => document.visibilityState === 'visible' && this.markRead();
    document.addEventListener('visibilitychange', onVisible);
    inject(DestroyRef).onDestroy(() => {
      sub.unsubscribe();
      resync.unsubscribe();
      clearInterval(tick);
      document.removeEventListener('visibilitychange', onVisible);
      this.store.activeChatId.set(null);
    });
  }

  private load(id: number, silent = false): void {
    this.store.activeChatId.set(id);
    if (!silent) {
      this.loading.set(true);
      this.messages.set([]);
      this.chat.set(null);
    }
    this.error.set(null);
    this.api.chat(id).subscribe({ next: (c) => this.chat.set(c), error: (e) => this.error.set(errorMessage(e)) });
    this.api.chatMessages(id).subscribe({
      next: (page) => {
        this.messages.set(page.messages);
        this.reads.set(page.reads);
        this.hasMore.set(page.hasMore);
        this.loading.set(false);
        const target = this.focusMessage();
        if (target && !silent) this.jumpTo(target);
        else this.scrollToBottom();
        this.markRead();
        if (!silent) setTimeout(() => this.composer()?.nativeElement.focus(), 50);
      },
      error: (e) => {
        this.loading.set(false);
        this.error.set(errorMessage(e));
      },
    });
  }

  protected loadOlder(): Promise<void> {
    const first = this.messages()[0];
    if (!first || !this.hasMore() || this.loadingOlder()) return Promise.resolve();
    this.loadingOlder.set(true);
    const el = this.scroller()?.nativeElement;
    const before = el ? el.scrollHeight - el.scrollTop : 0;
    return new Promise((resolve) =>
      this.api.chatMessages(this.chatId(), first.id).subscribe({
        next: (page) => {
          this.messages.update((l) => [...page.messages, ...l]);
          this.hasMore.set(page.hasMore);
          this.loadingOlder.set(false);
          // Scrollposition halten
          requestAnimationFrame(() => {
            if (el) el.scrollTop = el.scrollHeight - before;
            resolve();
          });
        },
        error: () => {
          this.loadingOlder.set(false);
          resolve();
        },
      }),
    );
  }

  protected onScroll(): void {
    const el = this.scroller()?.nativeElement;
    if (el && el.scrollTop < 80) void this.loadOlder();
  }

  /** Springt zu einer Nachricht (lädt bei Bedarf ältere Seiten nach). */
  private async jumpTo(id: number): Promise<void> {
    for (let i = 0; i < 10 && !this.messages().some((m) => m.id === id) && this.hasMore(); i++) {
      await this.loadOlder();
    }
    requestAnimationFrame(() => {
      document.getElementById(`msg-${id}`)?.scrollIntoView({ block: 'center' });
      this.highlight.set(id);
      setTimeout(() => this.highlight.set(null), 2500);
    });
  }

  // ── Senden ────────────────────────────────────────────────

  protected onKeydown(e: KeyboardEvent): void {
    if (e.key === 'Enter' && !e.shiftKey && !e.isComposing) {
      e.preventDefault();
      this.send();
    }
  }

  protected onInput(): void {
    const now = Date.now();
    if (now - this.lastTypingSent > 2500 && this.draft.trim()) {
      this.lastTypingSent = now;
      this.realtime.typing(this.chatId());
    }
    const ta = this.composer()?.nativeElement;
    if (ta) {
      ta.style.height = 'auto';
      ta.style.height = Math.min(ta.scrollHeight, 160) + 'px';
    }
  }

  protected pickFiles(): void {
    this.fileInput()?.nativeElement.click();
  }

  protected onFiles(list: FileList | null): void {
    if (list) this.files.update((f) => [...f, ...Array.from(list)].slice(0, 5));
    const input = this.fileInput()?.nativeElement;
    if (input) input.value = '';
  }

  protected removeFile(i: number): void {
    this.files.update((f) => f.filter((_, idx) => idx !== i));
  }

  protected send(): void {
    const text = this.draft.trim();
    const files = this.files();
    if ((!text && !files.length) || this.sending() !== null) return;
    this.sending.set(0);
    this.api.sendChatMessage(this.chatId(), text, files).subscribe({
      next: (ev) => {
        if (ev.type === HttpEventType.UploadProgress && ev.total) {
          this.sending.set(Math.round((ev.loaded / ev.total) * 100));
        } else if (ev.type === HttpEventType.Response && ev.body) {
          const msg = ev.body;
          this.sending.set(null);
          this.draft = '';
          this.files.set([]);
          const ta = this.composer()?.nativeElement;
          if (ta) {
            ta.value = '';
            ta.style.height = 'auto';
          }
          if (!this.messages().some((m) => m.id === msg.id)) this.messages.update((l) => [...l, msg]);
          this.scrollToBottom();
        }
      },
      error: (e) => {
        this.sending.set(null);
        this.error.set(errorMessage(e));
      },
    });
  }

  protected async remove(m: ChatMessage): Promise<void> {
    const ok = await this.confirm.ask({
      title: 'Nachricht löschen?',
      message: 'Sie wird für alle als „Nachricht gelöscht“ angezeigt.',
      confirmLabel: 'Löschen',
      danger: true,
    });
    if (!ok) return;
    this.api.deleteChatMessage(m.id).subscribe({
      next: () => this.messages.update((l) => l.map((x) => (x.id === m.id ? { ...x, deleted: true, body: null, attachments: [] } : x))),
      error: (e) => this.error.set(errorMessage(e)),
    });
  }

  protected open(a: Attachment): void {
    if (a.previewable) this.preview.set(a);
    else this.api.chatFileBlob(a.id).subscribe((b) => downloadFile(b, a.name));
  }

  protected isImage(a: Attachment): boolean {
    return a.previewable && a.contentType.startsWith('image/');
  }

  protected time(iso: string): string {
    return new Date(iso).toLocaleTimeString('de-AT', { hour: '2-digit', minute: '2-digit' });
  }

  // ── Hilfen ────────────────────────────────────────────────

  private markRead(): void {
    const last = this.messages()[this.messages().length - 1];
    if (!last || document.visibilityState !== 'visible') return;
    const mine = this.reads().find((r) => r.userId === this.me());
    if (mine && mine.lastReadId >= last.id) {
      this.store.markRead(this.chatId());
      return;
    }
    this.api.markChatRead(this.chatId(), last.id).subscribe(() => this.store.markRead(this.chatId()));
  }

  private clearTyping(userId: number): void {
    this.typing.update((t) => {
      const { [userId]: _, ...rest } = t;
      return rest;
    });
  }

  private nearBottom(): boolean {
    const el = this.scroller()?.nativeElement;
    return !el || el.scrollHeight - el.scrollTop - el.clientHeight < 120;
  }

  protected scrollToBottom(): void {
    requestAnimationFrame(() => {
      const el = this.scroller()?.nativeElement;
      if (el) el.scrollTop = el.scrollHeight;
    });
  }

  // ── Umfragen ──────────────────────────────────────────────

  protected openPoll(): void {
    this.pollForm = { question: this.draft.trim(), options: ['', ''], multiple: false, anonymous: false };
    this.pollDialog.set(true);
  }

  protected addOption(): void {
    if (this.pollForm.options.length < 8) this.pollForm.options = [...this.pollForm.options, ''];
  }

  protected removeOption(i: number): void {
    this.pollForm.options = this.pollForm.options.filter((_, j) => j !== i);
  }

  protected trackIndex(i: number): number {
    return i;
  }

  protected pollValid(): boolean {
    return !!this.pollForm.question.trim() && this.pollForm.options.filter((o) => o.trim()).length >= 2;
  }

  protected createPoll(): void {
    if (!this.pollValid()) return;
    const f = this.pollForm;
    this.api.createPoll(this.chatId(), {
      question: f.question.trim(), options: f.options.map((o) => o.trim()).filter(Boolean), multiple: f.multiple, anonymous: f.anonymous,
    }).subscribe({
      next: (m) => {
        this.pollDialog.set(false);
        if (this.draft.trim() === f.question.trim()) this.draft = '';
        // Kann per WebSocket schon da sein: dann durch die persönliche Version ersetzen
        this.messages.update((l) => (l.some((x) => x.id === m.id) ? l.map((x) => (x.id === m.id ? m : x)) : [...l, m]));
        this.scrollToBottom();
      },
      error: (e) => this.error.set(errorMessage(e)),
    });
  }

  protected vote(m: ChatMessage, optionId: number): void {
    const p = m.poll;
    if (!p || p.closed || this.votingOn() === m.id) return;
    const chosen = p.myVotes.includes(optionId)
      ? p.myVotes.filter((v) => v !== optionId)
      : p.multiple ? [...p.myVotes, optionId] : [optionId];
    this.votingOn.set(m.id);
    this.api.votePoll(m.id, chosen).subscribe({
      next: (poll) => {
        this.votingOn.set(null);
        this.setPoll(m.id, poll);
      },
      error: (e) => {
        this.votingOn.set(null);
        this.error.set(errorMessage(e));
      },
    });
  }

  protected async closePoll(m: ChatMessage): Promise<void> {
    const ok = await this.confirm.ask({ title: 'Umfrage beenden?', message: 'Danach kann niemand mehr abstimmen.', confirmLabel: 'Beenden' });
    if (!ok) return;
    this.api.closePoll(m.id).subscribe({ next: (poll) => this.setPoll(m.id, poll), error: (e) => this.error.set(errorMessage(e)) });
  }

  private setPoll(messageId: number, poll: Poll): void {
    this.messages.update((l) => l.map((x) => (x.id === messageId ? { ...x, poll } : x)));
  }

  protected pct(p: Poll, votes: number): number {
    return p.totalVoters ? Math.round((votes / p.totalVoters) * 100) : 0;
  }
}
