import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { NgTemplateOutlet } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Api } from '../../core/api.service';
import { HomeworkItem } from '../../core/api.types';
import { addDays, fmt, todayIso } from '../../core/dates';
import { errorMessage } from '../../core/errors';
import { Icon } from '../../shared/icon';

/** Morgen, oder Montag, wenn morgen Wochenende ist. */
function nextSchoolDay(): string {
  let d = addDays(todayIso(), 1);
  while ([0, 6].includes(new Date(d + 'T12:00').getDay())) d = addDays(d, 1);
  return d;
}

interface Group {
  key: string;
  label: string;
  items: HomeworkItem[];
}

/** Persönliche Hausübungen: schnell notiert, abgehakt, Erinnerung am Vortag per Push. */
@Component({
  selector: 'sh-homework',
  imports: [FormsModule, NgTemplateOutlet, Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './homework.html',
  styleUrl: './homework.scss',
})
export class HomeworkPage {
  private readonly api = inject(Api);

  protected readonly items = signal<HomeworkItem[] | null>(null);
  protected readonly showDone = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly subjects = signal<string[]>([]);
  protected readonly editing = signal<number | null>(null);
  protected form = this.empty();
  protected edit = this.empty();
  protected readonly fmt = fmt;

  protected readonly groups = computed<Group[]>(() => {
    const today = todayIso();
    const tomorrow = addDays(today, 1);
    const week = addDays(today, 7);
    const defs: (Group & { test: (h: HomeworkItem) => boolean })[] = [
      { key: 'late', label: 'Überfällig', items: [], test: (h) => !!h.dueDate && h.dueDate < today },
      { key: 'today', label: 'Heute', items: [], test: (h) => h.dueDate === today },
      { key: 'tomorrow', label: 'Morgen', items: [], test: (h) => h.dueDate === tomorrow },
      { key: 'week', label: 'Diese Woche', items: [], test: (h) => !!h.dueDate && h.dueDate <= week },
      { key: 'later', label: 'Später', items: [], test: (h) => !!h.dueDate },
      { key: 'none', label: 'Ohne Termin', items: [], test: () => true },
    ];
    for (const h of this.items() ?? []) {
      if (h.done) continue;
      defs.find((d) => d.test(h))!.items.push(h);
    }
    return defs.filter((d) => d.items.length);
  });

  protected readonly done = computed(() =>
    (this.items() ?? []).filter((h) => h.done).sort((a, b) => (b.doneAt ?? '').localeCompare(a.doneAt ?? '')),
  );

  constructor() {
    this.load();
    this.api.meta().subscribe({ next: (m) => this.subjects.set(m.subjects.map((s) => s.code)), error: () => undefined });
  }

  private empty() {
    return { title: '', subjectCode: '', dueDate: nextSchoolDay(), notes: '' };
  }

  private load(): void {
    this.api.homework(this.showDone()).subscribe({
      next: (h) => this.items.set(h),
      error: (e) => this.error.set(errorMessage(e)),
    });
  }

  protected toggleShowDone(): void {
    this.showDone.update((v) => !v);
    this.load();
  }

  protected add(): void {
    const f = this.form;
    if (!f.title.trim()) return;
    this.api.createHomework({
      title: f.title.trim(), subjectCode: f.subjectCode.trim().toUpperCase() || null, dueDate: f.dueDate || null, notes: f.notes.trim() || null,
    }).subscribe({
      next: (h) => {
        this.items.update((list) => [...(list ?? []), h]);
        this.form = { ...this.empty(), subjectCode: f.subjectCode, dueDate: f.dueDate };
      },
      error: (e) => this.error.set(errorMessage(e)),
    });
  }

  protected toggle(h: HomeworkItem): void {
    const done = !h.done;
    this.replace({ ...h, done }); // sofort abhaken, Server bestätigt
    this.api.updateHomework(h.id, { done }).subscribe({
      next: (n) => this.replace(n),
      error: (e) => {
        this.replace(h);
        this.error.set(errorMessage(e));
      },
    });
  }

  protected startEdit(h: HomeworkItem): void {
    this.edit = { title: h.title, subjectCode: h.subjectCode ?? '', dueDate: h.dueDate ?? '', notes: h.notes ?? '' };
    this.editing.set(h.id);
  }

  protected saveEdit(h: HomeworkItem): void {
    const e = this.edit;
    if (!e.title.trim()) return;
    this.api.updateHomework(h.id, {
      title: e.title.trim(), subjectCode: e.subjectCode.trim().toUpperCase() || null, dueDate: e.dueDate || null, notes: e.notes.trim() || null, done: h.done,
    }).subscribe({
      next: (n) => {
        this.replace(n);
        this.editing.set(null);
      },
      error: (err) => this.error.set(errorMessage(err)),
    });
  }

  protected remove(h: HomeworkItem): void {
    this.api.deleteHomework(h.id).subscribe({
      next: () => this.items.update((list) => (list ?? []).filter((x) => x.id !== h.id)),
      error: (e) => this.error.set(errorMessage(e)),
    });
  }

  private replace(h: HomeworkItem): void {
    this.items.update((list) => (list ?? []).map((x) => (x.id === h.id ? h : x)));
  }

  protected due(h: HomeworkItem): string {
    return h.dueDate ? `${fmt.weekdayShort(h.dueDate)} ${fmt.dayMonthShort(h.dueDate)}` : '';
  }
}
