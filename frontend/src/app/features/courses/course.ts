import { ChangeDetectionStrategy, Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { Observable } from 'rxjs';
import { MoodleStore } from '../../core/moodle-store.service';
import { Subscription } from 'rxjs';
import { Api } from '../../core/api.service';
import { CourseDetail, CourseItem, CourseSection } from '../../core/api.types';
import { fileSize } from '../../core/dates';
import { errorMessage } from '../../core/errors';
import { ConfirmService } from '../../shared/confirm.service';
import { STATE_LABEL, dueLabel, dueRelative } from '../../shared/due';
import { downloadFile, fileIcon, linkify } from '../../shared/files';
import { Icon } from '../../shared/icon';
import { SubjectLine } from '../../shared/subjects';
import { ItemDialog, KIND_ICON } from './item-dialog';
import { SubmissionsDialog } from './submissions-dialog';
import { SubmitDialog } from './submit-dialog';

interface Drag {
  type: 'item' | 'section';
  id: number;
}

/**
 * Kursseite. Deep Links: /kurse/12?abschnitt=3&inhalt=7, ?bearbeiten=1 (Lehrkraft), ?abgaben=7 (Abgabenliste).
 * Abschnitte sind aufklappbar; im Bearbeiten-Modus lassen sich Abschnitte und Inhalte ziehen oder mit Pfeilen verschieben.
 */
@Component({
  selector: 'sh-course',
  imports: [FormsModule, RouterLink, Icon, SubjectLine, SubmitDialog, ItemDialog, SubmissionsDialog],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './course.html',
  styleUrls: ['./course.scss', './dialogs.scss'],
})
export class CoursePage {
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  private readonly confirm = inject(ConfirmService);

  private readonly tasks = inject(MoodleStore);
  private read?: Subscription;
  readonly id = input.required<string>();
  readonly abschnitt = input<string>();
  readonly inhalt = input<string>();
  readonly bearbeiten = input<string>();
  readonly abgaben = input<string>();

  protected readonly course = signal<CourseDetail | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly notFound = signal(false);
  protected readonly busy = signal(false);
  protected readonly flash = signal<string | null>(null);
  /** Zugeklappte Abschnitte (standardmäßig sind alle offen). */
  protected readonly collapsed = signal<Set<number>>(new Set());
  protected readonly expandedItem = signal<number | null>(null);
  protected readonly renaming = signal<number | null>(null);
  protected readonly submitFor = signal<CourseItem | null>(null);
  protected readonly itemDialog = signal<{ section: CourseSection; item: CourseItem | null } | null>(null);
  protected readonly drag = signal<Drag | null>(null);
  protected readonly dropTarget = signal<string | null>(null);
  protected readonly tocOpen = signal(false);
  protected newSection = '';
  protected renameValue = '';

  protected readonly editMode = computed(() => !!this.course()?.canEdit && this.bearbeiten() === '1');
  protected readonly activeSectionId = computed(() => Number(this.abschnitt()) || null);
  protected readonly activeSection = computed(() => this.course()?.sections.find((s) => s.id === this.activeSectionId()) ?? null);
  protected readonly submissionsItem = computed(() => Number(this.abgaben()) || null);

  protected readonly items = computed(() => this.course()?.sections.flatMap(s => s.items) ?? []);
  protected readonly progress = computed(() => {
    const items = this.items().filter(i => i.kind !== 'ANNOUNCEMENT');
    return { total: items.length, done: items.filter(i => i.completed).length };
  });
  protected readonly deadlines = computed(() => this.items().filter(i =>
    i.kind === 'ASSIGNMENT' && i.dueAt && !i.completed && i.released)
    .sort((a, b) => Date.parse(a.dueAt!) - Date.parse(b.dueAt!)).slice(0, 3));
  protected readonly news = computed(() => this.items().filter(i => i.kind === 'ANNOUNCEMENT' && i.released)
    .sort((a, b) => Date.parse(b.visibleFrom || b.createdAt) - Date.parse(a.visibleFrom || a.createdAt)).slice(0, 3));

  protected mark(item: CourseItem): void {
    this.run(this.api.setCourseCompletion(this.course()!.id, item.id, !item.completed));
  }

  protected readonly stateLabel = STATE_LABEL;
  protected readonly due = dueLabel;
  protected readonly rel = dueRelative;
  protected readonly size = fileSize;
  protected readonly linkify = linkify;
  protected readonly kindIcon = KIND_ICON;

  constructor() {
    effect(() => {
      const id = Number(this.id());
      untracked(() => this.load(id));
    });
    // Deep Link auf einen Inhalt: Abschnitt aufklappen, Inhalt öffnen und hinscrollen
    effect(() => {
      const c = this.course();
      const target = Number(this.inhalt()) || null;
      const section = this.activeSectionId();
      if (!c) return;
      untracked(() => {
        if (target) {
          const item = c.sections.flatMap((s) => s.items).find((i) => i.id === target);
          if (item) {
            this.expand(item.sectionId);
            this.expandedItem.set(item.id);
            this.scrollTo(`item-${item.id}`);
          }
        } else if (section) {
          this.expand(section);
          this.scrollTo(`section-${section}`);
        }
      });
    });
  }

  private load(id: number): void {
    this.read?.unsubscribe();
    this.course.set(null);
    this.error.set(null);
    this.submitFor.set(null);
    this.itemDialog.set(null);
    this.collapsed.set(new Set());
    this.read = this.api.course(id).subscribe({
      next: (c) => {
        this.course.set(c);
        this.error.set(null);
      },
      error: (e) => {
        this.notFound.set((e as { status?: number }).status === 404);
        this.error.set(errorMessage(e));
      },
    });
  }

  private scrollTo(id: string): void {
    setTimeout(() => document.getElementById(id)?.scrollIntoView({ behavior: 'smooth', block: 'start' }), 60);
  }

  /** Führt eine Änderung aus und übernimmt den neuen Stand des Kurses. */
  private run(req: Observable<CourseDetail>, message?: string): void {
    this.busy.set(true);
    req.subscribe({
      next: (c) => {
        this.busy.set(false);
        if (c.id !== Number(this.id())) return;
        this.course.set(c);
        if (message && !c.canEdit) this.tasks.loadLocal();
        if (message) this.showFlash(message);
      },
      error: (e) => {
        this.busy.set(false);
        this.error.set(errorMessage(e));
      },
    });
  }

  private showFlash(msg: string): void {
    this.flash.set(msg);
    setTimeout(() => this.flash.set(null), 3500);
  }

  // ── Navigation ────────────────────────────────────────────

  protected isOpen(s: CourseSection): boolean {
    return !this.collapsed().has(s.id);
  }

  protected toggleSection(s: CourseSection): void {
    this.collapsed.update((set) => {
      const n = new Set(set);
      if (n.has(s.id)) n.delete(s.id);
      else n.add(s.id);
      return n;
    });
  }

  private expand(sectionId: number): void {
    this.collapsed.update((set) => {
      const n = new Set(set);
      n.delete(sectionId);
      return n;
    });
  }

  protected goSection(s: CourseSection): void {
    this.tocOpen.set(false);
    void this.router.navigate([], { queryParams: { abschnitt: s.id, inhalt: null }, queryParamsHandling: 'merge' });
  }

  protected toggleItem(i: CourseItem): void {
    const open = this.expandedItem() === i.id ? null : i.id;
    this.expandedItem.set(open);
    void this.router.navigate([], { queryParams: { inhalt: open, abschnitt: open ? i.sectionId : this.abschnitt() ?? null },
      queryParamsHandling: 'merge', replaceUrl: true });
  }

  protected setEdit(on: boolean): void {
    void this.router.navigate([], { queryParams: { bearbeiten: on ? 1 : null }, queryParamsHandling: 'merge' });
  }

  protected openSubmissions(i: CourseItem): void {
    void this.router.navigate([], { queryParams: { abgaben: i.id }, queryParamsHandling: 'merge' });
  }

  protected closeSubmissions(): void {
    void this.router.navigate([], { queryParams: { abgaben: null }, queryParamsHandling: 'merge', replaceUrl: true });
  }

  protected visibleCount(s: CourseSection): number {
    return s.items.length;
  }

  protected openCount(s: CourseSection): number {
    return s.items.filter((i) => i.state === 'OPEN' || i.state === 'OVERDUE').length;
  }

  // ── Inhalte ───────────────────────────────────────────────

  protected icon(i: CourseItem): string {
    return i.kind === 'FILE' && i.file ? fileIcon(i.file.contentType) : this.kindIcon[i.kind];
  }

  protected fileType(i: CourseItem): string {
    const n = i.file?.name ?? '';
    return n.includes('.') ? n.split('.').pop()!.toUpperCase() : 'Datei';
  }

  protected host(url: string | null): string {
    try {
      return url ? new URL(url).host : '';
    } catch {
      return '';
    }
  }

  protected download(i: CourseItem): void {
    const c = this.course()!;
    this.api.courseItemFile(c.id, i.id).subscribe({
      next: (b) => downloadFile(b, i.file?.name ?? i.title),
      error: (e) => this.error.set(errorMessage(e)),
    });
  }

  protected downloadOwn(f: { id: number; name: string }): void {
    this.api.courseSubmissionFile(f.id).subscribe({
      next: (b) => downloadFile(b, f.name),
      error: (e) => this.error.set(errorMessage(e)),
    });
  }

  protected onSubmitted(c: CourseDetail): void {
    this.course.set(c);
    this.tasks.loadLocal();
  }

  protected async withdraw(i: CourseItem): Promise<void> {
    const ok = await this.confirm.ask({
      title: 'Abgabe zurückziehen?', message: 'Deine hochgeladenen Dateien werden gelöscht. Bis zur Frist kannst du neu abgeben.',
      confirmLabel: 'Zurückziehen', danger: true,
    });
    if (ok) this.run(this.api.withdrawCourseSubmission(this.course()!.id, i.id), 'Abgabe zurückgezogen.');
  }

  protected isPast(iso: string): boolean {
    return new Date(iso).getTime() < Date.now();
  }

  /** Zurückziehen nur vor der Frist (das Backend prüft dasselbe). */
  protected canWithdraw(i: CourseItem): boolean {
    return !!i.mySubmission && (!i.dueAt || new Date(i.dueAt).getTime() > Date.now());
  }

  protected releaseNote(i: CourseItem): string | null {
    if (!i.visible) return 'Entwurf';
    if (!i.released && i.visibleFrom) {
      return 'ab ' + new Date(i.visibleFrom).toLocaleString('de-AT', { day: 'numeric', month: 'numeric', hour: '2-digit', minute: '2-digit' });
    }
    return null;
  }

  // ── Bearbeiten ────────────────────────────────────────────

  protected addSection(): void {
    const t = this.newSection.trim();
    if (!t) return;
    this.newSection = '';
    this.run(this.api.addCourseSection(this.course()!.id, t), 'Abschnitt hinzugefügt.');
  }

  protected startRename(s: CourseSection): void {
    this.renameValue = s.title;
    this.renaming.set(s.id);
  }

  protected saveRename(s: CourseSection): void {
    const t = this.renameValue.trim();
    this.renaming.set(null);
    if (t && t !== s.title) this.run(this.api.updateCourseSection(this.course()!.id, s.id, { title: t }));
  }

  protected toggleSectionVisible(s: CourseSection): void {
    this.run(this.api.updateCourseSection(this.course()!.id, s.id, { visible: !s.visible }),
      s.visible ? 'Abschnitt ist jetzt ein Entwurf.' : 'Abschnitt freigegeben.');
  }

  protected async deleteSection(s: CourseSection): Promise<void> {
    const ok = await this.confirm.ask({
      title: `„${s.title}“ löschen?`, message: `Der Abschnitt und alle ${s.items.length} Inhalte darin werden gelöscht, auch Abgaben.`,
      confirmLabel: 'Löschen', danger: true,
    });
    if (ok) this.run(this.api.deleteCourseSection(this.course()!.id, s.id), 'Abschnitt gelöscht.');
  }

  protected moveSection(s: CourseSection, dir: -1 | 1): void {
    const ids = this.course()!.sections.map((x) => x.id);
    const i = ids.indexOf(s.id);
    const j = i + dir;
    if (j < 0 || j >= ids.length) return;
    [ids[i], ids[j]] = [ids[j], ids[i]];
    this.run(this.api.orderCourseSections(this.course()!.id, ids));
  }

  protected moveItem(s: CourseSection, item: CourseItem, dir: -1 | 1): void {
    const ids = s.items.map((x) => x.id);
    const i = ids.indexOf(item.id);
    const j = i + dir;
    if (j < 0 || j >= ids.length) return;
    [ids[i], ids[j]] = [ids[j], ids[i]];
    this.run(this.api.orderCourseItems(this.course()!.id, s.id, ids));
  }

  protected toggleItemVisible(i: CourseItem): void {
    this.run(this.api.updateCourseItem(this.course()!.id, i.id, {
      title: i.title, description: i.description, url: i.url, visible: !i.visible, visibleFrom: i.visibleFrom, dueAt: i.dueAt,
      allowedTypes: i.allowedTypes.join(','), maxMb: i.maxMb,
    }), i.visible ? 'Als Entwurf markiert.' : 'Freigegeben.');
  }

  protected async deleteItem(i: CourseItem): Promise<void> {
    const extra = i.kind === 'ASSIGNMENT' && i.submissionCount ? ` Auch ${i.submissionCount} Abgaben werden gelöscht.` : '';
    const ok = await this.confirm.ask({ title: `„${i.title}“ löschen?`, message: 'Das lässt sich nicht rückgängig machen.' + extra,
      confirmLabel: 'Löschen', danger: true });
    if (ok) this.run(this.api.deleteCourseItem(this.course()!.id, i.id), 'Inhalt gelöscht.');
  }

  protected onItemSaved(c: CourseDetail): void {
    this.itemDialog.set(null);
    this.course.set(c);
    this.showFlash('Gespeichert.');
  }

  protected enroll(): void {
    this.run(this.api.enrollCourse(this.course()!.id), 'Teilnehmende aus der Klasse übernommen.');
  }

  protected async deleteCourse(): Promise<void> {
    const c = this.course()!;
    const ok = await this.confirm.ask({ title: `Kurs „${c.name}“ löschen?`,
      message: 'Alle Abschnitte, Dateien und Abgaben werden endgültig gelöscht.', confirmLabel: 'Kurs löschen', danger: true });
    if (!ok) return;
    this.api.deleteCourse(c.id).subscribe({
      next: () => void this.router.navigate(['/kurse']),
      error: (e) => this.error.set(errorMessage(e)),
    });
  }

  // ── Ziehen und Ablegen ────────────────────────────────────

  protected onDragStart(e: DragEvent, d: Drag): void {
    if (!this.editMode()) return;
    e.stopPropagation();
    e.dataTransfer?.setData('text/plain', `${d.type}:${d.id}`);
    if (e.dataTransfer) e.dataTransfer.effectAllowed = 'move';
    this.drag.set(d);
  }

  protected onDragOver(e: DragEvent, key: string, accepts: Drag['type']): void {
    const d = this.drag();
    if (!d || d.type !== accepts) return;
    e.preventDefault();
    e.stopPropagation();
    this.dropTarget.set(key);
  }

  protected onDragEnd(): void {
    this.drag.set(null);
    this.dropTarget.set(null);
  }

  /** Inhalt vor {@code before} (oder ans Ende) des Abschnitts legen. */
  protected dropItem(e: DragEvent, section: CourseSection, before: CourseItem | null): void {
    const d = this.drag();
    this.onDragEnd();
    if (!d || d.type !== 'item') return;
    e.preventDefault();
    e.stopPropagation();
    if (before?.id === d.id) return;
    const ids = section.items.map((i) => i.id).filter((id) => id !== d.id);
    const at = before ? ids.indexOf(before.id) : ids.length;
    ids.splice(at < 0 ? ids.length : at, 0, d.id);
    this.run(this.api.orderCourseItems(this.course()!.id, section.id, ids));
  }

  protected dropSection(e: DragEvent, before: CourseSection): void {
    const d = this.drag();
    this.onDragEnd();
    if (!d || d.type !== 'section' || d.id === before.id) return;
    e.preventDefault();
    const ids = this.course()!.sections.map((s) => s.id).filter((id) => id !== d.id);
    ids.splice(ids.indexOf(before.id), 0, d.id);
    this.run(this.api.orderCourseSections(this.course()!.id, ids));
  }
}
