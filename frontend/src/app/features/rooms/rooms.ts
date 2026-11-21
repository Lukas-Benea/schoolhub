import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Api } from '../../core/api.service';
import { FreeRooms } from '../../core/api.types';
import { addDays, fmt, hm, minutesOf, todayIso } from '../../core/dates';
import { errorMessage, errorCode } from '../../core/errors';
import { Icon } from '../../shared/icon';

/** Freie Räume: welcher Raum ist in welcher Stunde frei (aus Untis). */
@Component({
  selector: 'sh-rooms',
  imports: [FormsModule, Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './rooms.html',
  styleUrl: './rooms.scss',
})
export class RoomsPage {
  private readonly api = inject(Api);

  protected readonly date = signal(this.initialDate());
  protected readonly data = signal<FreeRooms | null>(null);
  protected readonly loading = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly noRight = signal(false);
  /** Gewählte Stunde (Name aus dem Zeitraster) oder null = ganzer Tag. */
  protected readonly unit = signal<string | null>(null);
  protected readonly query = signal('');
  protected readonly fmt = fmt;
  protected readonly hm = hm;

  protected readonly rooms = computed(() => {
    const d = this.data();
    if (!d) return [];
    const q = this.query().trim().toLowerCase();
    const u = this.unit();
    return d.rooms
      .filter((r) => !q || r.code.toLowerCase().includes(q) || r.name.toLowerCase().includes(q))
      .filter((r) => !u || r.freeUnits.includes(u))
      .sort((a, b) => b.freeUnits.length - a.freeUnits.length || a.code.localeCompare(b.code, 'de'));
  });

  constructor() {
    this.load();
  }

  private initialDate(): string {
    const d = new Date().getDay();
    const t = todayIso();
    return d === 6 ? addDays(t, 2) : d === 0 ? addDays(t, 1) : t;
  }

  protected load(): void {
    this.loading.set(true);
    this.api.freeRooms(this.date()).subscribe({
      next: (d) => {
        this.loading.set(false);
        this.data.set(d);
        this.error.set(null);
        if (this.unit() === null && this.date() === todayIso()) this.unit.set(this.currentUnit(d));
      },
      error: (e) => {
        this.loading.set(false);
        this.noRight.set(errorCode(e) === 'NO_RIGHT');
        this.error.set(errorMessage(e));
      },
    });
  }

  /** Laufende oder nächste Stunde. */
  private currentUnit(d: FreeRooms): string | null {
    const now = new Date();
    const mins = now.getHours() * 60 + now.getMinutes();
    return d.timegrid.find((u) => minutesOf(u.end) > mins)?.name ?? null;
  }

  protected shift(days: number): void {
    let d = addDays(this.date(), days);
    const wd = new Date(d + 'T12:00').getDay();
    if (wd === 6) d = addDays(d, days > 0 ? 2 : -1);
    if (wd === 0) d = addDays(d, days > 0 ? 1 : -2);
    this.date.set(d);
    this.load();
  }

  protected setDate(d: string): void {
    if (!d) return;
    this.date.set(d);
    this.load();
  }

  protected isFree(r: FreeRooms['rooms'][number], unit: string): boolean {
    return r.freeUnits.includes(unit);
  }
}
