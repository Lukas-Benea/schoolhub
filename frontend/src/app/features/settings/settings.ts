import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Api } from '../../core/api.service';
import { MoodleStore } from '../../core/moodle-store.service';
import { PushNotifications } from '../../core/push.service';
import { PwaService } from '../../core/pwa.service';
import { PushPrefs } from '../../core/api.types';
import { MetaSubject, Settings } from '../../core/api.types';
import { AuthService } from '../../core/auth.service';
import { errorCode, errorMessage } from '../../core/errors';
import { ThemeChoice, ThemeService } from '../../core/theme.service';
import { Icon } from '../../shared/icon';
import { SUBJECT_PALETTE } from '../timetable/lesson-sheet';
import { REMINDER_CHOICES, reminderText } from '../../shared/event-kinds';

@Component({
  selector: 'sh-settings',
  imports: [Icon, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './settings.html',
  styleUrl: './settings.scss',
})
export class SettingsPage {
  private readonly api = inject(Api);
  protected readonly auth = inject(AuthService);
  protected readonly theme = inject(ThemeService);
  protected readonly moodle = inject(MoodleStore);
  protected readonly push = inject(PushNotifications);
  protected readonly pwa = inject(PwaService);
  protected readonly pushBusy = signal(false);
  protected readonly pushMessage = signal<string | null>(null);
  protected readonly hours = Array.from({ length: 16 }, (_, i) => i + 6);
  protected readonly categories: { key: keyof Omit<PushPrefs, 'hour'>; label: string; hint: string; students?: boolean }[] = [
    { key: 'exams', label: 'Prüfungen und Termine', hint: 'laut deinen Erinnerungstagen' },
    { key: 'moodle', label: 'Moodle-Abgaben', hint: 'solange sie nicht abgegeben sind' },
    { key: 'excuses', label: 'Entschuldigungen', hint: 'vor Ablauf der Frist', students: true },
    { key: 'timetable', label: 'Stundenplan-Änderungen', hint: 'Entfall und Vertretung am nächsten Schultag' },
    { key: 'chat', label: 'Chat-Nachrichten', hint: 'sofort, wenn die App nicht offen ist' },
  ];

  protected readonly settings = signal<Settings | null>(null);
  protected readonly ical = signal<{ url: string; webcal: string } | null>(null);
  protected readonly icalBusy = signal(false);
  protected readonly icalCopied = signal(false);
  protected readonly subjects = signal<MetaSubject[]>([]);
  protected readonly noUntis = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly palette = SUBJECT_PALETTE;
  protected readonly reminderChoices = REMINDER_CHOICES;
  protected readonly reminderText = reminderText;
  protected readonly themes: { value: ThemeChoice; label: string; icon: string }[] = [
    { value: 'system', label: 'Wie das Gerät', icon: 'settings' },
    { value: 'light', label: 'Hell', icon: 'sun' },
    { value: 'dark', label: 'Dunkel', icon: 'moon' },
  ];

  constructor() {
    this.api.icalLink().subscribe({ next: (r) => this.ical.set(r.link ?? null), error: () => undefined });
    this.api.settings().subscribe({
      next: (s) => {
        this.settings.set(s);
        if (s.theme !== this.theme.choice()) this.theme.choice.set(s.theme);
      },
      error: (e) => this.error.set(errorMessage(e)),
    });
    this.loadSubjects();
  }

  protected setTheme(t: ThemeChoice): void {
    this.theme.choice.set(t);
    this.save({ theme: t });
  }

  protected setView(v: 'WEEK' | 'DAY'): void {
    this.save({ defaultView: v });
  }

  protected setWeekend(on: boolean): void {
    this.save({ showWeekend: on });
  }

  protected setDeadline(value: number): void {
    const v = Math.round(Number(value));
    if (v >= 1 && v <= 30) this.save({ excuseDeadlineDays: v });
  }

  protected async togglePush(): Promise<void> {
    this.pushBusy.set(true);
    this.pushMessage.set(null);
    try {
      if (this.push.state() === 'on') await this.push.disable();
      else await this.push.enable();
    } catch (e) {
      this.pushMessage.set(
        typeof Notification !== 'undefined' && Notification.permission === 'denied'
          ? 'Benachrichtigungen sind im Browser blockiert. Erlaube sie in den Website-Einstellungen und versuch es erneut.'
          : (e as Error).message || 'Das hat nicht geklappt.',
      );
    } finally {
      this.pushBusy.set(false);
    }
  }

  protected async testPush(): Promise<void> {
    try {
      const r = await this.push.test();
      this.pushMessage.set(r.sent ? 'Testnachricht verschickt. Sie sollte gleich erscheinen.' : 'Kein Gerät hat die Nachricht angenommen.');
    } catch (e) {
      this.pushMessage.set(errorMessage(e));
    }
  }

  protected setPushPref(key: keyof Omit<PushPrefs, 'hour'>, value: boolean): void {
    const p = this.settings()?.push;
    if (p) this.save({ push: { ...p, [key]: value } });
  }

  protected setPushHour(hour: number): void {
    const p = this.settings()?.push;
    if (p) this.save({ push: { ...p, hour: Number(hour) } });
  }

  protected toggleReminder(days: number): void {
    const cur = this.settings()?.reminderDays ?? [];
    const next = cur.includes(days) ? cur.filter((d) => d !== days) : [...cur, days].sort((a, b) => b - a);
    this.save({ reminderDays: next });
  }

  protected setColor(s: MetaSubject, color: string): void {
    this.subjects.update((list) => list.map((x) => (x.code === s.code ? { ...x, color: color.toUpperCase(), customColor: true } : x)));
    this.api.setColor(s.code, color).subscribe({ error: e => {
      this.error.set(errorMessage(e));
      this.loadSubjects();
    } });
  }

  protected resetColor(s: MetaSubject): void {
    this.api.resetColor(s.code).subscribe({ next: () => this.loadSubjects(), error: (e) => this.error.set(errorMessage(e)) });
  }

  protected nextColor(s: MetaSubject): string {
    const i = this.palette.findIndex((c) => c.toLowerCase() === s.color.toLowerCase());
    return this.palette[(i + 1) % this.palette.length];
  }

  private save(patch: Partial<Settings>): void {
    const current = this.settings();
    if (!current) return;
    const next = { ...current, ...patch };
    this.settings.set(next);
    try {
      localStorage.setItem('schoolhub.timetable', JSON.stringify({ view: next.defaultView, weekend: next.showWeekend }));
    } catch {
      /* ignorieren */
    }
    this.api.saveSettings(next).subscribe({ error: (e) => this.error.set(errorMessage(e)) });
  }

  private loadSubjects(): void {
    this.api.meta().subscribe({
      next: (m) => this.subjects.set(m.subjects),
      error: (e) => {
        if (errorCode(e) === 'NO_UNTIS') this.noUntis.set(true);
        else this.error.set(errorMessage(e));
      },
    });
  }

  // ── Kalender-Abo (iCal) ───────────────────────────────────

  protected createIcal(): void {
    this.icalBusy.set(true);
    this.api.createIcalLink().subscribe({
      next: (r) => {
        this.icalBusy.set(false);
        this.ical.set(r.link);
      },
      error: (e) => {
        this.icalBusy.set(false);
        this.error.set(errorMessage(e));
      },
    });
  }

  protected deleteIcal(): void {
    this.icalBusy.set(true);
    this.api.deleteIcalLink().subscribe({
      next: () => {
        this.icalBusy.set(false);
        this.ical.set(null);
      },
      error: (e) => {
        this.icalBusy.set(false);
        this.error.set(errorMessage(e));
      },
    });
  }

  protected copyIcal(url: string): void {
    void navigator.clipboard?.writeText(url).then(() => {
      this.icalCopied.set(true);
      setTimeout(() => this.icalCopied.set(false), 2000);
    });
  }
}
