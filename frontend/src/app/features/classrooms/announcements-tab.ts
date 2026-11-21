import { HttpEventType } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, ElementRef, computed, effect, inject, input, signal, untracked, viewChild } from '@angular/core';
import { NgTemplateOutlet } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Api } from '../../core/api.service';
import { Announcement, Attachment, ClassroomDetail } from '../../core/api.types';
import { ClassroomStore } from '../../core/classroom-store.service';
import { fileSize, relativeTime } from '../../core/dates';
import { errorMessage } from '../../core/errors';
import { ConfirmService } from '../../shared/confirm.service';
import { FilePreview, PreviewTarget } from '../../shared/file-preview';
import { avatarColor, downloadFile, fileIcon, initials, linkify } from '../../shared/files';
import { Icon } from '../../shared/icon';

const MAX_ATTACHMENTS = 5;

@Component({
  selector: 'sh-announcements-tab',
  imports: [FormsModule, NgTemplateOutlet, Icon, FilePreview],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './announcements-tab.html',
  styleUrl: './announcements-tab.scss',
})
export class AnnouncementsTab {
  private readonly api = inject(Api);
  private readonly store = inject(ClassroomStore);
  private readonly confirm = inject(ConfirmService);

  readonly classroom = input.required<ClassroomDetail>();

  protected readonly pinned = signal<Announcement[]>([]);
  protected readonly items = signal<Announcement[]>([]);
  protected readonly nextBefore = signal<number | null>(null);
  protected readonly loaded = signal(false);
  protected readonly loadingMore = signal(false);
  protected readonly error = signal<string | null>(null);

  // Verfassen
  protected draft = '';
  protected readonly attachments = signal<File[]>([]);
  protected readonly posting = signal<number | null>(null); // Upload-Fortschritt in %
  protected readonly composeError = signal<string | null>(null);
  private readonly fileInput = viewChild<ElementRef<HTMLInputElement>>('fileInput');

  // Bearbeiten, Kommentare, Vorschau
  protected readonly editingId = signal<number | null>(null);
  protected editText = '';
  protected readonly commentDrafts = signal<Record<number, string>>({});
  protected readonly openComments = signal<Set<number>>(new Set());
  protected readonly preview = signal<PreviewTarget | null>(null);

  protected readonly rel = relativeTime;
  protected readonly size = fileSize;
  protected readonly icon = fileIcon;
  protected readonly initials = initials;
  protected readonly color = avatarColor;
  protected readonly linkify = linkify;

  protected readonly isEmpty = computed(() => this.loaded() && !this.pinned().length && !this.items().length);

  constructor() {
    effect(() => {
      const id = this.classroom().id;
      untracked(() => this.load(id));
    });
  }

  private load(id: number): void {
    this.api.announcements(id).subscribe({
      next: (page) => {
        this.pinned.set(page.pinned);
        this.items.set(page.items);
        this.nextBefore.set(page.nextBefore);
        this.loaded.set(true);
        // Als gelesen markieren – die "neu"-Markierung bleibt bis zum nächsten Laden sichtbar
        if (this.classroom().myRole !== 'ADMIN') {
          this.api.markSeen(id).subscribe(() => this.store.markRead(id));
        }
      },
      error: (e) => this.error.set(errorMessage(e)),
    });
  }

  protected reload(): void {
    this.load(this.classroom().id);
  }

  protected more(): void {
    const before = this.nextBefore();
    if (!before) return;
    this.loadingMore.set(true);
    this.api.announcements(this.classroom().id, before).subscribe({
      next: (page) => {
        this.items.update((list) => [...list, ...page.items]);
        this.nextBefore.set(page.nextBefore);
        this.loadingMore.set(false);
      },
      error: (e) => {
        this.loadingMore.set(false);
        this.error.set(errorMessage(e));
      },
    });
  }

  // ── Verfassen ─────────────────────────────────────────────

  protected pickFiles(): void {
    this.fileInput()?.nativeElement.click();
  }

  protected onFiles(list: FileList | null): void {
    if (!list) return;
    const next = [...this.attachments(), ...Array.from(list)];
    if (next.length > MAX_ATTACHMENTS) {
      this.composeError.set(`Höchstens ${MAX_ATTACHMENTS} Anhänge pro Ankündigung.`);
    }
    this.attachments.set(next.slice(0, MAX_ATTACHMENTS));
    const input = this.fileInput()?.nativeElement;
    if (input) input.value = '';
  }

  protected removeAttachment(i: number): void {
    this.attachments.update((l) => l.filter((_, idx) => idx !== i));
  }

