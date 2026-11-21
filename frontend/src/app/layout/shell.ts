import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { AuthService } from '../core/auth.service';
import { PaletteService } from '../core/palette.service';
import { ThemeService } from '../core/theme.service';
import { Icon } from '../shared/icon';
import { CommandPalette } from './command-palette';

interface NavItem {
  path: string;
  label: string;
  icon: string;
}

@Component({
  selector: 'sh-shell',
  imports: [RouterOutlet, RouterLink, RouterLinkActive, Icon, CommandPalette],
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

  protected readonly isMac = typeof navigator !== 'undefined' && /Mac|iPhone|iPad/.test(navigator.platform);

  protected readonly nav = computed<NavItem[]>(() => {
    const items: NavItem[] = [
      { path: '/heute', label: 'Heute', icon: 'today' },
      { path: '/stundenplan', label: 'Stundenplan', icon: 'timetable' },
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
  }

  protected onKey(e: KeyboardEvent): void {
    if ((e.metaKey || e.ctrlKey) && e.key.toLowerCase() === 'k') {
      e.preventDefault();
      this.palette.toggle();
    }
  }
}
