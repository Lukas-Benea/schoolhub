import { HttpEventType } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, OnInit, inject, input, output, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Api } from '../../core/api.service';
import { CourseDetail, CourseItem, CourseItemInput, CourseItemKind } from '../../core/api.types';
import { errorMessage } from '../../core/errors';
import { Icon } from '../../shared/icon';

export const KIND_LABEL: Record<CourseItemKind, string> = { FILE: 'Datei', ASSIGNMENT: 'Aufgabe', TEXT: 'Text', LINK: 'Link', ANNOUNCEMENT: 'Ankündigung' };
export const KIND_ICON: Record<CourseItemKind, string> = { FILE: 'file', ASSIGNMENT: 'upload', TEXT: 'note', LINK: 'link', ANNOUNCEMENT: 'message' };

type Release = 'NOW' | 'DRAFT' | 'LATER';

/** ISO → Wert für <input type="datetime-local"> in lokaler Zeit. */
export function toLocalInput(iso: string | null): string {
  if (!iso) return '';
  const d = new Date(iso);
  const p = (n: number) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}T${p(d.getHours())}:${p(d.getMinutes())}`;
}

export function fromLocalInput(v: string): string | null {
  return v ? new Date(v).toISOString() : null;
}

/** Inhalt hinzufügen oder bearbeiten (Lehrkraft). */
@Component({
  selector: 'sh-item-dialog',
  imports: [FormsModule, Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '(document:keydown.escape)': 'closed.emit()' },
  template: `
    <div class="backdrop" (click)="closed.emit()"></div>
    <form class="dialog" role="dialog" aria-modal="true" aria-labelledby="item-title" (ngSubmit)="save()">
      <header>
        <h2 id="item-title">{{ item() ? KIND_LABEL[kind()] + ' bearbeiten' : 'Inhalt hinzufügen' }}</h2>
        <p class="sub">in „{{ sectionTitle() }}“</p>
      </header>

      @if (!item()) {
        <div class="kinds" role="radiogroup" aria-label="Art des Inhalts">
          @for (k of kinds; track k) {
            <button type="button" role="radio" [attr.aria-checked]="kind() === k" (click)="kind.set(k)">
              <sh-icon [name]="KIND_ICON[k]" [size]="18" /> {{ KIND_LABEL[k] }}
            </button>
          }
        </div>
      }

      @if (kind() === 'FILE' && !item()) {
        <div class="field">
          <label for="i-file">Datei</label>
          <input id="i-file" type="file" (change)="file.set($any($event.target).files?.[0] ?? null)" />
        </div>
      }

      <div class="field">
        <label for="i-title">Titel{{ kind() === 'FILE' && !item() ? ' (optional, sonst Dateiname)' : '' }}</label>
        <input id="i-title" name="title" [(ngModel)]="form.title" maxlength="200" />
      </div>

      @if (kind() === 'LINK') {
        <div class="field">
          <label for="i-url">Adresse</label>
          <input id="i-url" name="url" type="url" [(ngModel)]="form.url" placeholder="https://" />
        </div>
      }

      @if (kind() === 'ANNOUNCEMENT' || kind() === 'TEXT' || kind() === 'ASSIGNMENT' || kind() === 'LINK') {
        <div class="field">
          <label for="i-desc">{{ kind() === 'ASSIGNMENT' ? 'Aufgabenstellung' : kind() === 'LINK' ? 'Beschreibung (optional)' : 'Text' }}</label>
          <textarea id="i-desc" name="desc" [(ngModel)]="form.description" rows="5" maxlength="8000"></textarea>
        </div>
      }

      @if (kind() === 'ASSIGNMENT') {
        <div class="row2">
          <div class="field">
            <label for="i-due">Fällig am</label>
            <input id="i-due" name="due" type="datetime-local" [(ngModel)]="form.dueAt" />
          </div>
          <div class="field">
            <label for="i-max">Max. Größe je Datei (MB)</label>
            <input id="i-max" name="max" type="number" min="1" [max]="maxUploadMb()" [(ngModel)]="form.maxMb" [placeholder]="maxUploadMb()" />
          </div>
        </div>
        <div class="field">
          <label for="i-types">Erlaubte Dateitypen</label>
          <input id="i-types" name="types" [(ngModel)]="form.allowedTypes" placeholder="z. B. pdf, zip (leer = alle)" />
        </div>
      }

      <fieldset class="release">
        <legend>Sichtbarkeit</legend>
        <label><input type="radio" name="release" value="NOW" [(ngModel)]="release" /> Freigegeben</label>
        <label><input type="radio" name="release" value="DRAFT" [(ngModel)]="release" /> Entwurf, nur für dich sichtbar</label>
        <label><input type="radio" name="release" value="LATER" [(ngModel)]="release" /> Freigeben ab</label>
        @if (release === 'LATER') {
          <input type="datetime-local" name="from" [(ngModel)]="form.visibleFrom" aria-label="Freigeben ab" />
        }
      </fieldset>

      @if (error()) { <p class="alert" role="alert">{{ error() }}</p> }
      <footer>
        <button type="button" class="btn" (click)="closed.emit()">Abbrechen</button>
        <button type="submit" class="btn primary" [disabled]="busy()">{{ item() ? 'Speichern' : 'Hinzufügen' }}</button>
      </footer>
    </form>
  `,
  styleUrl: './dialogs.scss',
})
export class ItemDialog implements OnInit {
  private readonly api = inject(Api);
  readonly courseId = input.required<number>();
  readonly sectionId = input.required<number>();
  readonly sectionTitle = input.required<string>();
  readonly item = input<CourseItem | null>(null);
  readonly maxUploadMb = input(25);
  readonly closed = output<void>();
  readonly saved = output<CourseDetail>();

  protected readonly KIND_LABEL = KIND_LABEL;
  protected readonly KIND_ICON = KIND_ICON;
  protected readonly kinds: CourseItemKind[] = ['FILE', 'ASSIGNMENT', 'TEXT', 'LINK', 'ANNOUNCEMENT'];
  protected readonly kind = signal<CourseItemKind>('FILE');
  protected readonly file = signal<File | null>(null);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  protected form = { title: '', description: '', url: '', dueAt: '', maxMb: null as number | null, allowedTypes: '', visibleFrom: '' };
  protected release: Release = 'NOW';

  ngOnInit(): void {
    const i = this.item();
    if (!i) return;
    this.kind.set(i.kind);
    this.form = {
      title: i.title, description: i.description ?? '', url: i.url ?? '', dueAt: toLocalInput(i.dueAt), maxMb: i.maxMb,
      allowedTypes: i.allowedTypes.join(', '), visibleFrom: toLocalInput(i.visibleFrom),
    };
    this.release = !i.visible ? 'DRAFT' : i.visibleFrom ? 'LATER' : 'NOW';
  }

  protected save(): void {
    const f = this.form;
    const body: CourseItemInput = {
      kind: this.kind(),
      title: f.title.trim() || undefined,
      description: f.description.trim(),
      url: this.kind() === 'LINK' ? f.url.trim() : null,
      visible: this.release !== 'DRAFT',
      visibleFrom: this.release === 'LATER' ? fromLocalInput(f.visibleFrom) : null,
      dueAt: this.kind() === 'ASSIGNMENT' ? fromLocalInput(f.dueAt) : null,
      allowedTypes: this.kind() === 'ASSIGNMENT' ? f.allowedTypes.trim() || null : null,
      maxMb: this.kind() === 'ASSIGNMENT' && f.maxMb ? Number(f.maxMb) : null,
    };
    if (this.release === 'LATER' && !body.visibleFrom) {
      this.error.set('Bitte den Zeitpunkt der Freigabe angeben.');
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    const done = {
      next: (d: CourseDetail) => this.saved.emit(d),
      error: (e: unknown) => {
        this.busy.set(false);
        this.error.set(errorMessage(e));
      },
    };
    const i = this.item();
    if (i) {
      this.api.updateCourseItem(this.courseId(), i.id, body).subscribe(done);
    } else if (this.kind() === 'FILE') {
      const file = this.file();
      if (!file) {
        this.busy.set(false);
        this.error.set('Bitte eine Datei auswählen.');
        return;
      }
      this.api.addCourseFile(this.courseId(), this.sectionId(), file, body.title ?? null, body.visible!, body.visibleFrom ?? null).subscribe({
        next: (ev) => {
          if (ev.type === HttpEventType.Response && ev.body) this.saved.emit(ev.body);
        },
        error: done.error,
      });
    } else {
      if (!body.title) {
        this.busy.set(false);
        this.error.set('Bitte einen Titel eingeben.');
        return;
      }
      this.api.addCourseItem(this.courseId(), this.sectionId(), body).subscribe(done);
    }
  }
}
