import { ChangeDetectionStrategy, Component, inject, input, output, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Api } from '../../core/api.service';
import { CalendarEvent } from '../../core/api.types';
import { fmt, hm } from '../../core/dates';
import { errorMessage } from '../../core/errors';
import { ConfirmService } from '../../shared/confirm.service';
import { KIND_STYLE, REMINDER_CHOICES, reminderText } from '../../shared/event-kinds';
import { Icon } from '../../shared/icon';

/** Details eines Termins mit Erinnerungen, Bearbeiten und Löschen. */
@Component({
  selector: 'sh-event-sheet',
  imports: [Icon, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '(document:keydown.escape)': 'closed.emit()' },
  template: `
    <div class="backdrop" (click)="closed.emit()"></div>
    <section class="sheet" role="dialog" aria-modal="true" [attr.aria-label]="event().title" [style.--k]="style().color" [style.--ks]="style().soft">
      <header>
        <span class="kind">{{ event().kindLabel }}@if (event().scope === 'PRIVATE') { <sh-icon name="lock" [size]="13" /> privat }</span>
        <button type="button" class="btn ghost icon" (click)="closed.emit()" aria-label="Schließen"><sh-icon name="close" /></button>
      </header>
      <h2>{{ event().title }}</h2>
      <dl>
        <div><dt><sh-icon name="calendar" [size]="16" /></dt><dd>{{ fmt.long(event().date) }}@if (event().startTime) {<span>, {{ hm(event().startTime) }}@if (event().endTime) { bis {{ hm(event().endTime) }}} Uhr</span>}</dd></div>
        @if (event().classroomName) {
          <div><dt><sh-icon name="users" [size]="16" /></dt><dd>
            @if (event().classroomId) { <a [routerLink]="['/klassen', event().classroomId]">{{ event().classroomName }}</a> }
            @else { {{ event().classroomName }} }
            @if (event().subjectCode) {, {{ event().subjectName ?? event().subjectCode }}}
          </dd></div>
        } @else if (event().subjectCode) {
          <div><dt><sh-icon name="book" [size]="16" /></dt><dd>{{ event().subjectCode }}</dd></div>
        }
        <div><dt><sh-icon name="user" [size]="16" /></dt><dd>
          @if (event().source === 'UNTIS') { Aus dem Untis-Stundenplan }
          @else if (event().source === 'MOODLE') { Abgabefrist aus Moodle@if (event().done) {, bereits abgegeben} }
          @else { Eingetragen von {{ event().createdBy }} }
        </dd></div>
      </dl>
      @if (event().description) {
        <p class="desc">{{ event().description }}</p>
      }

      <section class="reminders">
        <h3><sh-icon name="bell" [size]="16" /> Erinnerung</h3>
        @if (event().id) {
          <div class="chips" role="group" aria-label="Erinnerungen">
            @for (c of choices; track c.days) {
              <button type="button" [attr.aria-pressed]="event().reminders.includes(c.days)" (click)="toggle(c.days)">{{ c.label }}</button>
            }
          </div>
          <p class="muted">
            {{ text(event().reminders) }}.
            @if (event().customReminders) {
              <button type="button" class="link" (click)="reset()">Standard verwenden</button>
            } @else { (Standard aus den Einstellungen) }
          </p>
        } @else {
          <p class="muted">{{ text(event().reminders) }} (Standard). Termine aus Untis und Moodle lassen sich nicht einzeln einstellen.</p>
        }
      </section>

      @if (error()) { <p class="alert" role="alert">{{ error() }}</p> }

      @if (event().source === 'MOODLE') {
        <footer>
          <a class="btn primary" routerLink="/abgaben" [queryParams]="{ aufgabe: event().key.replace('moodle-', '') }" (click)="closed.emit()">
            <sh-icon name="upload" [size]="16" /> {{ event().done ? 'Abgabe ansehen' : 'Zur Abgabe' }}
          </a>
        </footer>
      }

      @if (event().canEdit) {
        <footer>
          <button type="button" class="btn" (click)="edit.emit(event())"><sh-icon name="edit" [size]="16" /> Bearbeiten</button>
          <button type="button" class="btn ghost danger" (click)="remove()"><sh-icon name="trash" [size]="16" /> Löschen</button>
        </footer>
      }
    </section>
  `,
  styles: `
    :host { position: fixed; inset: 0; z-index: 45; display: flex; justify-content: flex-end; }
    .backdrop { position: absolute; inset: 0; background: rgba(15, 17, 24, 0.35); }
    .sheet { position: relative; width: min(420px, 100%); height: 100%; overflow-y: auto; padding: 1.25rem 1.5rem 2rem;
      display: grid; align-content: start; gap: 1rem; background: var(--surface); border-top: 6px solid var(--k);
      box-shadow: var(--shadow-pop); }
    header { display: flex; align-items: center; justify-content: space-between; }
    .kind { display: inline-flex; align-items: center; gap: 0.3rem; padding: 0.15rem 0.6rem; border-radius: 999px;
      background: var(--ks); color: var(--k); font-weight: 700; font-size: var(--t-xs); }
    h2 { font-size: var(--t-2xl); letter-spacing: -0.03em; }
    dl { display: grid; gap: 0.5rem; margin: 0; }
    dl div { display: flex; gap: 0.625rem; align-items: flex-start; }
    dt { display: flex; padding-top: 3px; color: var(--ink-3); }
    dd { margin: 0; }
    .desc { white-space: pre-line; padding: 0.75rem 1rem; border-radius: var(--r-md); background: var(--surface-2); }
    .reminders { display: grid; gap: 0.5rem; padding-top: 1rem; border-top: 1px solid var(--line); }
    h3 { display: flex; align-items: center; gap: 0.4rem; font-size: var(--t-md); }
    .chips { display: flex; flex-wrap: wrap; gap: 0.375rem; }
    .chips button { height: 32px; padding: 0 0.75rem; border: 1px solid var(--line-strong); border-radius: 999px;
      background: var(--surface); color: var(--ink-2); font-size: var(--t-sm); font-weight: 600; cursor: pointer; }
    .chips button[aria-pressed='true'] { border-color: var(--accent); background: var(--accent-soft); color: var(--accent); }
    .muted { color: var(--ink-3); font-size: var(--t-sm); }
    .link { padding: 0; border: 0; background: none; color: var(--accent); font-weight: 600; cursor: pointer; }
    footer { display: flex; gap: 0.5rem; padding-top: 1rem; border-top: 1px solid var(--line); }
    .danger:hover { color: var(--cancel); }
    @media (max-width: 760px) { :host { align-items: flex-end; }
      .sheet { height: auto; max-height: 88dvh; border-radius: var(--r-lg) var(--r-lg) 0 0; padding-bottom: calc(2rem + env(safe-area-inset-bottom)); } }
  `,
})
export class EventSheet {
  private readonly api = inject(Api);
  private readonly confirm = inject(ConfirmService);