  protected publish(): void {
    const text = this.draft.trim();
    if (!text) {
      this.composeError.set('Schreib zuerst etwas.');
      return;
    }
    this.composeError.set(null);
    this.posting.set(0);
    this.api.postAnnouncement(this.classroom().id, text, this.attachments()).subscribe({
      next: (ev) => {
        if (ev.type === HttpEventType.UploadProgress && ev.total) {
          this.posting.set(Math.round((ev.loaded / ev.total) * 100));
        } else if (ev.type === HttpEventType.Response) {
          this.posting.set(null);
          this.draft = '';
          this.attachments.set([]);
          this.reload();
        }
      },
      error: (e) => {
        this.posting.set(null);
        this.composeError.set(errorMessage(e));
      },
    });
  }

  // ── Aktionen an Beiträgen ─────────────────────────────────

  protected startEdit(a: Announcement): void {
    this.editingId.set(a.id);
    this.editText = a.body;
  }

  protected saveEdit(a: Announcement): void {
    const text = this.editText.trim();
    if (!text) return;
    this.api.editAnnouncement(a.id, text).subscribe({
      next: () => {
        this.editingId.set(null);
        this.patch(a.id, { body: text, editedAt: new Date().toISOString() });
      },
      error: (e) => this.error.set(errorMessage(e)),
    });
  }

  protected togglePin(a: Announcement): void {
    this.api.pinAnnouncement(a.id, !a.pinned).subscribe({ next: () => this.reload(), error: (e) => this.error.set(errorMessage(e)) });
  }

  protected async remove(a: Announcement): Promise<void> {
    const ok = await this.confirm.ask({
      title: 'Ankündigung löschen?',
      message: a.attachments.length
        ? 'Die Ankündigung, alle Kommentare und die Anhänge werden endgültig gelöscht.'
        : 'Die Ankündigung und alle Kommentare werden endgültig gelöscht.',
      confirmLabel: 'Löschen',
      danger: true,
    });
    if (!ok) return;
    this.api.deleteAnnouncement(a.id).subscribe({
      next: () => {
        this.pinned.update((l) => l.filter((x) => x.id !== a.id));
        this.items.update((l) => l.filter((x) => x.id !== a.id));
      },
      error: (e) => this.error.set(errorMessage(e)),
    });
  }

  // ── Kommentare ────────────────────────────────────────────

  protected commentsOpen(a: Announcement): boolean {
    return a.comments.length <= 2 || this.openComments().has(a.id);
  }

  protected showAllComments(a: Announcement): void {
    this.openComments.update((s) => new Set(s).add(a.id));
  }

  protected setCommentDraft(id: number, value: string): void {
    this.commentDrafts.update((d) => ({ ...d, [id]: value }));
  }

  protected sendComment(a: Announcement): void {
    const text = (this.commentDrafts()[a.id] ?? '').trim();
    if (!text) return;
    this.api.comment(a.id, text).subscribe({
      next: () => {
        this.setCommentDraft(a.id, '');
        this.showAllComments(a);
        this.refreshOne(a.id);
      },
      error: (e) => this.error.set(errorMessage(e)),
    });
  }

  protected async removeComment(a: Announcement, commentId: number): Promise<void> {
    const ok = await this.confirm.ask({ title: 'Kommentar löschen?', confirmLabel: 'Löschen', danger: true });
    if (!ok) return;
    this.api.deleteComment(commentId).subscribe({
      next: () => this.patch(a.id, { comments: a.comments.filter((c) => c.id !== commentId) }),
      error: (e) => this.error.set(errorMessage(e)),
    });
  }

  // ── Anhänge ───────────────────────────────────────────────

  protected open(att: Attachment): void {
    if (att.previewable) {
      this.preview.set(att);
    } else {
      this.api.fileBlob(att.id).subscribe({
        next: (b) => downloadFile(b, att.name),
        error: (e) => this.error.set(errorMessage(e)),
      });
    }
  }

  // ── Hilfen ────────────────────────────────────────────────

  private patch(id: number, changes: Partial<Announcement>): void {
    const apply = (l: Announcement[]) => l.map((x) => (x.id === id ? { ...x, ...changes } : x));
    this.pinned.update(apply);
    this.items.update(apply);
  }

  /** Lädt die erste Seite neu und übernimmt nur den einen Beitrag (z. B. nach einem Kommentar). */
  private refreshOne(id: number): void {
    this.api.announcements(this.classroom().id).subscribe((page) => {
      const fresh = [...page.pinned, ...page.items].find((x) => x.id === id);
      if (fresh) this.patch(id, { comments: fresh.comments });
    });
  }
}
