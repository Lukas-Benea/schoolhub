import { HttpEventType } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, ElementRef, computed, inject, input, output, signal, viewChild } from '@angular/core';
import { Api } from '../../core/api.service';
import { CourseDetail, CourseItem } from '../../core/api.types';
import { fileSize } from '../../core/dates';
import { errorMessage } from '../../core/errors';
import { checkUpload, dueLabel } from '../../shared/due';
import { fileIcon } from '../../shared/files';
import { Icon } from '../../shared/icon';

/** Abgabe: Dateien ziehen oder auswählen, vorab prüfen, hochladen, Bestätigung zeigen. */
@Component({
  selector: 'sh-submit-dialog',
  imports: [Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '(document:keydown.escape)': 'close()' },
  template: `
    <div class="backdrop" (click)="close()"></div>
    <section class="dialog" role="dialog" aria-modal="true" aria-labelledby="submit-title">
      @if (done(); as d) {
        <div class="done" role="status">
          <span class="check"><sh-icon name="check" [size]="28" /></span>
          <h2 id="submit-title">Abgegeben</h2>
          <p>„{{ item().title }}“ ist am {{ d }} eingegangen. Du kannst bis zur Frist jederzeit neu abgeben.</p>
          <button type="button" class="btn primary" (click)="close()">Fertig</button>
        </div>
      } @else {
        <header>
          <h2 id="submit-title">{{ item().mySubmission ? 'Neu abgeben' : 'Abgeben' }}</h2>
          <p class="sub">{{ item().title }}@if (item().dueAt) {, fällig {{ due(item().dueAt!) }}}</p>
        </header>

        @if (late()) {
          <p class="alert">Die Frist ist vorbei. Die Abgabe wird als „zu spät“ markiert.</p>
        }
        @if (item().mySubmission) {
          <p class="hint">Eine neue Abgabe ersetzt deine bisherige vollständig.</p>
        }

        <label class="drop" [class.over]="over()" (dragover)="onDragOver($event)" (dragleave)="over.set(false)" (drop)="onDrop($event)">
          <input #picker type="file" multiple (change)="add(picker.files); picker.value = ''" [attr.accept]="accept()" />
          <sh-icon name="upload" [size]="24" />
          <strong>Dateien hierher ziehen oder auswählen</strong>
          <small>
            @if (item().allowedTypes.length) { Erlaubt: {{ item().allowedTypes.join(', ') }}, } @else { Alle Dateitypen, }
            je höchstens {{ maxMb() }} MB, bis zu 10 Dateien.
          </small>
        </label>

        @if (files().length) {
          <ul class="files">
            @for (f of files(); track $index) {
              <li>
                <sh-icon [name]="icon(f)" [size]="18" />
                <span class="name" [title]="f.name">{{ f.name }}</span>
                <span class="size">{{ size(f.size) }}</span>
                <button type="button" class="btn ghost icon small" (click)="remove($index)" [attr.aria-label]="f.name + ' entfernen'" [disabled]="progress() !== null">
                  <sh-icon name="close" [size]="14" />
                </button>
              </li>
            }
          </ul>
        }

        @if (problem()) { <p class="alert" role="alert">{{ problem() }}</p> }
        @if (progress() !== null) {
          <div class="progress" role="progressbar" [attr.aria-valuenow]="progress()" aria-valuemin="0" aria-valuemax="100">
            <span [style.width.%]="progress()"></span>
          </div>
        }

        <footer>
          <button type="button" class="btn" (click)="close()" [disabled]="progress() !== null">Abbrechen</button>
          <button type="button" class="btn primary" (click)="submit()" [disabled]="!files().length || !!problem() || progress() !== null">
            {{ progress() !== null ? 'Wird hochgeladen …' : 'Abgeben' }}
          </button>
        </footer>
      }
    </section>
  `,
  styleUrl: './dialogs.scss',
})
export class SubmitDialog {
  private readonly api = inject(Api);
  readonly courseId = input.required<number>();
  readonly item = input.required<CourseItem>();
  readonly maxUploadMb = input.required<number>();
  readonly closed = output<void>();
  readonly submitted = output<CourseDetail>();

  protected readonly files = signal<File[]>([]);
  protected readonly over = signal(false);
  protected readonly progress = signal<number | null>(null);
  protected readonly serverError = signal<string | null>(null);
  protected readonly done = signal<string | null>(null);
  private readonly picker = viewChild<ElementRef<HTMLInputElement>>('picker');

  protected readonly maxMb = computed(() => Math.min(this.item().maxMb ?? this.maxUploadMb(), this.maxUploadMb()));
  protected readonly late = computed(() => !!this.item().dueAt && new Date(this.item().dueAt!).getTime() < Date.now());
  protected readonly accept = computed(() => (this.item().allowedTypes.length ? this.item().allowedTypes.map((t) => '.' + t).join(',') : null));
  protected readonly problem = computed(() => {
    if (this.serverError()) return this.serverError();
    if (!this.files().length) return null;
    return checkUpload(this.files(), this.item().allowedTypes, this.maxMb());
  });

  protected readonly due = dueLabel;
  protected readonly size = fileSize;

  protected icon(f: File): string {
    return fileIcon(f.type || 'application/octet-stream');
  }

  protected onDragOver(e: DragEvent): void {
    e.preventDefault();
    this.over.set(true);
  }

  protected onDrop(e: DragEvent): void {
    e.preventDefault();
    this.over.set(false);
    this.add(e.dataTransfer?.files ?? null);
  }

  protected add(list: FileList | null): void {
    if (!list) return;
    this.serverError.set(null);
    this.files.update((f) => [...f, ...Array.from(list)]);
  }

  protected remove(i: number): void {
    this.serverError.set(null);
    this.files.update((f) => f.filter((_, j) => j !== i));
  }

  protected submit(): void {
    if (this.problem() || !this.files().length) return;
    this.progress.set(0);
    this.api.submitCourseItem(this.courseId(), this.item().id, this.files()).subscribe({
      next: (ev) => {
        if (ev.type === HttpEventType.UploadProgress && ev.total) {
          this.progress.set(Math.round((ev.loaded / ev.total) * 100));
        } else if (ev.type === HttpEventType.Response && ev.body) {
          this.progress.set(null);
          const mine = ev.body.sections.flatMap((s) => s.items).find((i) => i.id === this.item().id)?.mySubmission;
          this.done.set(mine ? new Date(mine.submittedAt).toLocaleString('de-AT', { dateStyle: 'medium', timeStyle: 'short' }) : 'eben');
          this.submitted.emit(ev.body);
        }
      },
      error: (e) => {
        this.progress.set(null);
        this.serverError.set(errorMessage(e));
      },
    });
  }

  protected close(): void {
    if (this.progress() !== null) return;
    this.closed.emit();
  }
}
