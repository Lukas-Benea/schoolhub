import { ChangeDetectionStrategy, Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { Api } from '../../core/api.service';
import { ClassroomDetail } from '../../core/api.types';
import { ChatStore } from '../../core/chat-store.service';
import { errorMessage } from '../../core/errors';
import { Icon } from '../../shared/icon';
import { AnnouncementsTab } from './announcements-tab';
import { FilesTab } from './files-tab';
import { MembersTab } from './members-tab';

type Tab = 'ankuendigungen' | 'dateien' | 'mitglieder';

@Component({
  selector: 'sh-classroom',
  imports: [RouterLink, Icon, AnnouncementsTab, FilesTab, MembersTab],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './classroom.html',
  styleUrl: './classroom.scss',
})
export class ClassroomPage {
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  private readonly chats = inject(ChatStore);

  /** Route-Parameter und Query-Parameter. */
  readonly id = input.required<string>();
  readonly tab = input<string>();
  readonly ordner = input<string>();

  protected readonly classroom = signal<ClassroomDetail | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly classroomId = computed(() => Number(this.id()));
  protected readonly groupChat = computed(() => this.chats.byClassroom(this.classroomId()));
  protected readonly activeTab = computed<Tab>(() => {
    const t = this.tab();
    return t === 'dateien' || t === 'mitglieder' ? t : 'ankuendigungen';
  });

  protected readonly tabs: { key: Tab; label: string; icon: string }[] = [
    { key: 'ankuendigungen', label: 'Ankündigungen', icon: 'message' },
    { key: 'dateien', label: 'Dateien', icon: 'folder' },
    { key: 'mitglieder', label: 'Mitglieder', icon: 'users' },
  ];

  constructor() {
    effect(() => {
      const id = this.classroomId();
      untracked(() => this.load(id));
    });
  }

  protected select(t: Tab): void {
    void this.router.navigate([], {
      queryParams: { tab: t === 'ankuendigungen' ? null : t, ordner: null },
      queryParamsHandling: 'merge',
    });
  }

  protected reload(): void {
    this.load(this.classroomId());
  }

  private load(id: number): void {
    this.classroom.set(null);
    this.error.set(null);
    this.api.classroom(id).subscribe({
      next: (c) => this.classroom.set(c),
      error: (e) => this.error.set(errorMessage(e)),
    });
  }
}
