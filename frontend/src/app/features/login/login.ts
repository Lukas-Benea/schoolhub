import { ChangeDetectionStrategy, Component, inject, input, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { Observable } from 'rxjs';
import { Api } from '../../core/api.service';
import { AuthConfig, LoginResponse, LoginType } from '../../core/api.types';
import { AuthService } from '../../core/auth.service';
import { errorMessage } from '../../core/errors';
import { Icon } from '../../shared/icon';

type Mode = LoginType | 'LOCAL';

@Component({
  selector: 'sh-login',
  imports: [FormsModule, Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './login.html',
  styleUrl: './login.scss',
})
export class LoginPage {
  private readonly api = inject(Api);
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);

  /** Query-Parameter ?abgelaufen=1 */
  readonly abgelaufen = input<string>();

  protected readonly config = signal<AuthConfig | null>(null);
  protected readonly mode = signal<Mode>('PASSWORD');
  protected readonly busy = signal<string | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly showSchool = signal(false);

  protected username = '';
  protected secret = '';
  protected server = '';
  protected school = '';

  constructor() {
    this.api.authConfig().subscribe({
      next: (c) => {
        this.config.set(c);
        this.server = c.mockMode ? '' : c.server;
        this.school = c.mockMode ? '' : c.school;
      },
      error: (e) => this.error.set(errorMessage(e)),
    });
  }

  protected setMode(m: Mode): void {
    this.mode.set(m);
    this.secret = '';
    this.error.set(null);
  }

  protected submit(): void {
    if (!this.username.trim() || !this.secret) {
      this.error.set(this.mode() === 'SECRET' ? 'Bitte Benutzername und Secret eingeben.' : 'Bitte Benutzername und Passwort eingeben.');
      return;
    }
    const m = this.mode();
    const req =
      m === 'LOCAL'
        ? this.api.loginLocal(this.username, this.secret)
        : this.api.loginUntis({
            username: this.username,
            secret: this.secret,
            type: m,
            server: this.showSchool() ? this.server : undefined,
            school: this.showSchool() ? this.school : undefined,
          });
    this.run('form', req);
  }

  protected demo(persona: string): void {
    this.run(persona, this.api.loginDemo(persona));
  }

  /** Füllt im Mock-Modus die Demo-Zugangsdaten ein, damit man den echten Ablauf zeigen kann. */
  protected fillDemo(): void {
    const c = this.config();
    if (!c?.mockMode) return;
    this.username = 'schueler';
    this.secret = this.mode() === 'SECRET' ? (c.demoSecret ?? '') : 'demo';
  }

  private run(key: string, req: Observable<LoginResponse>): void {
    this.busy.set(key);
    this.error.set(null);
    this.auth.handleLogin(req).subscribe({
      next: () => void this.router.navigate(['/heute']),
      error: (e) => {
        this.busy.set(null);
        this.error.set(errorMessage(e));
      },
    });
  }
}
