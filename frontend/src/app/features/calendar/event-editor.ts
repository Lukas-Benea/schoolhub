import { ChangeDetectionStrategy, Component, computed, inject, input, output, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Api } from '../../core/api.service';
import { CalendarEvent, CalendarOptions, EventInput, EventKind } from '../../core/api.types';
import { errorMessage } from '../../core/errors';
import { KIND_STYLE } from '../../shared/event-kinds';
import { Icon } from '../../shared/icon';

/** Termin eintragen oder bearbeiten. */
@Component({
  selector: 'sh-event-editor',
  imports: [FormsModule, Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '(document:keydown.escape)': 'closed.emit()' },
  templateUrl: './event-editor.html',
  styleUrl: './event-editor.scss',
})
export class EventEditor {
  private readonly api = inject(Api);

  readonly options = input.required<CalendarOptions>();
  /** Bestehender Termin (Bearbeiten) oder null (neu). */
  readonly event = input<CalendarEvent | null>(null);
  readonly date = input<string>('');
  readonly closed = output<void>();
  readonly saved = output<CalendarEvent>();

  protected readonly kinds = KIND_STYLE;
  protected readonly kindList: EventKind[] = ['SCHULARBEIT', 'TEST', 'ABGABE', 'TERMIN'];
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);

  protected model: EventInput = {
    scope: 'PRIVATE', classroomId: null, kind: 'TERMIN', title: '', subjectCode: null,
    description: null, date: '', startTime: null, endTime: null,
  };
  /** Wurde der Titel von Hand geändert? Sonst wird er aus Art + Fach vorgeschlagen. */
  private titleTouched = false;

  protected readonly canClass = computed(() => this.options().classrooms.length > 0);
  protected readonly isEdit = computed(() => this.event() !== null);

  ngOnInit(): void {
    const e = this.event();
    if (e) {
      this.model = {
        scope: e.scope, classroomId: e.classroomId, kind: e.kind, title: e.title, subjectCode: e.subjectCode,
        description: e.description, date: e.date, startTime: e.startTime?.slice(0, 5) ?? null,
        endTime: e.endTime?.slice(0, 5) ?? null,
      };
      this.titleTouched = true;
    } else {
      const rooms = this.options().classrooms;
      this.model.date = this.date();
      if (rooms.length) {
        this.model.scope = 'CLASS';
        this.model.classroomId = rooms[0].id;
        this.model.kind = 'TEST';
      }
    }
  }

  protected setKind(k: EventKind): void {
    this.model.kind = k;
    this.suggestTitle();
  }

  protected setScope(s: 'CLASS' | 'PRIVATE'): void {
    this.model.scope = s;
    if (s === 'CLASS' && !this.model.classroomId) this.model.classroomId = this.options().classrooms[0]?.id ?? null;
  }

  protected onSubject(): void {
    this.suggestTitle();
  }

  protected onTitle(): void {
    this.titleTouched = true;
  }

  private suggestTitle(): void {
    if (this.titleTouched) return;
    const kind = this.model.kind === 'TERMIN' ? '' : KIND_STYLE[this.model.kind].label;
    this.model.title = [kind, this.model.subjectCode].filter(Boolean).join(' ');
  }

  protected save(): void {
    const m = this.model;
    if (!m.title.trim()) return this.error.set('Bitte einen Titel eingeben.');
    if (!m.date) return this.error.set('Bitte ein Datum wählen.');
    const input: EventInput = {
      ...m,
      classroomId: m.scope === 'CLASS' ? m.classroomId : null,
      subjectCode: m.subjectCode || null,
      description: m.description?.trim() || null,
      startTime: m.startTime || null,
      endTime: m.startTime && m.endTime ? m.endTime : null,
    };
    this.busy.set(true);
    this.error.set(null);
    const e = this.event();
    const req = e?.id ? this.api.updateEvent(e.id, input) : this.api.createEvent(input);
    req.subscribe({
      next: (saved) => this.saved.emit(saved),
      error: (err) => {
        this.busy.set(false);
        this.error.set(errorMessage(err));
      },
    });
  }
}
