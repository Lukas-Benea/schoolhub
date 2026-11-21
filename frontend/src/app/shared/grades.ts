/** Notenberechnung im Browser – dieselben Regeln wie im Backend (GradeCalculator). */

export const GRADE_NAMES: Record<number, string> = {
  1: 'Sehr gut',
  2: 'Gut',
  3: 'Befriedigend',
  4: 'Genügend',
  5: 'Nicht genügend',
};

/** Arten von Leistungen. */
export const KIND_LABELS: Record<string, string> = {
  SCHULARBEIT: 'Schularbeit', TEST: 'Test', ABGABE: 'Abgabe', MITARBEIT: 'Mitarbeit', HAUSUEBUNG: 'Hausübung', SONSTIGES: 'Sonstiges',
};

export interface CalcValue {
  categoryId: number;
  grade: number;
  weight: number;
}

export interface CalcCategory {
  id: number;
  weight: number;
}

export function average(categories: CalcCategory[], values: CalcValue[]): number | null {
  let total = 0;
  let totalWeight = 0;
  for (const c of categories) {
    const vs = values.filter((v) => v.categoryId === c.id);
    const w = vs.reduce((s, v) => s + v.weight, 0);
    if (!w || c.weight <= 0) continue;
    const avg = vs.reduce((s, v) => s + v.grade * v.weight, 0) / w;
    total += avg * c.weight;
    totalWeight += c.weight;
  }
  return totalWeight ? Math.round((total / totalWeight) * 100) / 100 : null;
}

/** x,5 zugunsten der Schülerin bzw. des Schülers. */
export function suggestion(avg: number): number {
  return Math.max(1, Math.min(5, Math.ceil(avg - 0.5)));
}

/** Schlechteste Note (1–5), mit der man noch auf {@code target} oder besser kommt; null = unmöglich. */
export function requiredGrade(categories: CalcCategory[], values: CalcValue[], categoryId: number, weight: number, target: number): number | null {
  for (let g = 5; g >= 1; g--) {
    const avg = average(categories, [...values, { categoryId, grade: g, weight }]);
    if (avg !== null && suggestion(avg) <= target) return g;
  }
  return null;
}

/** "2,35" */
export function fmtGrade(v: number | null | undefined): string {
  return v === null || v === undefined ? '–' : v.toLocaleString('de-AT', { minimumFractionDigits: v % 1 ? 1 : 0, maximumFractionDigits: 2 });
}

/** Eingabe wie "2", "2,5", "2.5" → Zahl (1–5) oder null bei leer; NaN bei ungültig. */
export function parseGrade(s: string): number | null {
  const t = s.trim().replace(',', '.');
  if (!t) return null;
  const n = Number(t);
  return Number.isFinite(n) && n >= 1 && n <= 5 ? Math.round(n * 10) / 10 : NaN;
}

export function gradeColor(g: number | null | undefined): string {
  if (g === null || g === undefined) return 'var(--ink-3)';
  if (g < 1.75) return 'var(--ok)';
  if (g < 2.75) return 'var(--exam)';
  if (g < 3.75) return 'var(--sub)';
  if (g < 4.5) return 'var(--room)';
  return 'var(--cancel)';
}
