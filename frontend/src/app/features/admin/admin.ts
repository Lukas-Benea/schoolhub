import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { Api } from '../../core/api.service';
import { AdminStatus } from '../../core/api.types';
import { errorMessage } from '../../core/errors';

@Component({
  selector: 'sh-admin',
  imports: [DatePipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h1>System</h1>
    @if (error()) {
      <p class="alert" role="alert">{{ error() }}</p>
    }
    @if (status(); as s) {
      <dl class="facts">
        <div>
          <dt>Untis-Modus</dt>
          <dd>
            <strong>{{ s.untisMode === 'mock' ? 'Demo-Daten (Mock)' : 'WebUntis' }}</strong>
            <span>Umschalten über UNTIS_MODE in der .env</span>
          </dd>
        </div>
        <div>
          <dt>Server und Schule</dt>
          <dd><strong>{{ s.untisServer }}</strong><span>{{ s.untisSchool }}</span></dd>
        </div>
        <div>
          <dt>Abfrage-Intervall</dt>
          <dd><strong>höchstens alle {{ s.cacheMinutes }} Minuten</strong><span>pro Benutzer und Woche</span></dd>
        </div>
        <div>
          <dt>Benutzer</dt>
          <dd>
            <strong>{{ s.users }}</strong>
            <span>{{ s.usersByRole['SCHUELER'] }} Schüler:innen, {{ s.usersByRole['LEHRER'] }} Lehrkräfte, {{ s.usersByRole['ADMIN'] }} Admin</span>
          </dd>
        </div>
        <div>
          <dt>Zwischenspeicher</dt>
          <dd>
            <strong>{{ s.cacheEntries }} Einträge</strong>
            <span>
              @if (s.lastUntisFetch) { Letzter Abruf {{ s.lastUntisFetch | date: 'd. MMM, HH:mm' }} Uhr } @else { Noch kein Abruf }
            </span>
          </dd>
        </div>
      </dl>
    }
  `,
  styles: `
    :host { display: block; max-width: 760px; }
    h1 { margin-bottom: 2rem; font-size: var(--t-3xl); font-weight: 800; letter-spacing: -0.04em; }
    .facts { display: grid; margin: 0; }
    .facts div { display: grid; grid-template-columns: 12rem 1fr; gap: 1rem; padding: 1rem 0; border-top: 1px solid var(--line); }
    dt { color: var(--ink-3); font-size: var(--t-sm); }
    dd { margin: 0; display: grid; }
    dd span { color: var(--ink-2); font-size: var(--t-sm); }
    @media (max-width: 560px) { .facts div { grid-template-columns: 1fr; gap: 0.25rem; } }
  `,
})
export class AdminPage {
  private readonly api = inject(Api);
  protected readonly status = signal<AdminStatus | null>(null);
  protected readonly error = signal<string | null>(null);

  constructor() {
    this.api.adminStatus().subscribe({ next: (s) => this.status.set(s), error: (e) => this.error.set(errorMessage(e)) });
  }
}
