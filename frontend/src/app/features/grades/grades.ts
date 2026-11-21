import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { Api } from '../../core/api.service';
import { GradebookSummary, MyGradebook } from '../../core/api.types';
import { AuthService } from '../../core/auth.service';
import { fmt } from '../../core/dates';
import { errorMessage } from '../../core/errors';
import { CalcValue, GRADE_NAMES, KIND_LABELS, average, fmtGrade, gradeColor, parseGrade, requiredGrade, suggestion } from '../../shared/grades';
import { Icon } from '../../shared/icon';

/** Gedachte Note im Notenrechner. */
interface Hypo {
  categoryId: number;
  grade: number;
  weight: number;
}

interface CalcState {
  target: number;
  categoryId: number;
  weight: number;
  hypos: Hypo[];
  newGrade: string;
}

@Component({
  selector: 'sh-grades',
  imports: [FormsModule, RouterLink, Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './grades.html',
  styleUrl: './grades.scss',
})
export class GradesPage {
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  protected readonly auth = inject(AuthService);

  protected readonly isStudent = computed(() => this.auth.user()?.role === 'SCHUELER');
  protected readonly error = signal<string | null>(null);

  // Lehrkraft
  protected readonly books = signal<GradebookSummary[] | null>(null);
  protected readonly createOpen = signal(false);
  protected readonly options = signal<{ classrooms: { id: number; name: string }[]; subjectCodes: string[] } | null>(null);
  protected form = { classroomId: null as number | null, subjectCode: '', title: '' };

  // Schüler:in
  protected readonly mine = signal<MyGradebook[] | null>(null);
  protected readonly open = signal<number | null>(null);
  protected readonly calc = signal<Record<number, CalcState>>({});

  protected readonly fmtGrade = fmtGrade;
  protected readonly gradeColor = gradeColor;
  protected readonly gradeNames = GRADE_NAMES;
  protected readonly kindLabels = KIND_LABELS;
  protected readonly fmt = fmt;

  constructor() {
    if (this.isStudent()) {
      this.api.myGrades().subscribe({
        next: (m) => {
          this.mine.set(m);
          if (m.length === 1) this.toggle(m[0]);
        },
        error: (e) => this.error.set(errorMessage(e)),
      });
    } else {
      this.api.gradebooks().subscribe({ next: (b) => this.books.set(b), error: (e) => this.error.set(errorMessage(e)) });
    }
  }

  // ── Lehrkraft ─────────────────────────────────────────────

  protected openCreate(): void {
    this.createOpen.set(true);
    if (!this.options()) {
      this.api.gradebookOptions().subscribe({
        next: (o) => {
          this.options.set(o);
          this.form.classroomId = o.classrooms[0]?.id ?? null;
        },
        error: (e) => this.error.set(errorMessage(e)),
      });
    }
  }

  protected create(): void {
    if (!this.form.classroomId || !this.form.subjectCode.trim()) return;
    this.api.createGradebook(this.form.classroomId, this.form.subjectCode.trim().toUpperCase(), this.form.title.trim() || undefined).subscribe({
      next: (b) => void this.router.navigate(['/noten', b.id]),
      error: (e) => this.error.set(errorMessage(e)),
    });
  }

  // ── Schüler:in ────────────────────────────────────────────

  protected toggle(b: MyGradebook): void {
    this.open.update((id) => (id === b.id ? null : b.id));
    if (!this.calc()[b.id]) {
      const cat = b.categories.find((c) => /schul/i.test(c.name)) ?? b.categories[0];
      this.calc.update((c) => ({ ...c, [b.id]: { target: 2, categoryId: cat?.id ?? 0, weight: 1, hypos: [], newGrade: '' } }));
    }
  }

  private values(b: MyGradebook): CalcValue[] {
    return b.columns
      .filter((c) => c.entry?.effective && !c.entry.absent)
      .map((c) => ({ categoryId: c.categoryId, grade: c.entry!.effective!, weight: c.weight }));
  }

  /** Schnitt aus den freigegebenen Noten plus gedachten Noten. */
  protected projected(b: MyGradebook): number | null {
    const s = this.calc()[b.id];
    return average(b.categories, [...this.values(b), ...(s?.hypos ?? [])]);
  }

  protected suggestionOf(avg: number | null): number | null {
    return avg === null ? null : suggestion(avg);
  }

  protected required(b: MyGradebook): number | null {
    const s = this.calc()[b.id];
    if (!s) return null;
    return requiredGrade(b.categories, [...this.values(b), ...s.hypos], s.categoryId, Number(s.weight) || 1, Number(s.target));
  }

  protected setCalc(b: MyGradebook, patch: Partial<CalcState>): void {
    this.calc.update((c) => ({ ...c, [b.id]: { ...c[b.id], ...patch } }));
  }

  protected addHypo(b: MyGradebook): void {
    const s = this.calc()[b.id];
    const g = parseGrade(s.newGrade);
    if (g === null || Number.isNaN(g)) return;
    this.setCalc(b, { hypos: [...s.hypos, { categoryId: s.categoryId, grade: g, weight: Number(s.weight) || 1 }], newGrade: '' });
  }

  protected removeHypo(b: MyGradebook, i: number): void {
    const s = this.calc()[b.id];
    this.setCalc(b, { hypos: s.hypos.filter((_, j) => j !== i) });
  }

  protected categoryName(b: MyGradebook, id: number): string {
    return b.categories.find((c) => c.id === id)?.name ?? '';
  }

  protected columnsOf(b: MyGradebook, categoryId: number) {
    return b.columns.filter((c) => c.categoryId === categoryId);
  }
}
