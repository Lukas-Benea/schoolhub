import { ChangeDetectionStrategy, Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { Api } from '../../core/api.service';
import { GradeColumn, GradeColumnInput, GradeEntryInput, Gradebook, GradeStudentRow } from '../../core/api.types';
import { fmt } from '../../core/dates';
import { errorMessage } from '../../core/errors';
import { ConfirmService } from '../../shared/confirm.service';
import { downloadFile } from '../../shared/files';
import { GRADE_NAMES, KIND_LABELS, fmtGrade, gradeColor, parseGrade } from '../../shared/grades';
import { Icon } from '../../shared/icon';


interface Group {
  categoryId: number;
  name: string;
  weight: number;
  columns: GradeColumn[];
}

@Component({
  selector: 'sh-gradebook',
  imports: [FormsModule, RouterLink, Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './gradebook.html',
  styleUrl: './gradebook.scss',
})
export class GradebookPage {
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  private readonly confirm = inject(ConfirmService);

  readonly id = input.required<string>();

  protected readonly book = signal<Gradebook | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly saving = signal(0);
  /** Gerade getippte, noch nicht gespeicherte Werte: "studentId:columnId" → Text. */
  protected readonly drafts = signal<Record<string, string>>({});
  protected readonly invalid = signal<Set<string>>(new Set());
  protected readonly columnDialog = signal<{ column: GradeColumn | null } | null>(null);
  protected readonly categoryDialog = signal(false);
  protected readonly events = signal<{ id: number; title: string; kind: string; date: string; subjectCode: string | null }[]>([]);

  protected colForm: GradeColumnInput = this.emptyColumn();
  protected newCategory = { name: '', weight: 10 };
  protected keyParts = [89, 76, 63, 50];

  protected readonly fmtGrade = fmtGrade;
  protected readonly gradeColor = gradeColor;
  protected readonly gradeNames = GRADE_NAMES;
  protected readonly kindLabels = KIND_LABELS;
  protected readonly kinds = Object.keys(KIND_LABELS);
  protected readonly fmt = fmt;

  protected readonly groups = computed<Group[]>(() => {
    const b = this.book();
    if (!b) return [];
    return b.categories.map((c) => ({
      categoryId: c.id, name: c.name, weight: c.weight,
      columns: b.columns.filter((col) => col.categoryId === c.id),
    }));
  });

  /** Spalten in Anzeigereihenfolge (nach Bereich gruppiert). */
  protected readonly orderedColumns = computed(() => this.groups().flatMap((g) => g.columns));

  protected readonly weightSum = computed(() => (this.book()?.categories ?? []).reduce((s, c) => s + c.weight, 0));

  constructor() {
    effect(() => {
      const id = Number(this.id());
      untracked(() => this.load(id));
    });
  }

  private load(id: number): void {
    this.api.gradebook(id).subscribe({
      next: (b) => this.setBook(b),
      error: (e) => this.error.set(errorMessage(e)),
    });
  }

  private setBook(b: Gradebook): void {
    this.book.set(b);
    this.keyParts = b.gradeKey.split(',').map(Number);
  }

  // ── Zellen ────────────────────────────────────────────────

  protected key(s: GradeStudentRow, c: GradeColumn): string {
    return `${s.id}:${c.id}`;
  }

  protected cellText(s: GradeStudentRow, c: GradeColumn): string {
    const d = this.drafts()[this.key(s, c)];
    if (d !== undefined) return d;
    const e = s.entries[c.id];
    if (!e) return '';
    if (e.absent) return 'f';
    const v = c.scale === 'POINTS' ? e.points : e.grade;
    return v === null ? '' : String(v).replace('.', ',');
  }

  protected cellTitle(s: GradeStudentRow, c: GradeColumn): string {
    const e = s.entries[c.id];
    if (!e) return `${s.name}: ${c.name}`;
    if (e.absent) return `${s.name} hat gefehlt (zählt nicht)`;
    return c.scale === 'POINTS' && e.effective ? `${e.points} von ${c.maxPoints} Punkten → ${e.effective} (${GRADE_NAMES[e.effective]})` : `${s.name}: ${c.name}`;
  }

  protected onType(s: GradeStudentRow, c: GradeColumn, value: string): void {
    this.drafts.update((d) => ({ ...d, [this.key(s, c)]: value }));
  }

  /** Speichert eine Zelle, wenn sich der Wert geändert hat. */
  protected commit(s: GradeStudentRow, c: GradeColumn): void {
    const k = this.key(s, c);
    const text = this.drafts()[k];
    if (text === undefined) return;
    const t = text.trim().toLowerCase();
    const entry: GradeEntryInput = { columnId: c.id, studentId: s.id, grade: null, points: null, absent: false, comment: s.entries[c.id]?.comment ?? null };
    if (t === 'f' || t === '-') {
      entry.absent = true;
    } else if (t) {
      if (c.scale === 'POINTS') {
        const n = Number(t.replace(',', '.'));
        if (!Number.isFinite(n) || n < 0 || n > (c.maxPoints ?? 0)) return this.markInvalid(k);
        entry.points = Math.round(n * 10) / 10;
      } else {
        const g = parseGrade(t);
        if (g === null || Number.isNaN(g)) return this.markInvalid(k);
        entry.grade = g;
      }
    }
    this.invalid.update((set) => {
      const n = new Set(set);
      n.delete(k);
      return n;
    });
    this.saving.update((n) => n + 1);
    this.api.saveGradeEntries(this.book()!.id, [entry]).subscribe({
      next: (b) => {
        this.saving.update((n) => n - 1);
        this.drafts.update((d) => {
          const { [k]: _, ...rest } = d;
          return rest;
        });
        this.book.set(b);
      },
      error: (e) => {
        this.saving.update((n) => n - 1);
        this.markInvalid(k);
        this.error.set(errorMessage(e));
      },
    });
  }

  private markInvalid(k: string): void {
    this.invalid.update((set) => new Set(set).add(k));
  }

  /** Enter: nach unten, Pfeiltasten: in alle Richtungen. */
  protected onKey(e: KeyboardEvent, row: number, col: number): void {
    const moves: Record<string, [number, number]> = { Enter: [1, 0], ArrowDown: [1, 0], ArrowUp: [-1, 0] };
    const input = e.target as HTMLInputElement;
    if (e.key === 'ArrowRight' && input.selectionStart === input.value.length) moves['ArrowRight'] = [0, 1];
    if (e.key === 'ArrowLeft' && input.selectionStart === 0) moves['ArrowLeft'] = [0, -1];
    const m = moves[e.key];
    if (!m) return;
    e.preventDefault();
    const next = document.querySelector<HTMLInputElement>(`input[data-cell="${row + m[0]}:${col + m[1]}"]`);
    if (next) {
      next.focus();
      next.select();
    } else {
      input.blur();
    }
  }

  protected setFinal(s: GradeStudentRow, value: string): void {
    const g = value ? Number(value) : null;
    this.api.saveFinalGrade(this.book()!.id, s.id, g, s.finalComment).subscribe({
      next: (b) => this.book.set(b),
      error: (e) => this.error.set(errorMessage(e)),
    });
  }

  // ── Leistungen ────────────────────────────────────────────

  private emptyColumn(): GradeColumnInput {
    return { categoryId: null, name: '', kind: 'TEST', scale: 'GRADE', maxPoints: null, weight: 1, date: null, calendarEventId: null, visibleToStudents: false };
  }

  protected openColumn(c: GradeColumn | null): void {
    const b = this.book()!;
    this.colForm = c
      ? { categoryId: c.categoryId, name: c.name, kind: c.kind, scale: c.scale, maxPoints: c.maxPoints, weight: c.weight, date: c.date,
          calendarEventId: c.calendarEventId, visibleToStudents: c.visibleToStudents }
      : { ...this.emptyColumn(), categoryId: b.categories[1]?.id ?? b.categories[0]?.id ?? null };
    this.columnDialog.set({ column: c });
    if (!c) this.api.gradebookEvents(b.id).subscribe((ev) => this.events.set(ev));
  }

  protected fromEvent(id: string): void {
    const ev = this.events().find((e) => e.id === Number(id));
    if (!ev) {
      this.colForm.calendarEventId = null;
      return;
    }
    const b = this.book()!;
    this.colForm.calendarEventId = ev.id;
    this.colForm.name = ev.title;
    this.colForm.date = ev.date;
    this.colForm.kind = (ev.kind === 'SCHULARBEIT' || ev.kind === 'TEST' || ev.kind === 'ABGABE' ? ev.kind : 'SONSTIGES') as GradeColumnInput['kind'];
    const target = ev.kind === 'SCHULARBEIT' ? b.categories.find((c) => /schul/i.test(c.name)) : b.categories.find((c) => /test|abgabe/i.test(c.name));
    if (target) this.colForm.categoryId = target.id;
  }

  protected saveColumn(): void {
    const dlg = this.columnDialog();
    if (!dlg) return;
    this.api.saveGradeColumn(this.book()!.id, dlg.column?.id ?? null, {
      ...this.colForm,
      maxPoints: this.colForm.scale === 'POINTS' ? this.colForm.maxPoints : null,
      weight: Number(this.colForm.weight) || 1,
      date: this.colForm.date || null,
    }).subscribe({
      next: (b) => {
        this.book.set(b);
        this.columnDialog.set(null);
      },
      error: (e) => this.error.set(errorMessage(e)),
    });
  }

  protected async deleteColumn(): Promise<void> {
    const c = this.columnDialog()?.column;
    if (!c) return;
    const ok = await this.confirm.ask({
      title: `„${c.name}“ löschen?`, message: 'Alle Noten dieser Leistung werden gelöscht.', confirmLabel: 'Löschen', danger: true,
    });
    if (!ok) return;
    this.api.deleteGradeColumn(this.book()!.id, c.id).subscribe({
      next: (b) => {
        this.book.set(b);
        this.columnDialog.set(null);
      },
      error: (e) => this.error.set(errorMessage(e)),
    });
  }

  protected toggleVisible(c: GradeColumn): void {
    this.api.saveGradeColumn(this.book()!.id, c.id, {
      categoryId: c.categoryId, name: c.name, kind: c.kind, scale: c.scale, maxPoints: c.maxPoints, weight: c.weight,
      date: c.date, calendarEventId: c.calendarEventId, visibleToStudents: !c.visibleToStudents,
    }).subscribe({ next: (b) => this.book.set(b), error: (e) => this.error.set(errorMessage(e)) });
  }

  // ── Bereiche und Einstellungen ────────────────────────────

  protected saveCategory(id: number, name: string, weight: number | string): void {
    this.api.saveGradeCategory(this.book()!.id, id, { name, weight: Number(weight) }).subscribe({
      next: (b) => this.book.set(b),
      error: (e) => this.error.set(errorMessage(e)),
    });
  }

  protected addCategory(): void {
    if (!this.newCategory.name.trim()) return;
    this.api.saveGradeCategory(this.book()!.id, null, { name: this.newCategory.name.trim(), weight: Number(this.newCategory.weight) }).subscribe({
      next: (b) => {
        this.book.set(b);
        this.newCategory = { name: '', weight: 10 };
      },
      error: (e) => this.error.set(errorMessage(e)),
    });
  }

  protected deleteCategory(id: number): void {
    this.api.deleteGradeCategory(this.book()!.id, id).subscribe({ next: (b) => this.book.set(b), error: (e) => this.error.set(errorMessage(e)) });
  }

  protected saveSettings(patch: { gradeKey?: string; showAverage?: boolean; title?: string }): void {
    this.api.updateGradebook(this.book()!.id, patch).subscribe({ next: (b) => this.setBook(b), error: (e) => this.error.set(errorMessage(e)) });
  }

  protected saveKey(): void {
    this.saveSettings({ gradeKey: this.keyParts.join(',') });
  }

  protected exportCsv(): void {
    const b = this.book()!;
    this.api.gradebookCsv(b.id).subscribe((blob) => downloadFile(blob, `${b.title}.csv`));
  }

  protected async deleteBook(): Promise<void> {
    const b = this.book()!;
    const ok = await this.confirm.ask({
      title: `Notenbuch „${b.title}“ löschen?`, message: 'Alle Leistungen und Noten werden endgültig gelöscht.', confirmLabel: 'Löschen', danger: true,
    });
    if (!ok) return;
    this.api.deleteGradebook(b.id).subscribe(() => void this.router.navigate(['/noten']));
  }
}
