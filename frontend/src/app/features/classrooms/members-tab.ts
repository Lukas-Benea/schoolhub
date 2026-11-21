import { ChangeDetectionStrategy, Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { Router } from '@angular/router';
import { Api } from '../../core/api.service';
import { ChatStore } from '../../core/chat-store.service';
import { Icon } from '../../shared/icon';
import { ClassroomDetail, Member } from '../../core/api.types';
import { errorMessage } from '../../core/errors';
import { ConfirmService } from '../../shared/confirm.service';
import { avatarColor, initials } from '../../shared/files';

@Component({
  selector: 'sh-members-tab',
  imports: [Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (error()) {
      <p class="alert" role="alert">{{ error() }}</p>
    }
    @if (members()) {
      @for (g of groups(); track g.title) {
        @if (g.list.length) {
          <section>
            <h2>{{ g.title }} <span>{{ g.list.length }}</span></h2>
            <ul>
              @for (m of g.list; track m.userId) {
                <li [class.pending]="!m.registered">
                  <span class="avatar" [style.background]="m.registered ? color(m.userId) : null" aria-hidden="true">{{ initials(m.displayName) }}</span>
                  <span class="who">
                    <strong>{{ m.displayName }} @if (m.me) { <em>Du</em> }</strong>
                    <small>
                      {{ m.roleLabel }}@if (!m.registered) {, noch nicht bei SchoolHub angemeldet}
                    </small>
                  </span>
                  @if (!m.me && classroom().myRole !== 'ADMIN') {
                    <button type="button" class="btn ghost icon small" (click)="message(m)" [attr.aria-label]="'Nachricht an ' + m.displayName" title="Nachricht schreiben">
                      <sh-icon name="message" [size]="16" />
                    </button>
                  }
                  @if (classroom().perms.canModerate && m.role !== 'TEACHER') {
                    <button type="button" class="btn small" [class.ghost]="m.role === 'STUDENT'" (click)="toggleRep(m)">
                      {{ m.role === 'CLASS_REP' ? 'Rolle entfernen' : 'Zur Klassensprecher:in ernennen' }}
                    </button>
                  }
                </li>
              }
            </ul>
          </section>
        }
      }
      @if (classroom().perms.canModerate) {
        <p class="hint">Klassensprecher:innen dürfen Ankündigungen schreiben und Ordner anlegen.</p>
      }
    } @else if (!error()) {
      <div class="skeleton" style="height: 320px"></div>
    }
  `,
  styles: `
    :host { display: grid; gap: 1.75rem; }
    h2 { display: flex; align-items: baseline; gap: 0.5rem; margin-bottom: 0.5rem; font-size: var(--t-lg); }
    h2 span { color: var(--ink-3); font-size: var(--t-sm); font-weight: 600; }
    ul { list-style: none; margin: 0; padding: 0; border-radius: var(--r-lg); border: 1px solid var(--line); background: var(--surface); }
    li { display: flex; align-items: center; gap: 0.75rem; padding: 0.625rem 0.75rem 0.625rem 1rem; border-bottom: 1px solid var(--line); }
    li:last-child { border-bottom: 0; }
    .avatar { display: grid; place-items: center; flex-shrink: 0; width: 36px; height: 36px; border-radius: 50%;
      background: var(--surface-2); color: #fff; font-weight: 700; font-size: var(--t-xs); }
    li.pending .avatar { color: var(--ink-3); border: 1px dashed var(--line-strong); }
    .who { flex: 1; min-width: 0; display: grid; line-height: 1.3; }
    .who small { color: var(--ink-3); font-size: var(--t-xs); }
    em { margin-left: 0.25rem; padding: 0 0.4rem; border-radius: 999px; background: var(--accent-soft); color: var(--accent);
      font-style: normal; font-size: var(--t-xs); }
    .hint { color: var(--ink-3); font-size: var(--t-sm); }
    @media (max-width: 600px) { li { flex-wrap: wrap; } li .btn { margin-left: 48px; } }
  `,
})
export class MembersTab {
  private readonly api = inject(Api);
  private readonly confirm = inject(ConfirmService);
  private readonly router = inject(Router);
  private readonly chats = inject(ChatStore);
  readonly classroom = input.required<ClassroomDetail>();

  protected readonly members = signal<Member[] | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly initials = initials;
  protected readonly color = avatarColor;

  protected readonly groups = computed(() => {
    const list = this.members() ?? [];
    return [
      { title: 'Lehrkräfte', list: list.filter((m) => m.role === 'TEACHER') },
      { title: 'Klassensprecher:innen', list: list.filter((m) => m.role === 'CLASS_REP') },
      { title: 'Schüler:innen', list: list.filter((m) => m.role === 'STUDENT') },
    ];
  });

  constructor() {
    effect(() => {
      const id = this.classroom().id;
      untracked(() =>
        this.api.members(id).subscribe({ next: (m) => this.members.set(m), error: (e) => this.error.set(errorMessage(e)) }),
      );
    });
  }

  protected message(m: Member): void {
    this.api.openDirectChat(m.userId).subscribe({
      next: (chat) => {
        this.chats.upsert(chat);
        void this.router.navigate(['/chats', chat.id]);
      },
      error: (e) => this.error.set(errorMessage(e)),
    });
  }

  protected async toggleRep(m: Member): Promise<void> {
    const toRep = m.role === 'STUDENT';
    const ok = await this.confirm.ask({
      title: toRep ? `${m.displayName} zur Klassensprecher:in ernennen?` : `Rolle von ${m.displayName} entfernen?`,
      message: toRep
        ? 'Klassensprecher:innen dürfen Ankündigungen schreiben und Ordner anlegen.'
        : `${m.displayName} ist danach wieder Schüler:in ohne Schreibrechte.`,
      confirmLabel: toRep ? 'Ernennen' : 'Entfernen',
    });
    if (!ok) return;
    this.api.setMemberRole(this.classroom().id, m.userId, toRep ? 'CLASS_REP' : 'STUDENT').subscribe({
      next: (list) => this.members.set(list),
      error: (e) => this.error.set(errorMessage(e)),
    });
  }
}
