import { ChangeDetectionStrategy, Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { Subscription } from 'rxjs';
import { Router, RouterLink } from '@angular/router';
import { Api } from '../../core/api.service';
import { MoodleCourse, MoodleModule, MoodleModuleFile, MoodleSection } from '../../core/api.types';
import { fileSize } from '../../core/dates';
import { errorCode, errorMessage } from '../../core/errors';
import { MoodleStore } from '../../core/moodle-store.service';
import { dueLabel, dueRelative } from '../../shared/due';
import { downloadFile, fileIcon } from '../../shared/files';
import { Icon } from '../../shared/icon';
import { SubjectLine } from '../../shared/subjects';
import { AssignmentSheet } from '../moodle/assignment-sheet';
import { MOD_LABEL } from './moodle-activity';

const MOD_ICON: Record<string, string> = {
  resource: 'file', folder: 'folder', url: 'link', assign: 'upload', page: 'note', label: 'note', forum: 'message',
  quiz: 'clipboard', book: 'book', choice: 'list', feedback: 'list', lesson: 'book',
};


/**
 * Moodle-Kurs live aus Moodle: Abschnitte, Dateien, Links, Texte, Aufgaben. Dateien laufen über SchoolHub
 * (der Moodle-Schlüssel bleibt im Backend). Deep Links: ?abschnitt=…&inhalt=<cmid>&aufgabe=<id>.
 */
@Component({
  selector: 'sh-moodle-course',
  imports: [RouterLink, Icon, SubjectLine, AssignmentSheet],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './moodle-course.html',
  styleUrls: ['./course.scss', './dialogs.scss', './moodle-course.scss'],
})
export class MoodleCoursePage {
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  private readonly moodleStore = inject(MoodleStore);

  private read?: Subscription;
  readonly id = input.required<string>();
  readonly abschnitt = input<string>();
  readonly inhalt = input<string>();
  readonly aufgabe = input<string>();

  protected readonly course = signal<MoodleCourse | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly notConnected = signal(false);
  protected readonly collapsed = signal<Set<number>>(new Set());
  protected readonly expanded = signal<number | null>(null);
  protected readonly tocOpen = signal(false);
  protected readonly downloading = signal<string | null>(null);

  protected readonly activeSectionId = computed(() => Number(this.abschnitt()) || null);
  protected readonly activeSection = computed(() => this.course()?.sections.find((s) => s.id === this.activeSectionId()) ?? null);
  protected readonly openAssignment = computed(() => Number(this.aufgabe()) || null);
  protected readonly subjectCode = computed(() => {
    const s = this.course()?.shortName ?? '';
    const tail = s.includes('-') ? s.split('-').pop()!.trim() : '';
    return /^[A-Za-z0-9]{1,6}$/.test(tail) ? tail.toUpperCase() : null;
  });

  protected readonly modules = computed(() => this.course()?.sections.flatMap(s => s.modules) ?? []);
  protected readonly progress = computed(() => {
    const tracked = this.modules().filter(m => m.completionState != null);
    return { total: tracked.length, done: tracked.filter(m => [1, 2, 3].includes(m.completionState!)).length };
  });
  protected readonly deadlines = computed(() => this.modules().filter(m => m.assignment?.dueDate &&
    ['OPEN','DRAFT','OVERDUE','NOT_OPEN'].includes(m.assignment.state))
    .sort((a,b) => Date.parse(a.assignment!.dueDate!) - Date.parse(b.assignment!.dueDate!)).slice(0,3));
  protected readonly due = dueLabel;
  protected readonly rel = dueRelative;
  protected readonly size = fileSize;
  protected readonly fileIcon = fileIcon;

  constructor() {
    effect(() => {
      const id = Number(this.id());
      untracked(() => this.load(id));
    });
    effect(() => {
      const c = this.course();
      const target = Number(this.inhalt()) || null;
      const section = this.activeSectionId();
      if (!c) return;
      untracked(() => {
        if (target) {
          const s = c.sections.find((x) => x.modules.some((m) => m.cmid === target));
          if (s) this.expand(s.id);
          this.expanded.set(target);
          this.scrollTo(`mod-${target}`);
        } else if (section) {
          this.expand(section);
          this.scrollTo(`section-${section}`);
        }
      });
    });
  }

  private load(id: number): void {
    this.read?.unsubscribe();
    if (this.course()?.id !== id) { this.course.set(null); this.collapsed.set(new Set()); }
    this.error.set(null);
    this.read = this.api.moodleCourse(id).subscribe({
      next: (c) => {
        this.course.set(c);
        this.error.set(null);
      },
      error: (e) => {
        this.notConnected.set(errorCode(e) === 'NO_MOODLE');
        this.error.set(errorMessage(e));
      },
    });
  }

  private scrollTo(id: string): void {
    setTimeout(() => document.getElementById(id)?.scrollIntoView({ behavior: 'smooth', block: 'start' }), 60);
  }

  protected isOpen(s: MoodleSection): boolean {
    return !this.collapsed().has(s.id);
  }

  protected toggleSection(s: MoodleSection): void {
    this.collapsed.update((set) => {
      const n = new Set(set);
      if (n.has(s.id)) n.delete(s.id);
      else n.add(s.id);
      return n;
    });
  }

  private expand(id: number): void {
    this.collapsed.update((set) => {
      const n = new Set(set);
      n.delete(id);
      return n;
    });
  }

  protected toggleModule(m: MoodleModule): void {
    const open = this.expanded() === m.cmid ? null : m.cmid;
    this.expanded.set(open);
    void this.router.navigate([], { queryParams: { inhalt: open }, queryParamsHandling: 'merge', replaceUrl: true });
  }

  protected icon(m: MoodleModule): string {
    if (m.modName === 'resource' && m.files[0]?.mimeType) return fileIcon(m.files[0].mimeType);
    return MOD_ICON[m.modName] ?? 'file';
  }

  protected kindLabel(m: MoodleModule): string {
    return MOD_LABEL[m.modName] ?? 'Aktivität';
  }

  /** Inhalte, die SchoolHub selbst darstellt; alles andere öffnet Moodle. */
  protected handled(m: MoodleModule): boolean {
    return ['resource', 'folder', 'url', 'assign', 'page', 'label'].includes(m.modName);
  }

  protected fileMeta(f: MoodleModuleFile): string {
    const ext = f.name.includes('.') ? f.name.split('.').pop()!.toUpperCase() : 'Datei';
    return `${ext}, ${fileSize(f.size)}`;
  }

  protected host(url: string | null): string {
    try {
      return url ? new URL(url).host : '';
    } catch {
      return '';
    }
  }

  protected download(m: MoodleModule, f: MoodleModuleFile): void {
    const c = this.course()!;
    const key = `${m.cmid}:${f.index}`;
    this.downloading.set(key);
    this.api.moodleCourseFile(c.id, m.cmid, f.index).subscribe({
      next: (b) => {
        this.downloading.set(null);
        downloadFile(b, f.name);
      },
      error: (e) => {
        this.downloading.set(null);
        this.error.set(errorMessage(e));
      },
    });
  }

  protected openSheet(m: MoodleModule): void {
    if (m.assignmentId) void this.router.navigate([], { queryParams: { aufgabe: m.assignmentId }, queryParamsHandling: 'merge' });
  }

  protected closeSheet(): void {
    void this.router.navigate([], { queryParams: { aufgabe: null }, queryParamsHandling: 'merge', replaceUrl: true });
  }

  protected onChanged(): void {
    this.moodleStore.loadAssignments();
    this.load(Number(this.id()));
  }

  protected stamp(iso: string): string {
    return iso ? new Date(iso).toLocaleTimeString('de-AT', { hour: '2-digit', minute: '2-digit' }) : '';
  }

  protected stateLabel(state: string): string {
    return ({ OPEN: 'Offen', DRAFT: 'Entwurf', OVERDUE: 'Überfällig', SUBMITTED: 'Abgegeben', GRADED: 'Bewertet',
      CLOSED: 'Geschlossen', NOT_OPEN: 'Noch nicht offen' } as Record<string, string>)[state] ?? state;
  }

  protected stateClass(state: string): string {
    return state === 'GRADED' ? 'SUBMITTED' : state === 'DRAFT' ? 'OPEN' : state;
  }
}