  readonly event = input.required<CalendarEvent>();
  readonly closed = output<void>();
  readonly edit = output<CalendarEvent>();
  readonly changed = output<CalendarEvent | null>();

  protected readonly fmt = fmt;
  protected readonly hm = hm;
  protected readonly choices = REMINDER_CHOICES;
  protected readonly text = reminderText;
  protected readonly error = signal<string | null>(null);

  protected style() {
    return KIND_STYLE[this.event().kind];
  }

  protected toggle(days: number): void {
    const current = this.event().reminders;
    const next = current.includes(days) ? current.filter((d) => d !== days) : [...current, days];
    this.saveReminders(next);
  }

  protected reset(): void {
    this.saveReminders(null);
  }

  private saveReminders(days: number[] | null): void {
    const id = this.event().id;
    if (!id) return;
    this.api.setEventReminders(id, days).subscribe({
      next: (e) => this.changed.emit(e),
      error: (e) => this.error.set(errorMessage(e)),
    });
  }

  protected async remove(): Promise<void> {
    const e = this.event();
    const ok = await this.confirm.ask({
      title: `„${e.title}“ löschen?`,
      message: e.scope === 'CLASS' ? 'Der Termin verschwindet für die ganze Klasse.' : undefined,
      confirmLabel: 'Löschen',
      danger: true,
    });
    if (!ok || !e.id) return;
    this.api.deleteEvent(e.id).subscribe({
      next: () => this.changed.emit(null),
      error: (err) => this.error.set(errorMessage(err)),
    });
  }
}
