import { ChangeDetectionStrategy, Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { Subject, Subscription, debounceTime } from 'rxjs';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Api } from '../../core/api.service';
import { CourseList } from '../../core/api.types';
import { errorMessage } from '../../core/errors';
import { Icon } from '../../shared/icon';
import { SubjectLine } from '../../shared/subjects';

/** Kursübersicht: Schuljahr-Reiter, Suche und Kacheln. Filter stehen in der URL (?jahr=2025&suche=…). */
@Component({
  selector: 'sh-courses',
  imports: [FormsModule, RouterLink, Icon, SubjectLine],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './courses.html',
  styleUrl: './courses.scss',
})
export class CoursesPage {
  private readonly api = inject(Api);
  private readonly router = inject(Router);

  readonly jahr = input<string>();
  readonly suche = input<string>();

  protected readonly data = signal<CourseList | null>(null);
  protected readonly loading = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly query = signal('');
  protected readonly createOpen = signal(false);
  protected readonly options = signal<{ classrooms: { id: number; name: string }[]; currentYear: number } | null>(null);
  protected readonly busy = signal(false);
  protected form = { name: '', subjectCode: '', classroomId: null as number | null, description: '' };

  private read?: Subscription;
  private readonly search$ = new Subject<string>();

  protected readonly year = computed(() => {
    const y = Number(this.jahr());
    return Number.isInteger(y) && y > 2000 ? y : null;
  });

  protected readonly activeTab = computed(() => {
    const d = this.data();
    return d?.tabs.find((t) => t.year === d.year) ?? null;
  });

  constructor() {
    effect(() => {
      const year = this.year();
      const q = this.suche() ?? '';
      untracked(() => {
        this.query.set(q);
        this.load(year, q);
      });
    });
    this.search$.pipe(debounceTime(250), takeUntilDestroyed()).subscribe((q) =>
      void this.router.navigate([], { queryParams: { suche: q || null }, queryParamsHandling: 'merge', replaceUrl: true }),
    );
  }

  private load(year: number | null, q: string): void {
    this.loading.set(true);
    this.read?.unsubscribe();
    this.read = this.api.courses(year, q).subscribe({
      next: (d) => {
        this.data.set(d);
        this.loading.set(false);
        this.error.set(null);
      },
      error: (e) => {
        this.data.set(null);
        this.loading.set(false);
        this.error.set(errorMessage(e));
      },
    });
  }

  protected onSearch(q: string): void {
    this.query.set(q);
    this.search$.next(q.trim());
  }

  protected openCreate(): void {
    this.createOpen.set(true);
    if (!this.options()) {
      this.api.courseOptions().subscribe({
        next: (o) => {
          this.options.set(o);
          this.form.classroomId = o.classrooms[0]?.id ?? null;
        },
        error: (e) => this.error.set(errorMessage(e)),
      });
    }
  }

  protected create(): void {
    if (!this.form.name.trim()) return;
    this.busy.set(true);
    this.api.createCourse({
      name: this.form.name.trim(), subjectCode: this.form.subjectCode.trim() || null, classroomId: this.form.classroomId,
      description: this.form.description.trim() || null, color: null,
    }).subscribe({
      next: (c) => void this.router.navigate(['/kurse', c.id], { queryParams: { bearbeiten: 1 } }),
      error: (e) => {
        this.busy.set(false);
        this.error.set(errorMessage(e));
      },
    });
  }
}
