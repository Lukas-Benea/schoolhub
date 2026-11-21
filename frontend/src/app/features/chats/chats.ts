import { ChangeDetectionStrategy, Component, computed, inject, input, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { Subject, debounceTime, distinctUntilChanged, switchMap, of, catchError } from 'rxjs';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Api } from '../../core/api.service';
import { ChatSearchHit, Contact } from '../../core/api.types';
import { AuthService } from '../../core/auth.service';
import { ChatStore } from '../../core/chat-store.service';
import { relativeTime } from '../../core/dates';
import { errorMessage } from '../../core/errors';
import { RealtimeService } from '../../core/realtime.service';
import { avatarColor, initials } from '../../shared/files';
import { Icon } from '../../shared/icon';
import { Conversation } from './conversation';
import { NewChatDialog } from './new-chat-dialog';

@Component({
  selector: 'sh-chats',
  imports: [RouterLink, Icon, Conversation, NewChatDialog],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './chats.html',
  styleUrl: './chats.scss',
})
export class ChatsPage {
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  protected readonly store = inject(ChatStore);
  protected readonly auth = inject(AuthService);
  protected readonly realtime = inject(RealtimeService);

  /** Route-Parameter /chats/:id und ?nachricht=… */
  readonly id = input<string>();
  readonly nachricht = input<string>();

  protected readonly activeId = computed(() => (this.id() ? Number(this.id()) : null));
  protected readonly focusMessage = computed(() => (this.nachricht() ? Number(this.nachricht()) : null));
  protected readonly newChatOpen = signal(false);
  protected readonly query = signal('');
  protected readonly hits = signal<ChatSearchHit[] | null>(null);
  protected readonly error = signal<string | null>(null);
  private readonly query$ = new Subject<string>();

  protected readonly rel = relativeTime;
  protected readonly initials = initials;
  protected readonly color = avatarColor;

  constructor() {
    this.store.refresh();
    this.query$
      .pipe(
        debounceTime(250),
        distinctUntilChanged(),
        switchMap((q) => (q.trim().length < 2 ? of(null) : this.api.searchChats(q).pipe(catchError(() => of([]))))),
        takeUntilDestroyed(),
      )
      .subscribe((h) => this.hits.set(h));
  }

  protected onSearch(q: string): void {
    this.query.set(q);
    this.query$.next(q);
  }

  protected openChat(id: number, messageId?: number): void {
    void this.router.navigate(['/chats', id], { queryParams: messageId ? { nachricht: messageId } : {} });
  }

  protected startChat(c: Contact): void {
    this.newChatOpen.set(false);
    this.api.openDirectChat(c.id).subscribe({
      next: (chat) => {
        this.store.upsert(chat);
        this.openChat(chat.id);
      },
      error: (e) => this.error.set(errorMessage(e)),
    });
  }

  protected backToList(): void {
    void this.router.navigate(['/chats']);
  }
}
