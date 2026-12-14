import { ChangeDetectionStrategy, Component, effect, inject } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { AuthService } from '../../core/auth.service';
import { ClassroomStore } from '../../core/classroom-store.service';
import { relativeTime } from '../../core/dates';
import { Icon } from '../../shared/icon';

@Component({
  selector: 'sh-classrooms',
  imports: [RouterLink, Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <header class="head">
      <h1>Klassen</h1>
      <p>
        @if (auth.user()?.role === 'LEHRER') {
          Alle Klassen, in denen du laut Stundenplan unterrichtest.
        } @else if (auth.isAdmin()) {
          Alle Klassenräume der Schule.
        } @else {
          Dein Klassenraum mit Ankündigungen und Unterlagen.
        }
      </p>
    </header>

    @if (store.error()) {
      <p class="alert" role="alert">{{ store.error() }} <button class="btn small" (click)="store.refresh()">Erneut laden</button></p>
    }
    @if (store.list(); as list) {
      @if (list.length) {
        <ul class="grid">
          @for (c of list; track c.id) {
            <li>
              <a class="card" [routerLink]="['/klassen', c.id]">
                <span class="name">{{ c.name }}</span>
                @if (c.unreadCount) {
                  <span class="badge" [attr.aria-label]="c.unreadCount + ' neue Ankündigungen'">{{ c.unreadCount }} neu</span>
                }
                <span class="long">{{ c.longName ?? 'Klassenraum' }}</span>
                <span class="meta">
                  <span><sh-icon name="users" [size]="16" /> {{ c.memberCount - c.teacherCount }} Schüler:innen, {{ c.teacherCount }} Lehrkräfte</span>
                  @if (c.headTeacher) { <span><sh-icon name="star" [size]="16" /> {{ c.headTeacher }}</span> }
                </span>
                @if (c.latest; as l) {
                  <span class="latest">
                    <small>{{ l.authorName }}, {{ rel(l.createdAt) }}</small>
                    {{ l.excerpt }}
                  </span>
                } @else {
                  <span class="latest empty">Noch keine Ankündigungen.</span>
                }
              </a>
            </li>
          }
        </ul>
      } @else {
        <section class="empty-state">
          <sh-icon name="users" [size]="32" />
          <h2>Noch kein Klassenraum</h2>
          <p>
            Klassenräume entstehen automatisch aus deiner Untis-Klasse. Melde dich ab und wieder an,
            damit SchoolHub deine Klasse übernimmt.
          </p>
        </section>
      }
    } @else if (!store.error()) {
      <div class="grid"><div class="skeleton" style="height: 220px"></div><div class="skeleton" style="height: 220px"></div></div>
    }
  `,
  styleUrl: './classrooms.scss',
})
export class ClassroomsPage {
  protected readonly store = inject(ClassroomStore);
  protected readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  protected readonly rel = relativeTime;
  private redirected = false;

  constructor() {
    this.store.refresh();
    // Schüler:innen mit genau einer Klasse landen direkt in ihrem Klassenraum
    effect(() => {
      const list = this.store.list();
      if (!this.redirected && list?.length === 1 && this.auth.user()?.role === 'SCHUELER') {
        this.redirected = true;
        void this.router.navigate(['/klassen', list[0].id], { replaceUrl: true });
      }
    });
  }
}
