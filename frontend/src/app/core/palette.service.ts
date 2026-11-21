import { Injectable, signal } from '@angular/core';

/** Öffnen/Schließen der Befehlspalette (Cmd/Strg + K). */
@Injectable({ providedIn: 'root' })
export class PaletteService {
  readonly open = signal(false);

  show(): void {
    this.open.set(true);
  }

  hide(): void {
    this.open.set(false);
  }

  toggle(): void {
    this.open.update((v) => !v);
  }
}
