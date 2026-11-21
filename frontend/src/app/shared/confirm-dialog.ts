import { ChangeDetectionStrategy, Component, ElementRef, effect, inject, viewChild } from '@angular/core';
import { ConfirmService } from './confirm.service';

@Component({
  selector: 'sh-confirm-dialog',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '(document:keydown.escape)': 'confirm.current() && confirm.answer(false)' },
  template: `
    @if (confirm.current(); as c) {
      <div class="backdrop" (click)="confirm.answer(false)"></div>
      <div class="box" role="alertdialog" aria-modal="true" [attr.aria-label]="c.title">
        <h2>{{ c.title }}</h2>
        @if (c.message) { <p>{{ c.message }}</p> }
        <div class="actions">
          <button type="button" class="btn" (click)="confirm.answer(false)">Abbrechen</button>
          <button #ok type="button" class="btn primary" [class.danger]="c.danger" (click)="confirm.answer(true)">
            {{ c.confirmLabel }}
          </button>
        </div>
      </div>
    }
  `,
  styles: `
    .backdrop { position: fixed; inset: 0; z-index: 70; background: rgba(15, 17, 24, 0.45); }
    .box {
      position: fixed; z-index: 71; left: 50%; top: 50%; transform: translate(-50%, -50%);
      width: min(420px, calc(100vw - 2rem)); padding: 1.5rem; display: grid; gap: 0.75rem;
      background: var(--surface); border-radius: var(--r-lg); box-shadow: var(--shadow-pop);
    }
    h2 { font-size: var(--t-lg); }
    p { color: var(--ink-2); }
    .actions { display: flex; justify-content: flex-end; gap: 0.5rem; margin-top: 0.5rem; }
    .danger { background: var(--cancel); border-color: var(--cancel); color: #fff; }
  `,
})
export class ConfirmDialog {
  protected readonly confirm = inject(ConfirmService);
  private readonly ok = viewChild<ElementRef<HTMLButtonElement>>('ok');

  constructor() {
    effect(() => this.ok()?.nativeElement.focus());
  }
}
