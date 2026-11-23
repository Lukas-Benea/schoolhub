import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { AuthService } from '../../core/auth.service';
import { ClassroomStore } from '../../core/classroom-store.service';
import { PaletteService } from '../../core/palette.service';
import { AbsenceStore } from '../../core/absence-store.service';
import { MoodleStore } from '../../core/moodle-store.service';
import { Icon } from '../../shared/icon';

/** "Mehr" am Handy: alles, was nicht in die untere Leiste passt. */
@Component({
  selector: 'sh-more',
  imports: [RouterLink, Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h1>Mehr</h1>
    <nav>
      @if (!auth.isAdmin()) {
        <a routerLink="/klassen"><sh-icon name="users" /> <span>Klassen</span>
          @if (classrooms.unread()) { <em>{{ classrooms.unread() }} neu</em> }
          <sh-icon name="right" [size]="18" /></a>
      }
      <a routerLink="/kurse"><sh-icon name="courses" /> <span>Kurse</span><sh-icon name="right" [size]="18" /></a>
      @if (!auth.isAdmin()) {
        <a routerLink="/abgaben"><sh-icon name="upload" /> <span>Abgaben</span>
          @if (moodle.urgent()) { <em class="warn">{{ moodle.urgent() }} bald fällig</em> }
          <sh-icon name="right" [size]="18" /></a>
      }
      @if (auth.user()?.role === 'SCHUELER') {
        <a routerLink="/abwesenheiten"><sh-icon name="clipboard" /> <span>Abwesenheiten</span>
          @if (absences.open().length) { <em class="warn">{{ absences.open().length }} offen</em> }
          <sh-icon name="right" [size]="18" /></a>
      }
      @if (!auth.isAdmin()) {
        <a routerLink="/noten"><sh-icon name="star" /> <span>{{ auth.user()?.role === 'SCHUELER' ? 'Meine Noten' : 'Notenbuch' }}</span><sh-icon name="right" [size]="18" /></a>
      }
      @if (auth.user()?.role === 'SCHUELER') {
        <a routerLink="/hausuebungen"><sh-icon name="note" /> <span>Hausübungen</span><sh-icon name="right" [size]="18" /></a>
      }
      @if (!auth.isAdmin()) {
        <a routerLink="/raeume"><sh-icon name="pin" /> <span>Freie Räume</span><sh-icon name="right" [size]="18" /></a>
      }
      <button type="button" (click)="palette.show()"><sh-icon name="search" /> <span>Suche</span><sh-icon name="right" [size]="18" /></button>
      <a routerLink="/einstellungen"><sh-icon name="settings" /> <span>Einstellungen</span><sh-icon name="right" [size]="18" /></a>
      @if (auth.isAdmin()) {
        <a routerLink="/admin"><sh-icon name="shield" /> <span>System</span><sh-icon name="right" [size]="18" /></a>
      }
      <button type="button" class="logout" (click)="auth.logout()"><sh-icon name="logout" /> <span>Abmelden</span></button>
    </nav>
  `,
  styles: `
    :host { display: block; max-width: 560px; }
    h1 { margin-bottom: 1.25rem; font-size: var(--t-3xl); font-weight: 800; letter-spacing: -0.04em; }
    nav { display: grid; border: 1px solid var(--line); border-radius: var(--r-lg); background: var(--surface); overflow: hidden; }
    a, button { display: flex; align-items: center; gap: 0.875rem; min-height: 56px; padding: 0 1rem; border: 0;
      border-bottom: 1px solid var(--line); background: none; color: var(--ink); text-decoration: none; font-weight: 600;
      font-size: var(--t-md); text-align: left; cursor: pointer; }
    a:last-child, button:last-child { border-bottom: 0; }
    span { flex: 1; }
    sh-icon:first-child { color: var(--ink-2); }
    sh-icon:last-child { color: var(--ink-3); }
    em.warn { background: var(--sub); }
    em { padding: 0.1rem 0.5rem; border-radius: 999px; background: var(--accent); color: var(--accent-ink);
      font-style: normal; font-size: var(--t-xs); font-weight: 700; }
    .logout { color: var(--cancel); }
    .logout sh-icon { color: var(--cancel); }
  `,
})
export class MorePage {
  protected readonly auth = inject(AuthService);
  protected readonly classrooms = inject(ClassroomStore);
  protected readonly palette = inject(PaletteService);
  protected readonly absences = inject(AbsenceStore);
  protected readonly moodle = inject(MoodleStore);
}
