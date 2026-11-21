import { ChangeDetectionStrategy, Component, DestroyRef, inject, input, output, signal } from '@angular/core';
import { Api } from '../core/api.service';

/** Bild-Anhang im Chat – wird mit JWT geladen und als Vorschaubild gezeigt. */
@Component({
  selector: 'sh-chat-image',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <button type="button" (click)="open.emit()" [attr.aria-label]="'Bild ' + name() + ' öffnen'">
      @if (url()) {
        <img [src]="url()" [alt]="name()" (load)="loaded.emit()" />
      } @else {
        <span class="ph skeleton"></span>
      }
    </button>
  `,
  styles: `
    button { display: block; padding: 0; border: 0; background: none; cursor: zoom-in; border-radius: 12px; overflow: hidden; }
    img { display: block; max-width: min(280px, 100%); max-height: 260px; object-fit: cover; }
    .ph { display: block; width: 200px; height: 140px; border-radius: 12px; }
  `,
})
export class ChatImage {
  private readonly api = inject(Api);
  readonly fileId = input.required<number>();
  readonly name = input('');
  readonly open = output<void>();
  readonly loaded = output<void>();
  protected readonly url = signal<string | null>(null);

  constructor() {
    const destroy = inject(DestroyRef);
    queueMicrotask(() =>
      this.api.chatFileBlob(this.fileId()).subscribe((blob) => {
        const u = URL.createObjectURL(blob);
        destroy.onDestroy(() => URL.revokeObjectURL(u));
        this.url.set(u);
      }),
    );
  }
}
