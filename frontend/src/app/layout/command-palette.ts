import {
  ChangeDetectionStrategy, Component, DestroyRef, ElementRef, computed, effect, inject, output, signal, viewChild,
} from '@angular/core';
import { Router } from '@angular/router';
import { Subject, debounceTime, distinctUntilChanged, switchMap, of, catchError } from 'rxjs';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Api } from '../core/api.service';
import { SearchHit } from '../core/api.types';
import { AuthService } from '../core/auth.service';
import { ClassroomStore } from '../core/classroom-store.service';
import { ChatStore } from '../core/chat-store.service';
import { ThemeService } from '../core/theme.service';
import { fmt } from '../core/dates';
import { Icon } from '../shared/icon';

interface Entry {
  id: string;
  group: string;
  icon: string;
  title: string;
  detail?: string;
  color?: string | null;
  run: () => void;
}

const TYPE_LABEL: Record<SearchHit['type'], string> = {
  SUBJECT: 'Fächer',
  TEACHER: 'Lehrkräfte',
  ROOM: 'Räume',
};
const TYPE_ICON: Record<SearchHit['type'], string> = { SUBJECT: 'book', TEACHER: 'teacher', ROOM: 'pin' };

@Component({
  selector: 'sh-command-palette',
  imports: [Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './command-palette.html',
  styleUrl: './command-palette.scss',
})
export class CommandPalette {
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  private readonly auth = inject(AuthService);
  private readonly theme = inject(ThemeService);
  private readonly classrooms = inject(ClassroomStore);
  private readonly chatStore = inject(ChatStore);

  readonly closed = output<void>();

  protected readonly query = signal('');
  protected readonly hits = signal<SearchHit[]>([]);
  protected readonly loading = signal(false);
  protected readonly active = signal(0);
  private readonly input = viewChild.required<ElementRef<HTMLInputElement>>('input');
  private readonly list = viewChild<ElementRef<HTMLElement>>('list');
  private readonly query$ = new Subject<string>();
  private readonly previousFocus = document.activeElement as HTMLElement | null;

  private readonly commands = computed<Entry[]>(() => {
    const go = (path: string) => () => this.navigate([path]);
    const list: Entry[] = [
      { id: 'p-heute', group: 'Seiten', icon: 'today', title: 'Heute', detail: 'Dein Tag auf einen Blick', run: go('/heute') },
      { id: 'p-plan', group: 'Seiten', icon: 'timetable', title: 'Stundenplan', detail: 'Wochen- und Tagesansicht', run: go('/stundenplan') },
      { id: 'p-kalender', group: 'Seiten', icon: 'calendar', title: 'Kalender', detail: 'Schularbeiten, Tests, Abgaben, Termine', run: go('/kalender') },
      { id: 'a-termin', group: 'Aktionen', icon: 'plus', title: 'Termin eintragen', detail: 'Prüfung, Abgabe oder privater Termin', run: () => this.navigate(['/kalender'], { neu: '1' }) },
      ...(this.auth.isAdmin() ? [] : [{ id: 'p-abgaben', group: 'Seiten', icon: 'upload', title: 'Abgaben', detail: 'Moodle-Aufgaben und Fristen', run: go('/abgaben') }]),
      ...(this.auth.user()?.role === 'SCHUELER'
        ? [{ id: 'p-abw', group: 'Seiten', icon: 'clipboard', title: 'Abwesenheiten', detail: 'Fehlzeiten und Entschuldigungen', run: go('/abwesenheiten') }]
        : []),
      { id: 'p-kurse', group: 'Seiten', icon: 'courses', title: 'Kurse', detail: 'Unterlagen, Aufgaben und Abgaben', run: go('/kurse') },
      { id: 'p-klassen', group: 'Seiten', icon: 'users', title: 'Klassen', detail: 'Ankündigungen, Dateien, Mitglieder', run: go('/klassen') },
      ...(this.auth.isAdmin() ? [] : [{ id: 'p-chats', group: 'Seiten', icon: 'message', title: 'Chats', detail: 'Klassenchat und Einzelchats', run: go('/chats') }]),
      ...(this.auth.isAdmin() ? [] : [
        { id: 'p-noten', group: 'Seiten', icon: 'star', title: this.auth.user()?.role === 'SCHUELER' ? 'Meine Noten' : 'Notenbuch', detail: 'Noten, Schnitt und Notenrechner', run: go('/noten') },
        { id: 'p-raeume', group: 'Seiten', icon: 'pin', title: 'Freie Räume', detail: 'Welcher Raum ist gerade frei?', run: go('/raeume') },
      ]),
      ...(this.auth.user()?.role === 'SCHUELER'
        ? [{ id: 'p-hue', group: 'Seiten', icon: 'note', title: 'Hausübungen', detail: 'Notieren und abhaken', run: go('/hausuebungen') }]
        : []),
      { id: 'p-settings', group: 'Seiten', icon: 'settings', title: 'Einstellungen', detail: 'Darstellung, Fachfarben, Konto', run: go('/einstellungen') },
      {
        id: 'a-theme', group: 'Aktionen', icon: this.theme.isDark() ? 'sun' : 'moon',
        title: this.theme.isDark() ? 'Helles Design verwenden' : 'Dunkles Design verwenden',
        run: () => { this.theme.toggle(); this.close(); },
      },
      { id: 'a-logout', group: 'Aktionen', icon: 'logout', title: 'Abmelden', run: () => { this.close(); this.auth.logout(); } },
    ];
    for (const c of this.classrooms.list() ?? []) {
      const open = (tab?: string) => () => this.navigate(['/klassen', String(c.id)], tab ? { tab } : {});
      list.push(
        { id: `k-${c.id}`, group: 'Klassen', icon: 'users', title: c.name, detail: c.longName ?? 'Klassenraum', run: open() },
        { id: `k-${c.id}-d`, group: 'Klassen', icon: 'folder', title: `${c.name}: Dateien`, run: open('dateien') },
      );
    }
    for (const c of this.chatStore.list() ?? []) {
      list.push({
        id: `c-${c.id}-d`, // nur bei Suche zeigen
        group: 'Chats',
        icon: 'message',
        title: c.type === 'GROUP' ? `${c.title}: Klassenchat` : `Chat mit ${c.title}`,
        detail: c.lastMessage?.preview,
        run: () => this.navigate(['/chats', String(c.id)]),
      });
    }
    if (this.auth.isAdmin()) {
      list.splice(3, 0, { id: 'p-admin', group: 'Seiten', icon: 'shield', title: 'System', detail: 'Status und Untis-Verbindung', run: go('/admin') });
    }
    return list;
  });

  protected readonly entries = computed<Entry[]>(() => {
    const q = this.query().trim().toLowerCase();
    const commands = q
      ? this.commands().filter((c) => c.title.toLowerCase().includes(q) || c.detail?.toLowerCase().includes(q))
      : this.commands().filter((c) => !c.id.endsWith('-d')); // Datei-Einträge nur bei Suche
    const hits: Entry[] = this.hits().map((h) => ({
      id: `${h.type}-${h.code}`,
      group: TYPE_LABEL[h.type],
      icon: TYPE_ICON[h.type],
      title: h.title,
      detail: h.nextDate
        ? `${h.subtitle !== h.title ? h.subtitle + ', ' : ''}nächste Stunde ${fmt.weekdayShort(h.nextDate)} ${fmt.dayMonthShort(h.nextDate)}, ${h.nextTime}`
        : h.subtitle,
      color: h.color,
      run: () => this.navigate(['/stundenplan'], h.nextDate ? { datum: h.nextDate, stunde: h.nextLessonKey } : {}),
    }));
    return [...hits, ...commands];
  });

  protected readonly groups = computed(() => {
    const out: { name: string; items: { entry: Entry; index: number }[] }[] = [];
    this.entries().forEach((entry, index) => {
      let g = out.find((x) => x.name === entry.group);
      if (!g) out.push((g = { name: entry.group, items: [] }));
      g.items.push({ entry, index });
    });
    return out;
  });

  constructor() {
    this.query$
      .pipe(
        debounceTime(180),
        distinctUntilChanged(),
        switchMap((q) => {
          if (q.trim().length < 1) return of([] as SearchHit[]);
          this.loading.set(true);
          return this.api.search(q).pipe(catchError(() => of([] as SearchHit[])));
        }),
        takeUntilDestroyed(inject(DestroyRef)),
      )
      .subscribe((hits) => {
        this.hits.set(hits);
        this.loading.set(false);
        this.active.set(0);
      });

    effect(() => this.input().nativeElement.focus());
    inject(DestroyRef).onDestroy(() => this.previousFocus?.focus?.());
  }

  protected onInput(value: string): void {
    this.query.set(value);
    this.active.set(0);
    this.query$.next(value);
  }

  protected onKey(e: KeyboardEvent): void {
    const count = this.entries().length;
    if (e.key === 'ArrowDown') {
      e.preventDefault();
      this.move(count ? (this.active() + 1) % count : 0);
    } else if (e.key === 'ArrowUp') {
      e.preventDefault();
      this.move(count ? (this.active() - 1 + count) % count : 0);
    } else if (e.key === 'Enter') {
      e.preventDefault();
      this.entries()[this.active()]?.run();
    } else if (e.key === 'Escape') {
      e.preventDefault();
      this.close();
    } else if (e.key === 'Tab') {
      e.preventDefault(); // Fokus bleibt im Dialog
    }
  }

  protected close(): void {
    this.closed.emit();
  }

  private move(i: number): void {
    this.active.set(i);
    queueMicrotask(() =>
      this.list()?.nativeElement.querySelector(`[data-index="${i}"]`)?.scrollIntoView({ block: 'nearest' }),
    );
  }

  private navigate(commands: string[], queryParams: Record<string, string | null> = {}): void {
    this.close();
    void this.router.navigate(commands, { queryParams });
  }
}
