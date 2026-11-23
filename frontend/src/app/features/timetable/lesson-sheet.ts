import { ChangeDetectionStrategy, Component, DestroyRef, ElementRef, effect, inject, input, output, signal, viewChild } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { Api } from '../../core/api.service';
import { CourseUpcoming, Lesson } from '../../core/api.types';
import { fmt, hm } from '../../core/dates';
import { errorMessage } from '../../core/errors';
import { Icon } from '../../shared/icon';
import { changeSentence } from '../../shared/lesson-format';
import { dueLabel } from '../../shared/due';

export const SUBJECT_PALETTE = [
  '#4F7CFF', '#0090FF', '#12A594', '#30A46C', '#46A758', '#FFB224',
  '#F76B15', '#E5484D', '#D6409F', '#8E4EC6', '#7C66DC', '#978365',
];

@Component({
  selector: 'sh-lesson-sheet',
  imports: [Icon, FormsModule, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '(document:keydown.escape)': 'closed.emit()' },
  templateUrl: './lesson-sheet.html',
  styleUrl: './lesson-sheet.scss',
})
export class LessonSheet {
  private readonly api = inject(Api);

  readonly lesson = input.required<Lesson>();
  /** Fremder Plan (Klasse, Lehrkraft, Raum): keine eigenen Notizen. */
  readonly foreign = input(false);
  /** Fällige Kurs-Aufgaben in diesem Fach. */
  readonly due = input<CourseUpcoming[]>([]);
  readonly closed = output<void>();
  readonly changed = output<{ key?: string; subject?: string; color?: string; note?: string | null }>();

  protected readonly palette = SUBJECT_PALETTE;
  protected readonly hm = hm;
  protected readonly fmt = fmt;
  protected readonly changeSentence = changeSentence;
  protected readonly dueLabel = dueLabel;

  protected note = '';
  protected readonly noteState = signal<'idle' | 'saving' | 'saved'>('idle');
  protected readonly error = signal<string | null>(null);
  private readonly panel = viewChild.required<ElementRef<HTMLElement>>('panel');
  private readonly previousFocus = document.activeElement as HTMLElement | null;

  constructor() {
    effect(() => {
      this.note = this.lesson().note ?? '';
      this.noteState.set('idle');
    });
    effect(() => this.panel().nativeElement.focus());
    inject(DestroyRef).onDestroy(() => this.previousFocus?.focus?.());
  }

  protected setColor(color: string): void {
    const l = this.lesson();
    this.changed.emit({ subject: l.subject.code, color: color.toUpperCase() });
    this.api.setColor(l.subject.code, color).subscribe({ error: (e) => this.error.set(errorMessage(e)) });
  }

  protected resetColor(): void {
    const code = this.lesson().subject.code;
    this.api.resetColor(code).subscribe({
      next: () => {
        // Standardfarbe kommt vom Server – Seite neu laden wäre zu viel, daher Meta neu holen
        this.api.meta().subscribe((m) => {
          const s = m.subjects.find((x) => x.code === code);
          if (s) this.changed.emit({ subject: code, color: s.color });
        });
      },
      error: (e) => this.error.set(errorMessage(e)),
    });
  }

  protected saveNote(): void {
    const l = this.lesson();
    const text = this.note.trim();
    if (text === (l.note ?? '')) return;
    this.noteState.set('saving');
    this.api.setNote(l.key, text).subscribe({
      next: (r) => {
        this.noteState.set('saved');
        this.changed.emit({ key: l.key, note: r.text });
      },
      error: (e) => {
        this.noteState.set('idle');
        this.error.set(errorMessage(e));
      },
    });
  }
}
