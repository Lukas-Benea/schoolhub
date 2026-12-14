import { ChangeDetectionStrategy, Component, DestroyRef, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { Subscription } from 'rxjs';
import { DomSanitizer, SafeResourceUrl } from '@angular/platform-browser';
import { Router, RouterLink } from '@angular/router';
import { Api } from '../../core/api.service';
import { MoodleActivity, MoodleDiscussion, MoodleModuleFile, MoodlePost } from '../../core/api.types';
import { fileSize } from '../../core/dates';
import { errorMessage } from '../../core/errors';
import { MoodleStore } from '../../core/moodle-store.service';
import { dueLabel, dueRelative } from '../../shared/due';
import { FilePreview, PreviewTarget } from '../../shared/file-preview';
import { downloadFile, fileIcon } from '../../shared/files';
import { Icon } from '../../shared/icon';
import { AssignmentSheet } from '../moodle/assignment-sheet';

export const MOD_ICON: Record<string, string> = {
  resource: 'file', folder: 'folder', url: 'link', assign: 'upload', page: 'note', label: 'note', forum: 'message',
  quiz: 'clipboard', book: 'book', choice: 'list', feedback: 'list', lesson: 'book',
};

export const MOD_LABEL: Record<string, string> = {
  resource: 'Datei', folder: 'Verzeichnis', url: 'Link', assign: 'Aufgabe', page: 'Textseite', forum: 'Forum', quiz: 'Test',
  book: 'Buch', choice: 'Abstimmung', feedback: 'Feedback', lesson: 'Lektion', workshop: 'Workshop', glossary: 'Glossar',
  wiki: 'Wiki', h5pactivity: 'H5P', scorm: 'Lernpaket', lti: 'Externes Tool', chat: 'Chat', data: 'Datenbank',
  bigbluebuttonbn: 'Videokonferenz',
};

const PREVIEWABLE = (t: string | null) => !!t && (t === 'application/pdf' || t.startsWith('image/'));

/**
 * Ein Moodle-Inhalt als eigene Seite in SchoolHub – wie die Aktivitätsseite in Moodle:
 * Datei mit Vorschau, Verzeichnis, Link, Textseite, Aufgabe mit Abgabe, Forum mit Diskussionen.
 * Unten "Vorherige / Nächste" in Kursreihenfolge.
 */
@Component({
  selector: 'sh-moodle-activity',
  imports: [RouterLink, Icon, AssignmentSheet, FilePreview],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './moodle-activity.html',
  styleUrls: ['./course.scss', './dialogs.scss', './moodle-course.scss', './moodle-activity.scss'],
})
export class MoodleActivityPage {
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  private readonly sanitizer = inject(DomSanitizer);
  private readonly moodleStore = inject(MoodleStore);

  readonly id = input.required<string>();
  readonly cmid = input.required<string>();
  readonly diskussion = input<string>();

  protected readonly data = signal<MoodleActivity | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly previewUrl = signal<SafeResourceUrl | null>(null);
  protected readonly imageUrl = signal<string | null>(null);
  protected readonly previewError = signal<string | null>(null);
  protected readonly posts = signal<Record<number, MoodlePost[] | 'loading' | string>>({});
  protected readonly sheetOpen = signal(false);
  protected readonly preview = signal<{ target: PreviewTarget; file: MoodleModuleFile } | null>(null);

  protected readonly mod = computed(() => this.data()?.module ?? null);
  protected readonly openDiscussion = computed(() => Number(this.diskussion()) || null);

  protected readonly due = dueLabel;
  protected readonly rel = dueRelative;
  protected readonly size = fileSize;
  protected readonly fileIcon = fileIcon;
  protected readonly modLabel = MOD_LABEL;
  protected readonly modIcon = MOD_ICON;
  private request?: Subscription;
  private inlineRequest?: Subscription;
  private objectUrl: string | null = null;

  constructor() {
    inject(DestroyRef).onDestroy(() => { this.request?.unsubscribe(); this.inlineRequest?.unsubscribe(); this.revoke(); });
    effect(() => {
      const id = Number(this.id());
      const cmid = Number(this.cmid());
      untracked(() => this.load(id, cmid));
    });
    effect(() => {
      const d = this.openDiscussion();
      if (d && this.data()) untracked(() => this.loadPosts(d));
    });
  }

  private load(id: number, cmid: number): void {
    this.request?.unsubscribe();
    this.inlineRequest?.unsubscribe();
    this.preview.set(null);
    this.data.set(null);
    this.error.set(null);
    this.revoke();
    this.sheetOpen.set(false);
    this.request = this.api.moodleActivity(id, cmid).subscribe({
      next: (a) => {
        this.data.set(a);
        const f = a.module.files[0];
        if (a.module.modName === 'resource' && f && PREVIEWABLE(f.mimeType)) this.loadInline(a, f);
        window.scrollTo({ top: 0 });
      },
      error: (e) => this.error.set(errorMessage(e)),
    });
  }

  private loadInline(a: MoodleActivity, f: MoodleModuleFile): void {
    this.inlineRequest = this.api.moodleCourseFileInline(a.courseId, a.module.cmid, f.index).subscribe({
      next: (blob) => {
        const url = URL.createObjectURL(new Blob([blob], { type: f.mimeType ?? blob.type }));
        this.objectUrl = url;
        if (f.mimeType === 'application/pdf') this.previewUrl.set(this.sanitizer.bypassSecurityTrustResourceUrl(url));
        else this.imageUrl.set(url);
      },
      error: (e) => this.previewError.set(errorMessage(e, 'Die Vorschau konnte nicht geladen werden.')),
    });
  }

  private revoke(): void {
    if (this.objectUrl) URL.revokeObjectURL(this.objectUrl);
    this.objectUrl = null;
    this.previewUrl.set(null);
    this.imageUrl.set(null);
    this.previewError.set(null);
  }

  protected download(f: MoodleModuleFile): void {
    const a = this.data()!;
    this.api.moodleCourseFile(a.courseId, a.module.cmid, f.index).subscribe({
      next: (b) => downloadFile(b, f.name),
      error: (e) => this.error.set(errorMessage(e)),
    });
  }

  protected openPreview(f: MoodleModuleFile): void {
    if (!PREVIEWABLE(f.mimeType) && !(f.mimeType ?? '').startsWith('text/')) {
      this.download(f);
      return;
    }
    this.preview.set({ target: { id: f.index, name: f.name, contentType: f.mimeType ?? 'application/octet-stream', size: f.size }, file: f });
  }

  protected loaderFor(f: MoodleModuleFile) {
    const a = this.data()!;
    return this.api.moodleCourseFileInline(a.courseId, a.module.cmid, f.index);
  }

  protected canPreview(f: MoodleModuleFile): boolean {
    return PREVIEWABLE(f.mimeType) || (f.mimeType ?? '').startsWith('text/');
  }

  protected toggleDiscussion(d: MoodleDiscussion): void {
    const open = this.openDiscussion() === d.id ? null : d.id;
    void this.router.navigate([], { queryParams: { diskussion: open }, queryParamsHandling: 'merge', replaceUrl: true });
  }

  private loadPosts(discussionId: number): void {
    if (Array.isArray(this.posts()[discussionId])) return;
    const a = this.data()!;
    this.posts.update((p) => ({ ...p, [discussionId]: 'loading' }));
    this.api.moodleDiscussion(a.courseId, a.module.cmid, discussionId).subscribe({
      next: (list) => this.posts.update((p) => ({ ...p, [discussionId]: list })),
      error: (e) => this.posts.update((p) => ({ ...p, [discussionId]: errorMessage(e) })),
    });
  }

  protected postsOf(id: number): MoodlePost[] | null {
    const p = this.posts()[id];
    return Array.isArray(p) ? p : null;
  }

  protected postState(id: number): string | null {
    const p = this.posts()[id];
    return typeof p === 'string' ? p : null;
  }

  protected host(url: string | null): string {
    try {
      return url ? new URL(url).host : '';
    } catch {
      return '';
    }
  }

  protected stamp(iso: string | null): string {
    return iso ? new Date(iso).toLocaleString('de-AT', { dateStyle: 'medium', timeStyle: 'short' }) : '';
  }

  protected stateLabel(state: string): string {
    return ({ OPEN: 'Offen', DRAFT: 'Entwurf', OVERDUE: 'Überfällig', SUBMITTED: 'Abgegeben', GRADED: 'Bewertet',
      CLOSED: 'Geschlossen', NOT_OPEN: 'Noch nicht offen' } as Record<string, string>)[state] ?? state;
  }

  protected stateClass(state: string): string {
    return state === 'GRADED' ? 'SUBMITTED' : state === 'DRAFT' ? 'OPEN' : state;
  }

  protected onAssignmentChanged(): void {
    this.moodleStore.loadAssignments();
    this.load(Number(this.id()), Number(this.cmid()));
  }

  protected isOwnPage(modName: string): boolean {
    return ['resource', 'folder', 'url', 'assign', 'page', 'forum'].includes(modName);
  }
}
