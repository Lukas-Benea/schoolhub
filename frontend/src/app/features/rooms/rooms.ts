import { ChangeDetectionStrategy, Component, DestroyRef, computed, effect, inject, input, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { Api } from '../../core/api.service';
import { FreeRooms } from '../../core/api.types';
import { addDays, fmt, hm, minutesOf } from '../../core/dates';
import { errorMessage } from '../../core/errors';
import { Icon } from '../../shared/icon';
import { Availability, Window, availability, clockLabel } from './availability';

@Component({
  selector: 'sh-rooms', imports: [FormsModule, Icon, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush, templateUrl: './rooms.html', styleUrl: './rooms.scss',
})
export class RoomsPage {
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  readonly datum = input<string>();
  readonly stunde = input<string>();
  protected readonly data = signal<FreeRooms | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly query = signal('');
  protected readonly filter = signal<Availability | ''>('');
  protected readonly from = signal('');
  protected readonly to = signal('');
  protected readonly clock = signal(new Date());
  protected readonly reload = signal(0);
  protected readonly hm = hm;
  protected readonly fmt = fmt;
  protected readonly clockLabel = clockLabel;
  protected readonly date = computed(() => this.datum() || this.data()?.date || '');
  protected readonly mode = computed(() => this.stunde() || 'zeit');
  protected readonly localTime = computed(() => this.clock().toLocaleTimeString('de-AT', {
    timeZone: this.data()?.zone, hour: '2-digit', minute: '2-digit', hourCycle: 'h23',
  }));
  protected readonly window = computed((): Window | null => {
    const d = this.data();
    if (!d) return null;
    if (this.mode() === 'zeit') {
      const start = minutesOf(this.from() || this.localTime());
      const end = this.to() ? minutesOf(this.to()) : start + 1;
      return end > start ? { start, end } : null;
    }
    const unit = d.timegrid.find(u => u.name === this.mode());
    return unit ? { start: minutesOf(unit.start), end: minutesOf(unit.end) } : null;
  });

  protected readonly dayRooms = computed(() => {
    const q = this.query().trim().toLocaleLowerCase();
    return (this.data()?.rooms ?? []).filter(r => (r.code + ' ' + (r.name || '')).toLocaleLowerCase().includes(q))
      .sort((a, b) => b.freeUnits.length - a.freeUnits.length || a.code.localeCompare(b.code, 'de', { numeric: true }));
  });

  protected readonly rows = computed(() => {
    const win = this.window();
    if (!win) return [];
    const q = this.query().trim().toLocaleLowerCase();
    const rank = { Frei: 0, Belegt: 1, Unbekannt: 2 };
    return (this.data()?.rooms ?? [])
      .filter(r => (r.code + ' ' + (r.name || '')).toLocaleLowerCase().includes(q))
      .map(room => ({ room, ...availability(room, win) }))
      .filter(r => !this.filter() || this.filter() === r.status)
      .sort((a, b) => rank[a.status] - rank[b.status] || a.room.code.localeCompare(b.room.code, 'de', { numeric: true }));
  });

  constructor() {
    effect(cleanup => {
      const date = this.datum();
      this.reload();
      this.data.set(null);
      this.error.set(null);
      const request = this.api.freeRooms(date).subscribe({
        next: d => this.data.set(d), error: e => this.error.set(errorMessage(e)),
      });
      cleanup(() => request.unsubscribe());
    });
    const timer = setInterval(() => this.clock.set(new Date()), 30_000);
    const refresh = setInterval(() => this.reload.update(n => n + 1), 15 * 60_000);
    inject(DestroyRef).onDestroy(() => { clearInterval(timer); clearInterval(refresh); });
  }

  protected stamp(d: FreeRooms): string {
    return new Date(d.fetchedAt).toLocaleString('de-AT', { timeZone: d.zone, dateStyle: 'short', timeStyle: 'short' });
  }

  protected setDate(date: string): void {
    if (date) void this.router.navigate([], { queryParams: { datum: date }, queryParamsHandling: 'merge' });
  }

  protected shift(days: number): void {
    if (this.date()) this.setDate(addDays(this.date(), days));
  }

  protected setUnit(unit: string): void {
    void this.router.navigate([], { queryParams: { stunde: unit === 'zeit' ? null : unit }, queryParamsHandling: 'merge' });
  }

  protected now(): void {
    this.clock.set(new Date());
    this.from.set('');
    this.to.set('');
    void this.router.navigate([], { queryParams: { datum: null, stunde: null }, queryParamsHandling: 'merge' });
    this.reload.update(n => n + 1);
  }
}
