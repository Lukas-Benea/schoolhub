import { HttpEventType } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, ElementRef, computed, inject, input, output, signal, viewChild } from '@angular/core';
import { Api } from '../../core/api.service';
import { MoodleAssignmentDetail } from '../../core/api.types';
import { fileSize, fmt, isoDate } from '../../core/dates';
import { errorMessage } from '../../core/errors';
import { Icon } from '../../shared/icon';

/** Detail einer Moodle-Aufgabe: Beschreibung, eigene Dateien, Entwurf hochladen, endgültig abgeben. */
@Component({
  selector: 'sh-assignment-sheet',
  imports: [Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '(document:keydown.escape)': 'confirmOpen() ? confirmOpen.set(false) : closed.emit()' },
  templateUrl: './assignment-sheet.html',
  styleUrl: './assignment-sheet.scss',
})
export class AssignmentSheet {
  private readonly api = inject(Api);

  readonly assignmentId = input.required<number>();
  readonly closed = output<void>();
  readonly changed = output<void>();

  protected readonly detail = signal<MoodleAssignmentDetail | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly picked = signal<File[]>([]);
  protected readonly uploading = signal<number | null>(null);
  protected readonly submitting = signal(false);
  protected readonly confirmOpen = signal(false);
  protected readonly checked = signal(false);
  protected readonly statementAccepted = signal(false);
  protected readonly dragging = signal(false);
  private readonly fileInput = viewChild<ElementRef<HTMLInputElement>>('fileInput');

  protected readonly size = fileSize;
  protected readonly fmt = fmt;

  protected readonly dueText = computed(() => {
    const d = this.detail()?.assignment.dueDate;
    if (!d) return 'Ohne Abgabefrist';
    const date = new Date(d);
    return `${fmt.long(isoDate(date))}, ${date.toLocaleTimeString('de-AT', { hour: '2-digit', minute: '2-digit' })} Uhr`;
  });

  protected readonly canConfirm = computed(() => {
    const d = this.detail();
    return !!d && this.checked() && (!d.requiresStatement || this.statementAccepted()) && !this.submitting();
  });

  ngOnInit(): void {
    this.load();
  }

  private load(): void {
    this.api.moodleAssignment(this.assignmentId()).subscribe({
      next: (d) => this.detail.set(d),
      error: (e) => this.error.set(errorMessage(e)),
    });
  }

  protected pick(): void {
    this.fileInput()?.nativeElement.click();
  }

  protected onPicked(list: FileList | null): void {
    if (list) this.addFiles(Array.from(list));
    const el = this.fileInput()?.nativeElement;
    if (el) el.value = '';
  }

  protected onDrop(e: DragEvent): void {
    e.preventDefault();
    this.dragging.set(false);
    if (this.detail()?.canEdit) this.addFiles(Array.from(e.dataTransfer?.files ?? []));
  }

  private addFiles(files: File[]): void {
    const d = this.detail();
    if (!d) return;
    const tooBig = files.find((f) => f.size > d.maxBytes);
    if (tooBig) {
      this.error.set(`„${tooBig.name}“ ist größer als ${fileSize(d.maxBytes)}.`);
      return;
    }
    const next = [...this.picked(), ...files];
    if (d.maxFiles > 0 && next.length > d.maxFiles) {
      this.error.set(`Für diese Aufgabe sind höchstens ${d.maxFiles} ${d.maxFiles === 1 ? 'Datei' : 'Dateien'} erlaubt.`);
      this.picked.set(next.slice(0, d.maxFiles));
      return;
    }
    this.error.set(null);
    this.picked.set(next);
  }

  protected removePicked(i: number): void {
    this.picked.update((l) => l.filter((_, idx) => idx !== i));
  }

  protected saveDraft(): void {
    const files = this.picked();
    if (!files.length) return;
    this.uploading.set(0);
    this.error.set(null);
    this.api.moodleSaveDraft(this.assignmentId(), files).subscribe({
      next: (ev) => {
        if (ev.type === HttpEventType.UploadProgress && ev.total) {
          this.uploading.set(Math.round((ev.loaded / ev.total) * 100));
        } else if (ev.type === HttpEventType.Response && ev.body) {
          this.uploading.set(null);
          this.picked.set([]);
          this.detail.set(ev.body);
          this.changed.emit();
        }
      },
      error: (e) => {
        this.uploading.set(null);
        this.error.set(errorMessage(e));
      },
    });
  }

  protected openConfirm(): void {
    this.checked.set(false);
    this.statementAccepted.set(false);
    this.confirmOpen.set(true);
  }

  protected submit(): void {
    if (!this.canConfirm()) return;
    this.submitting.set(true);
    this.api.moodleSubmit(this.assignmentId(), this.statementAccepted()).subscribe({
      next: (d) => {
        this.submitting.set(false);
        this.confirmOpen.set(false);
        this.detail.set(d);
        this.changed.emit();
      },
      error: (e) => {
        this.submitting.set(false);
        this.confirmOpen.set(false);
        this.error.set(errorMessage(e));
      },
    });
  }
}
