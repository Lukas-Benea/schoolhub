import { DOCUMENT } from '@angular/common';
import { Injectable, effect, inject, signal } from '@angular/core';

export type ThemeChoice = 'system' | 'light' | 'dark';
const KEY = 'schoolhub.theme';

/** Hell/Dunkel: "system" folgt dem Betriebssystem, sonst fest per data-theme am <html>. */
@Injectable({ providedIn: 'root' })
export class ThemeService {
  private readonly doc = inject(DOCUMENT);
  readonly choice = signal<ThemeChoice>(this.read());

  constructor() {
    effect(() => {
      const c = this.choice();
      const root = this.doc.documentElement;
      if (c === 'system') root.removeAttribute('data-theme');
      else root.setAttribute('data-theme', c);
      try {
        localStorage.setItem(KEY, c);
      } catch {
        /* ignorieren */
      }
    });
  }

  /** Tatsächlich sichtbares Schema (für Icons). */
  isDark(): boolean {
    const c = this.choice();
    if (c !== 'system') return c === 'dark';
    return this.doc.defaultView?.matchMedia('(prefers-color-scheme: dark)').matches ?? false;
  }

  toggle(): void {
    this.choice.set(this.isDark() ? 'light' : 'dark');
  }

  private read(): ThemeChoice {
    try {
      const v = localStorage.getItem(KEY);
      return v === 'light' || v === 'dark' ? v : 'system';
    } catch {
      return 'system';
    }
  }
}
