import { ChangeDetectionStrategy, Component, DestroyRef, computed, effect, inject } from '@angular/core';
import { NavigationEnd, Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { filter } from 'rxjs';
import { AuthService } from '../core/auth.service';
import { ClassroomStore } from '../core/classroom-store.service';
import { ChatStore } from '../core/chat-store.service';
import { AbsenceStore } from '../core/absence-store.service';
import { MoodleStore } from '../core/moodle-store.service';
import { PwaService } from '../core/pwa.service';
import { PushNotifications } from '../core/push.service';
import { RealtimeService } from '../core/realtime.service';
import { Title } from '@angular/platform-browser';
import { ConfirmDialog } from '../shared/confirm-dialog';
import { PaletteService } from '../core/palette.service';
import { ThemeService } from '../core/theme.service';
import { Icon } from '../shared/icon';
import { CommandPalette } from './command-palette';

interface NavItem {
  path: string;
  label: string;
  icon: string;
  badge?: number;
  /** Überschrift vor diesem Eintrag in der Seitenleiste. */
  section?: string;
}

@Component({
  selector: 'sh-shell',
  imports: [RouterOutlet, RouterLink, RouterLinkActive, Icon, CommandPalette, ConfirmDialog],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: {
    '(document:keydown)': 'onKey($event)',
  },
  templateUrl: './shell.html',
  styleUrl: './shell.scss',
})
export class Shell {
  protected readonly auth = inject(AuthService);
  protected readonly palette = inject(PaletteService);
  protected readonly theme = inject(ThemeService);
  protected readonly classrooms = inject(ClassroomStore);
  protected readonly chats = inject(ChatStore);
  protected readonly absences = inject(AbsenceStore);
  protected readonly moodle = inject(MoodleStore);
  protected readonly pwa = inject(PwaService);
  private readonly push = inject(PushNotifications);
  private readonly realtime = inject(RealtimeService);
  private readonly title = inject(Title);

  protected readonly isMac = typeof navigator !== 'undefined' && /Mac|iPhone|iPad/.test(navigator.platform);

  protected readonly nav = computed<NavItem[]>(() => {
    const items: NavItem[] = [
      { path: '/heute', label: 'Heute', icon: 'today' },
      { path: '/stundenplan', label: 'Stundenplan', icon: 'timetable' },
      { path: '/kalender', label: 'Kalender', icon: 'calendar' },
      { path: '/klassen', label: 'Klassen', icon: 'users', section: 'Unterricht', badge: this.classrooms.unread() },
      { path: '/kurse', label: 'Kurse', icon: 'courses' },
    ];
    if (!this.auth.isAdmin()) items.push({ path: '/chats', label: 'Chats', icon: 'message', badge: this.chats.unread() });
    if (!this.auth.isAdmin()) items.push({ path: '/abgaben', label: 'Abgaben', icon: 'upload', badge: this.moodle.urgent() });
    if (this.auth.user()?.role === 'SCHUELER') {
      items.push({ path: '/abwesenheiten', label: 'Abwesenheiten', icon: 'clipboard', badge: this.absences.open().length });
    }
    if (!this.auth.isAdmin()) {
      const student = this.auth.user()?.role === 'SCHUELER';
      items.push(
        { path: '/noten', label: student ? 'Meine Noten' : 'Notenbuch', icon: 'star', section: 'Werkzeuge' },
        ...(student ? [{ path: '/hausuebungen', label: 'Hausübungen', icon: 'note' }] : []),
        { path: '/raeume', label: 'Freie Räume', icon: 'pin' },
      );
    }
    if (this.auth.isAdmin()) items.push({ path: '/admin', label: 'System', icon: 'shield' });
    return items;
  });

  /** Untere Leiste am Handy: höchstens fünf Einträge, der Rest steckt unter "Mehr". */
  protected readonly mobileNav = computed<NavItem[]>(() => {
    const admin = this.auth.isAdmin();
    return [
      { path: '/heute', label: 'Heute', icon: 'today' },
      { path: '/stundenplan', label: 'Plan', icon: 'timetable' },
      { path: '/kalender', label: 'Kalender', icon: 'calendar' },
      admin
        ? { path: '/klassen', label: 'Klassen', icon: 'users', badge: this.classrooms.unread() }
        : { path: '/chats', label: 'Chats', icon: 'message', badge: this.chats.unread() },
      { path: '/mehr', label: 'Mehr', icon: 'more', badge: admin ? 0 : this.classrooms.unread() + this.absences.open().length + this.moodle.urgent() },
    ];
  });

  protected readonly initials = computed(() => {
    const name = this.auth.user()?.displayName ?? '';
    return name.split(/\s+/).filter(Boolean).slice(0, 2).map((p) => p[0].toUpperCase()).join('') || '?';
  });

  protected readonly roleLabel = computed(() => {
    const u = this.auth.user();
    if (!u) return '';
    if (u.role === 'ADMIN') return 'Administrator';
    if (u.role === 'LEHRER') return 'Lehrkraft';
    return u.klasse ? `Klasse ${u.klasse}` : 'Schüler:in';
  });

  constructor() {
    this.auth.refreshUser();
    this.classrooms.refresh();
    this.absences.refresh();
    this.moodle.refresh();
    this.push.refresh();
    if (!this.auth.isAdmin()) {
      this.chats.refresh();
      this.realtime.start();
    }
    // Ungelesene Chats im Tab-Titel: "(3) Chats – SchoolHub" – auch nach jedem Seitenwechsel
    effect(() => this.applyTitle(this.chats.unread()));
    inject(Router)
      .events.pipe(filter((e) => e instanceof NavigationEnd), takeUntilDestroyed())
      .subscribe(() => setTimeout(() => this.applyTitle(this.chats.unread())));
    // Ungelesen-Zähler alle 2 Minuten aktualisieren (Echtzeit kommt mit den Chats in Stufe 3)
    const timer = setInterval(() => {
      this.classrooms.refresh();
      this.absences.refresh();
    }, 120_000);
    inject(DestroyRef).onDestroy(() => clearInterval(timer));
  }

  private applyTitle(n: number): void {
    const base = this.title.getTitle().replace(/^\(\d+\) /, '');
    this.title.setTitle(n ? `(${n}) ${base}` : base);
  }

  protected onKey(e: KeyboardEvent): void {
    if ((e.metaKey || e.ctrlKey) && e.key.toLowerCase() === 'k') {
      e.preventDefault();
      this.palette.toggle();
    }
  }
}
