import { ChangeDetectionStrategy, Component, OnInit, computed, inject, input, output, signal } from '@angular/core';
import { Api } from '../../core/api.service';
import { CourseFileInfo, CourseSubmissionOverview } from '../../core/api.types';
import { fileSize } from '../../core/dates';
import { errorMessage } from '../../core/errors';
import { STATE_LABEL, dueLabel } from '../../shared/due';
import { downloadFile, fileIcon } from '../../shared/files';
import { Icon } from '../../shared/icon';

type Filter = 'ALL' | 'IN' | 'MISSING';

/** Abgabenliste einer Aufgabe für die Lehrkraft: alle Teilnehmenden, mit Download. */
@Component({
  selector: 'sh-submissions-dialog',
  imports: [Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '(document:keydown.escape)': 'closed.emit()' },
  template: `
    <div class="backdrop" (click)="closed.emit()"></div>
    <section class="dialog wide" role="dialog" aria-modal="true" aria-labelledby="subs-title">
      <header class="head-row">
        <div>
          <h2 id="subs-title">Abgaben</h2>
          @if (data(); as d) {
            <p class="sub">{{ d.title }}@if (d.dueAt) {, fällig {{ due(d.dueAt) }}}</p>
          }
        </div>
        <button type="button" class="btn ghost icon" (click)="closed.emit()" aria-label="Schließen"><sh-icon name="close" /></button>
      </header>

      @if (data(); as d) {
        <div class="meter" [attr.aria-label]="d.submitted + ' von ' + d.total + ' abgegeben'">
          <strong class="num">{{ d.submitted }}</strong><span>von {{ d.total }} abgegeben</span>
          <span class="bar"><span [style.width.%]="d.total ? (d.submitted / d.total) * 100 : 0"></span></span>
        </div>
        <div class="seg" role="group" aria-label="Filter">
          <button type="button" [attr.aria-pressed]="filter() === 'ALL'" (click)="filter.set('ALL')">Alle</button>
          <button type="button" [attr.aria-pressed]="filter() === 'IN'" (click)="filter.set('IN')">Abgegeben</button>
          <button type="button" [attr.aria-pressed]="filter() === 'MISSING'" (click)="filter.set('MISSING')">Fehlt</button>
        </div>
        <ul class="subs">
          @for (r of rows(); track r.studentId) {
            <li>
              <span class="who" [title]="r.studentName">{{ r.studentName }}</span>
              <span class="state" [class]="r.status"><i aria-hidden="true"></i>{{ label[r.status] }}</span>
              <span class="when">{{ r.submittedAt ? stamp(r.submittedAt) : '' }}</span>
              <span class="dl">
                @for (f of r.files; track f.id) {
                  <button type="button" class="file-btn" (click)="download(f)" [title]="f.name + ', ' + size(f.size)">
                    <sh-icon [name]="icon(f)" [size]="14" /><span>{{ f.name }}</span>
                  </button>
                }
              </span>
            </li>
          } @empty {
            <li class="none">Niemand in dieser Auswahl.</li>
          }
        </ul>
      } @else if (error()) {
        <p class="alert" role="alert">{{ error() }}</p>
      } @else {
        <div class="skeleton" style="height: 240px"></div>
      }
    </section>
  `,
  styleUrl: './dialogs.scss',
})
export class SubmissionsDialog implements OnInit {
  private readonly api = inject(Api);
  readonly courseId = input.required<number>();
  readonly itemId = input.required<number>();
  readonly closed = output<void>();

  protected readonly data = signal<CourseSubmissionOverview | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly filter = signal<Filter>('ALL');
  protected readonly label = STATE_LABEL;
  protected readonly due = dueLabel;
  protected readonly size = fileSize;

  protected readonly rows = computed(() => {
    const rows = this.data()?.rows ?? [];
    const f = this.filter();
    if (f === 'IN') return rows.filter((r) => r.submittedAt);
    if (f === 'MISSING') return rows.filter((r) => !r.submittedAt);
    return rows;
  });

  ngOnInit(): void {
    this.api.courseSubmissions(this.courseId(), this.itemId()).subscribe({
      next: (d) => this.data.set(d),
      error: (e) => this.error.set(errorMessage(e)),
    });
  }

  protected stamp(iso: string): string {
    return new Date(iso).toLocaleString('de-AT', { day: 'numeric', month: 'numeric', hour: '2-digit', minute: '2-digit' });
  }

  protected icon(f: CourseFileInfo): string {
    return fileIcon(f.contentType);
  }

  protected download(f: CourseFileInfo): void {
    this.api.courseSubmissionFile(f.id).subscribe({
      next: (b) => downloadFile(b, f.name),
      error: (e) => this.error.set(errorMessage(e)),
    });
  }
}
