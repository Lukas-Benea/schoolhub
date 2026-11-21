import { HttpEventType } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, ElementRef, effect, inject, input, output, signal, untracked, viewChild } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { Api } from '../../core/api.service';
import { ClassroomDetail, FileEntry, FileListing, FolderEntry } from '../../core/api.types';
import { fileSize, relativeTime } from '../../core/dates';
import { errorMessage } from '../../core/errors';
import { ConfirmService } from '../../shared/confirm.service';
import { FilePreview, PreviewTarget } from '../../shared/file-preview';
import { downloadFile, fileIcon } from '../../shared/files';
import { Icon } from '../../shared/icon';

interface UploadState {
  name: string;
  progress: number;
  error?: string;
}

@Component({
  selector: 'sh-files-tab',
  imports: [FormsModule, Icon, FilePreview],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './files-tab.html',
  styleUrl: './files-tab.scss',
})
export class FilesTab {
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  private readonly confirm = inject(ConfirmService);

  readonly classroom = input.required<ClassroomDetail>();
  /** Query-Parameter ?ordner=<id|anhaenge> */
  readonly folder = input<string | null>(null);
  readonly changed = output<void>();

  protected readonly listing = signal<FileListing | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly uploads = signal<UploadState[]>([]);
  protected readonly dragging = signal(false);
  protected readonly newFolderOpen = signal(false);
  protected newFolderName = '';
  protected readonly preview = signal<PreviewTarget | null>(null);
  private readonly fileInput = viewChild<ElementRef<HTMLInputElement>>('fileInput');

  protected readonly size = fileSize;
  protected readonly rel = relativeTime;
  protected readonly icon = fileIcon;

  constructor() {
    effect(() => {
      const id = this.classroom().id;
      const f = this.folder();
      untracked(() => this.load(id, f));
    });
  }

  private apiFolder(f: string | null): string | null {
    return f === 'anhaenge' ? 'attachments' : f;
  }

  private load(id: number, folder: string | null): void {
    this.error.set(null);
    this.api.files(id, this.apiFolder(folder)).subscribe({
      next: (l) => this.listing.set(l),
      error: (e) => this.error.set(errorMessage(e)),
    });
  }

  private reload(): void {
    this.load(this.classroom().id, this.folder());
  }

  protected go(folder: number | string | null): void {
    void this.router.navigate([], { queryParams: { ordner: folder }, queryParamsHandling: 'merge' });
  }

  // ── Upload ────────────────────────────────────────────────

  protected pick(): void {
    this.fileInput()?.nativeElement.click();
  }

  protected onPicked(list: FileList | null): void {
    if (list) this.upload(Array.from(list));
    const input = this.fileInput()?.nativeElement;
    if (input) input.value = '';
  }

  protected onDrop(e: DragEvent): void {
    e.preventDefault();
    this.dragging.set(false);
    if (!this.listing()?.canUpload) return;
    const files = Array.from(e.dataTransfer?.files ?? []);
    if (files.length) this.upload(files);
  }

  protected onDragOver(e: DragEvent): void {
    if (!this.listing()?.canUpload) return;
    e.preventDefault();
    this.dragging.set(true);
  }

  private upload(files: File[]): void {
    const l = this.listing();
    if (!l) return;
    for (const file of files) {
      if (file.size > l.maxBytes) {
        this.uploads.update((u) => [...u, { name: file.name, progress: 0, error: `größer als ${fileSize(l.maxBytes)}` }]);
        continue;
      }
      const state: UploadState = { name: file.name, progress: 0 };
      this.uploads.update((u) => [...u, state]);
      this.api.uploadFile(this.classroom().id, file, l.folderId).subscribe({
        next: (ev) => {
          if (ev.type === HttpEventType.UploadProgress && ev.total) {
            this.updateUpload(state, { progress: Math.round((ev.loaded / ev.total) * 100) });
          } else if (ev.type === HttpEventType.Response) {
            this.uploads.update((u) => u.filter((x) => x !== state));
            this.reload();
            this.changed.emit();
          }
        },
        error: (e) => this.updateUpload(state, { error: errorMessage(e) }),
      });
    }
  }

  private updateUpload(state: UploadState, patch: Partial<UploadState>): void {
    Object.assign(state, patch);
    this.uploads.update((u) => [...u]);
  }

  protected dismissUpload(u: UploadState): void {
    this.uploads.update((list) => list.filter((x) => x !== u));
  }

  // ── Ordner ────────────────────────────────────────────────

  protected createFolder(): void {
    const name = this.newFolderName.trim();
    if (!name) return;
    this.api.createFolder(this.classroom().id, name, this.listing()?.folderId ?? null).subscribe({
      next: () => {
        this.newFolderName = '';
        this.newFolderOpen.set(false);
        this.reload();
      },
      error: (e) => this.error.set(errorMessage(e)),
    });
  }

  protected async deleteFolder(f: FolderEntry): Promise<void> {
    const ok = await this.confirm.ask({ title: `Ordner „${f.name}“ löschen?`, confirmLabel: 'Löschen', danger: true });
    if (!ok) return;
    this.api.deleteFolder(f.id).subscribe({ next: () => this.reload(), error: (e) => this.error.set(errorMessage(e)) });
  }

  // ── Dateien ───────────────────────────────────────────────

  protected open(f: FileEntry): void {
    if (f.previewable) this.preview.set(f);
    else this.download(f);
  }

  protected download(f: FileEntry): void {
    this.api.fileBlob(f.id).subscribe({
      next: (b) => downloadFile(b, f.name),
      error: (e) => this.error.set(errorMessage(e)),
    });
  }

  protected async deleteFile(f: FileEntry): Promise<void> {
    const ok = await this.confirm.ask({
      title: `„${f.name}“ löschen?`,
      message: f.announcementId ? 'Die Datei verschwindet auch aus der Ankündigung.' : undefined,
      confirmLabel: 'Löschen',
      danger: true,
    });
    if (!ok) return;
    this.api.deleteFile(f.id).subscribe({
      next: () => {
        this.reload();
        this.changed.emit();
      },
      error: (e) => this.error.set(errorMessage(e)),
    });
  }
}
