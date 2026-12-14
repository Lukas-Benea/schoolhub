import { ChangeDetectionStrategy, Component, DestroyRef, inject, input, output, signal } from '@angular/core';
import { DomSanitizer, SafeResourceUrl } from '@angular/platform-browser';
import { Observable } from 'rxjs';
import { Api } from '../core/api.service';
import { fileSize } from '../core/dates';
import { errorMessage } from '../core/errors';
import { Icon } from './icon';
import { downloadFile } from './files';

export interface PreviewTarget {
  id: number;
  name: string;
  contentType: string;
  size: number;
}

/** Vorschau für PDF, Bilder, Text, Audio und Video – der Inhalt wird mit JWT geladen und als Blob angezeigt. */
@Component({
  selector: 'sh-file-preview',
  imports: [Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '(document:keydown.escape)': 'closed.emit()' },
  template: `
    <div class="backdrop" (click)="closed.emit()"></div>
    <section class="frame" role="dialog" aria-modal="true" [attr.aria-label]="'Vorschau ' + file().name">
      <header>
        <div class="title">
          <strong>{{ file().name }}</strong>
          <small>{{ size(file().size) }}</small>
        </div>
        <button type="button" class="btn small" (click)="download()"><sh-icon name="download" [size]="16" /> Herunterladen</button>
        <button type="button" class="btn ghost icon" (click)="closed.emit()" aria-label="Schließen"><sh-icon name="close" /></button>
      </header>
      <div class="body">
        @if (error()) {
          <p class="alert">{{ error() }}</p>
        } @else if (!url()) {
          <div class="skeleton fill"></div>
        } @else {
          @switch (kind()) {
            @case ('pdf') { <iframe [src]="safeUrl()" title="PDF-Vorschau"></iframe> }
            @case ('image') { <img [src]="url()" [alt]="file().name" /> }
            @case ('video') { <video [src]="url()" controls></video> }
            @case ('audio') { <audio [src]="url()" controls></audio> }
            @case ('text') { <pre>{{ text() }}</pre> }
          }
        }
      </div>
    </section>
  `,
  styles: `
    :host { position: fixed; inset: 0; z-index: 60; display: grid; place-items: center; padding: 1rem; }
    .backdrop { position: absolute; inset: 0; background: rgba(15, 17, 24, 0.6); }
    .frame {
      position: relative; width: min(980px, 100%); height: min(88dvh, 100%); display: flex; flex-direction: column;
      background: var(--surface); border-radius: var(--r-lg); box-shadow: var(--shadow-pop); overflow: hidden;
    }
    header { display: flex; align-items: center; gap: 0.75rem; padding: 0.75rem 0.75rem 0.75rem 1.25rem; border-bottom: 1px solid var(--line); }
    .title { flex: 1; min-width: 0; display: grid; line-height: 1.3; }
    .title strong { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
    .title small { color: var(--ink-3); font-size: var(--t-xs); }
    .body { flex: 1; min-height: 0; display: grid; place-items: center; background: var(--surface-2); }
    iframe, .fill { width: 100%; height: 100%; border: 0; border-radius: 0; }
    img, video { max-width: 100%; max-height: 100%; object-fit: contain; }
    pre {
      align-self: stretch; justify-self: stretch; margin: 0; padding: 1.25rem; overflow: auto;
      background: var(--surface); font-size: var(--t-sm); white-space: pre-wrap; font-family: ui-monospace, monospace;
    }
    .alert { margin: 1rem; }
    @media (max-width: 760px) { :host { padding: 0; } .frame { height: 100dvh; border-radius: 0; } }
  `,
})
export class FilePreview {
  private readonly api = inject(Api);
  private readonly sanitizer = inject(DomSanitizer);

  readonly file = input.required<PreviewTarget>();
  /** Woher die Datei kommt: Klassenraum-Ablage oder Chat. */
  readonly source = input<'files' | 'chat'>('files');
  /** Eigene Quelle (z. B. Moodle-Datei über SchoolHub); hat Vorrang vor {@link source}. */
  readonly loader = input<Observable<Blob> | null>(null);
  readonly closed = output<void>();

  protected readonly url = signal<string | null>(null);
  protected readonly safeUrl = signal<SafeResourceUrl | null>(null);
  protected readonly text = signal('');
  protected readonly error = signal<string | null>(null);
  protected readonly size = fileSize;
  private blob: Blob | null = null;

  protected kind(): 'pdf' | 'image' | 'video' | 'audio' | 'text' {
    const t = this.file().contentType;
    if (t === 'application/pdf') return 'pdf';
    if (t.startsWith('image/')) return 'image';
    if (t.startsWith('video/')) return 'video';
    if (t.startsWith('audio/')) return 'audio';
    return 'text';
  }

  constructor() {
    const destroy = inject(DestroyRef);
    queueMicrotask(() => {
      const load = this.loader() ?? (this.source() === 'chat' ? this.api.chatFileBlob(this.file().id) : this.api.fileBlob(this.file().id));
      load.subscribe({
        next: async (blob) => {
          this.blob = blob;
          const typed = new Blob([blob], { type: this.file().contentType });
          const url = URL.createObjectURL(typed);
          destroy.onDestroy(() => URL.revokeObjectURL(url));
          if (this.kind() === 'text') this.text.set(await blob.text());
          this.safeUrl.set(this.sanitizer.bypassSecurityTrustResourceUrl(url));
          this.url.set(url);
        },
        error: (e) => this.error.set(errorMessage(e, 'Die Datei konnte nicht geladen werden.')),
      });
    });
  }

  protected download(): void {
    if (this.blob) downloadFile(this.blob, this.file().name);
  }
}
