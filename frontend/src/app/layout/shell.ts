import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { AuthService } from '../core/auth.service';
import { ClassroomStore } from '../core/classroom-store.service';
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

  protected readonly isMac = typeof navigator !== 'undefined' && /Mac|iPhone|iPad/.test(navigator.platform);

  protected readonly nav = computed<NavItem[]>(() => {
    const items: NavItem[] = [
      { path: '/heute', label: 'Heute', icon: 'today' },
      { path: '/stundenplan', label: 'Stundenplan', icon: 'timetable' },
      { path: '/klassen', label: 'Klassen', icon: 'users', badge: this.classrooms.unread() },
    ];
    if (this.auth.isAdmin()) items.push({ path: '/admin', label: 'System', icon: 'shield' });
    return items;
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
    // Ungelesen-Zähler alle 2 Minuten aktualisieren (Echtzeit kommt mit den Chats in Stufe 3)
    const timer = setInterval(() => this.classrooms.refresh(), 120_000);
    inject(DestroyRef).onDestroy(() => clearInterval(timer));
  }

  protected onKey(e: KeyboardEvent): void {
    if ((e.metaKey || e.ctrlKey) && e.key.toLowerCase() === 'k') {
      e.preventDefault();
      this.palette.toggle();
    }
  }
}
