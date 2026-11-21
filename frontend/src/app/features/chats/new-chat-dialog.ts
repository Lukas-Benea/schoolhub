import { ChangeDetectionStrategy, Component, ElementRef, computed, effect, inject, output, signal, viewChild } from '@angular/core';
import { Api } from '../../core/api.service';
import { Contact } from '../../core/api.types';
import { errorMessage } from '../../core/errors';
import { avatarColor, initials } from '../../shared/files';
import { Icon } from '../../shared/icon';

@Component({
  selector: 'sh-new-chat-dialog',
  imports: [Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '(document:keydown.escape)': 'closed.emit()' },
  template: `
    <div class="backdrop" (click)="closed.emit()"></div>
    <section class="box" role="dialog" aria-modal="true" aria-label="Neuer Chat">
      <header>
        <h2>Neuer Chat</h2>
        <button type="button" class="btn ghost icon" (click)="closed.emit()" aria-label="Schließen"><sh-icon name="close" /></button>
      </header>
      <div class="search">
        <sh-icon name="search" [size]="18" />
        <input #q type="search" placeholder="Name suchen" aria-label="Name suchen" [value]="query()" (input)="query.set(q.value)" />
      </div>
      <div class="list">
        @if (error()) { <p class="alert">{{ error() }}</p> }
        @for (g of groups(); track g.title) {
          @if (g.list.length) {
            <h3>{{ g.title }}</h3>
            @for (c of g.list; track c.id) {
              <button type="button" class="row" (click)="picked.emit(c)">
                <span class="avatar" [style.background]="color(c.id)">{{ initials(c.name) }}</span>
                <span class="who"><strong>{{ c.name }}</strong><small>{{ c.label }}</small></span>
              </button>
            }
          }
        }
        @if (contacts() && !total()) {
          <p class="empty">
            @if (query()) { Niemand gefunden. } @else { Du kannst Personen aus deinen Klassen schreiben. Noch ist niemand da. }
          </p>
        }
      </div>
    </section>
  `,
  styles: `
    :host { position: fixed; inset: 0; z-index: 55; display: grid; place-items: start center; padding: 10vh 1rem 1rem; }
    .backdrop { position: absolute; inset: 0; background: rgba(15, 17, 24, 0.45); }
    .box { position: relative; width: min(460px, 100%); max-height: 76vh; display: flex; flex-direction: column;
      background: var(--surface); border-radius: var(--r-lg); box-shadow: var(--shadow-pop); overflow: hidden; }
    header { display: flex; align-items: center; justify-content: space-between; padding: 1rem 0.75rem 0.5rem 1.25rem; }
    h2 { font-size: var(--t-lg); }
    .search { display: flex; align-items: center; gap: 0.5rem; margin: 0 1rem 0.5rem; padding: 0 0.75rem;
      border: 1px solid var(--line-strong); border-radius: var(--r-md); color: var(--ink-3); }
    .search:focus-within { border-color: var(--accent); }
    .search input { flex: 1; height: 42px; border: 0; background: none; }
    .search input:focus { outline: none; }
    .list { overflow-y: auto; padding: 0 0.5rem 0.75rem; }
    h3 { padding: 0.75rem 0.75rem 0.25rem; font-size: var(--t-xs); color: var(--ink-3); }
    .row { display: flex; align-items: center; gap: 0.75rem; width: 100%; padding: 0.5rem 0.75rem; border: 0;
      border-radius: var(--r-md); background: none; text-align: left; cursor: pointer; }
    .row:hover, .row:focus-visible { background: var(--accent-soft); }
    .avatar { display: grid; place-items: center; width: 36px; height: 36px; border-radius: 50%; color: #fff;
      font-weight: 700; font-size: var(--t-xs); flex-shrink: 0; }
    .who { display: grid; line-height: 1.3; }
    .who small { color: var(--ink-3); font-size: var(--t-xs); }
    .empty { padding: 1rem 0.75rem; color: var(--ink-3); font-size: var(--t-sm); }
    @media (max-width: 760px) { :host { padding: 0; place-items: stretch; } .box { width: 100%; max-height: none; border-radius: 0; } }
  `,
})
export class NewChatDialog {
  private readonly api = inject(Api);
  readonly closed = output<void>();
  readonly picked = output<Contact>();

  protected readonly contacts = signal<Contact[] | null>(null);
  protected readonly query = signal('');
  protected readonly error = signal<string | null>(null);
  protected readonly initials = initials;
  protected readonly color = avatarColor;
  private readonly input = viewChild.required<ElementRef<HTMLInputElement>>('q');

  protected readonly groups = computed(() => {
    const q = this.query().trim().toLowerCase();
    const list = (this.contacts() ?? []).filter((c) => !q || c.name.toLowerCase().includes(q) || c.label.toLowerCase().includes(q));
    return [
      { title: 'Lehrkräfte', list: list.filter((c) => c.group === 'TEACHER') },
      { title: 'Schüler:innen', list: list.filter((c) => c.group === 'STUDENT') },
    ];
  });

  protected readonly total = computed(() => this.groups().reduce((n, g) => n + g.list.length, 0));

  constructor() {
    this.api.chatContacts().subscribe({ next: (c) => this.contacts.set(c), error: (e) => this.error.set(errorMessage(e)) });
    effect(() => this.input().nativeElement.focus());
  }
}
