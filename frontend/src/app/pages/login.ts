import { Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { AuthService } from '../core/auth.service';
import { ThemeService } from '../core/theme.service';
import { ErrorBanner } from '../shared/ui';

@Component({
  selector: 'ca-login',
  imports: [FormsModule, MatButtonModule, MatFormFieldModule, MatInputModule, MatIconModule, MatProgressSpinnerModule, ErrorBanner],
  template: `
    <div class="wrap">
      <section class="hero">
        <div class="logo"><mat-icon>hub</mat-icon></div>
        <h1>CodeAtlas AI</h1>
        <p class="lead">Autonomous AI engineering intelligence: hybrid RAG with citations, supervised multi-agent workflows,
          a universal model gateway, MCP tools and measurable evaluation.</p>
        <ul>
          <li><mat-icon>manage_search</mat-icon> BM25 + pgvector + reciprocal rank fusion + reranking</li>
          <li><mat-icon>smart_toy</mat-icon> Eight agents with tool allow-lists, budgets and human approval</li>
          <li><mat-icon>device_hub</mat-icon> Gemini, OpenAI, Claude, OpenRouter, Bedrock and Ollama with fallback</li>
          <li><mat-icon>analytics</mat-icon> Reproducible retrieval benchmarks and live evaluation</li>
        </ul>
      </section>
      <section class="card form">
        <h2>Sign in</h2>
        <button mat-flat-button class="full demo" type="button" (click)="demo()" [disabled]="busy()">
          <mat-icon>play_arrow</mat-icon> Try the demo (no sign-up)
        </button>
        <p class="muted small">Read-only demo role on synthetic data. Or sign in with your organisation account:</p>
        <form (ngSubmit)="submit()" #f="ngForm">
          <mat-form-field appearance="outline">
            <mat-label>E-mail</mat-label>
            <input matInput name="email" type="email" autocomplete="username" required [(ngModel)]="email" />
          </mat-form-field>
          <mat-form-field appearance="outline">
            <mat-label>Password</mat-label>
            <input matInput name="password" [type]="show() ? 'text' : 'password'" autocomplete="current-password" required [(ngModel)]="password" />
            <button mat-icon-button matSuffix type="button" (click)="show.set(!show())" [attr.aria-label]="show() ? 'Hide password' : 'Show password'">
              <mat-icon>{{ show() ? 'visibility_off' : 'visibility' }}</mat-icon>
            </button>
          </mat-form-field>
          <ca-error [message]="error()" />
          <button mat-flat-button class="full" type="submit" [disabled]="busy() || !f.valid">
            @if (busy()) { <mat-spinner diameter="18" /> } @else { Sign in }
          </button>
          @if (busy()) { <p class="muted small">The free-tier API sleeps when idle; the first request can take up to a minute.</p> }
        </form>
        <button mat-button type="button" (click)="theme.toggle()" class="theme"><mat-icon>contrast</mat-icon> Toggle theme</button>
      </section>
    </div>
  `,
  styles: `
    .wrap { min-height: 100vh; display: grid; grid-template-columns: 1.2fr 1fr; gap: 48px; align-items: center; padding: 48px clamp(16px, 6vw, 96px);
      background: radial-gradient(1200px 600px at 0% 0%, color-mix(in srgb, var(--series-1) 14%, transparent), transparent),
                  radial-gradient(900px 500px at 100% 100%, color-mix(in srgb, var(--series-7) 14%, transparent), transparent), var(--surface-0); }
    .logo { width: 52px; height: 52px; border-radius: 14px; display: grid; place-items: center; color: #fff; background: linear-gradient(135deg, var(--series-1), var(--series-7)); }
    h1 { font-size: 40px; margin: 18px 0 8px; letter-spacing: -.02em; }
    .lead { font-size: 17px; line-height: 1.55; color: var(--text-secondary); max-width: 560px; }
    ul { list-style: none; padding: 0; margin: 24px 0 0; display: grid; gap: 12px; }
    li { display: flex; gap: 10px; align-items: center; }
    li mat-icon { color: var(--series-1); }
    .form { padding: 28px; max-width: 440px; width: 100%; justify-self: center; }
    .form h2 { margin: 0 0 6px; }
    .small { font-size: 12px; }
    .theme { margin-top: 12px; }
    .demo { margin: 6px 0 4px; }
    @media (max-width: 900px) { .wrap { grid-template-columns: 1fr; } }
  `,
})
export class LoginPage {
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  readonly theme = inject(ThemeService);
  email = '';
  password = '';
  readonly busy = signal(false);
  readonly error = signal<string | null>(null);
  readonly show = signal(false);

  submit(): Promise<void> {
    return this.run(() => this.auth.login(this.email.trim(), this.password));
  }

  demo(): Promise<void> {
    return this.run(() => this.auth.loginDemo());
  }

  private async run(signIn: () => Promise<void>): Promise<void> {
    this.busy.set(true);
    this.error.set(null);
    try {
      await signIn();
      await this.router.navigate(['/dashboard']);
    } catch (e) {
      this.error.set(e instanceof TypeError ? 'Cannot reach the API. It may be starting up - retry in a few seconds.' : (e as Error).message);
    } finally {
      this.busy.set(false);
    }
  }
}
