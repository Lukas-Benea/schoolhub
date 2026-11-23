import { ChangeDetectionStrategy, Component, Injectable, computed, inject, input, signal } from '@angular/core';
import { Api } from '../core/api.service';
import { AuthService } from '../core/auth.service';
import { MetaSubject } from '../core/api.types';

/** Lesbare Schriftfarbe auf einer Fachfarbe (WCAG-Kontrast). */
export function inkOn(hex: string | null | undefined): string {
  const m = /^#?([0-9a-f]{6})$/i.exec(hex ?? '');
  if (!m) return '#fff';
  const n = parseInt(m[1], 16);
  const ch = [(n >> 16) & 255, (n >> 8) & 255, n & 255].map((v) => {
    const c = v / 255;
    return c <= 0.03928 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4;
  });
  const lum = 0.2126 * ch[0] + 0.7152 * ch[1] + 0.0722 * ch[2];
  // Kontrast zu Weiß vs. zu fast Schwarz (#15171b, L≈0.009)
  return (1.05 / (lum + 0.05)) >= ((lum + 0.05) / 0.059) ? '#fff' : '#15171b';
}

/** Fachfarben aus dem Stundenplan (einmal geladen, auch für Abgaben, Kalender, Noten). */
@Injectable({ providedIn: 'root' })
export class SubjectColors {
  private readonly api = inject(Api);
  private readonly subjects = signal<Map<string, MetaSubject>>(new Map());
  private loading = false;

  constructor() {
    inject(AuthService).onLogout.push(() => {
      this.subjects.set(new Map());
      this.loading = false;
    });
  }

  /** Farbe eines Fachkürzels; "4BHITM-POS" → POS. Unbekannt → null. */
  color(code: string | null | undefined): string | null {
    this.ensure();
    if (!code) return null;
    const map = this.subjects();
    const c = code.toUpperCase();
    return map.get(c)?.color ?? map.get(c.split(/[-_ ]/).pop() ?? '')?.color ?? null;
  }

  name(code: string | null | undefined): string | null {
    if (!code) return null;
    return this.subjects().get(code.toUpperCase())?.name ?? null;
  }

  refresh(): void {
    this.loading = false;
    this.ensure();
  }

  private ensure(): void {
    if (this.loading) return;
    this.loading = true;
    this.api.meta().subscribe({
      next: (m) => this.subjects.set(new Map(m.subjects.map((s) => [s.code.toUpperCase(), s]))),
      error: () => undefined,
    });
  }
}

/** Fach als Linien-Kennzeichen: <sh-line code="POS" />. */
@Component({
  selector: 'sh-line',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: {
    class: 'line-badge',
    '[class.neutral]': '!bg()',
    '[class.lg]': 'size() === "lg"',
    '[style.--c]': 'bg()',
    '[style.--c-ink]': 'fg()',
    '[attr.title]': 'title()',
  },
  template: `{{ label() }}`,
})
export class SubjectLine {
  private readonly colors = inject(SubjectColors);
  readonly code = input<string | null | undefined>(null);
  /** Feste Farbe (z. B. aus der Stunde), sonst aus den Fachfarben. */
  readonly color = input<string | null | undefined>(null);
  readonly size = input<'md' | 'lg'>('md');

  protected readonly label = computed(() => {
    const c = this.code() ?? '';
    const short = c.includes('-') ? c.split('-').pop()! : c;
    return short || '–';
  });
  protected readonly bg = computed(() => this.color() || this.colors.color(this.code()));
  protected readonly fg = computed(() => inkOn(this.bg()));
  protected readonly title = computed(() => this.colors.name(this.label()) ?? this.code() ?? null);
}
