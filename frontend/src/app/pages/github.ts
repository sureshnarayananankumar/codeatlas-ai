import { Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { ApiService } from '../core/api.service';
import { AuthService } from '../core/auth.service';
import { ErrorBanner, Loading, PageHeader, StatusChip } from '../shared/ui';

@Component({
  selector: 'ca-github',
  imports: [FormsModule, MatButtonModule, MatIconModule, MatFormFieldModule, MatInputModule, MatSlideToggleModule, PageHeader, StatusChip, ErrorBanner, Loading],
  template: `
    <ca-page-header title="GitHub integration"
      subtitle="Read-only by default. Agents can draft comments, but posting requires an admin-enabled write connection and a human approval for every action." />
    <ca-error [message]="error()" />
    <div class="grid-2">
      <section class="panel">
        <h2>Connection</h2>
        @if (conn(); as c) {
          <div class="kv">
            <div>Status</div><div><ca-status [label]="c.connected ? 'CONFIGURED' : 'NONE'" /></div>
            @if (c.connected) { <div>Account</div><div>{{ c.login }}</div><div>Token</div><div class="mono">{{ c.tokenHint }}</div> }
            <div>Write access</div><div>{{ c.writeEnabled ? 'enabled (approval still required per action)' : 'disabled (read-only)' }}</div>
          </div>
          @if (!c.connected) { <p class="muted small">{{ c.note }}</p> }
        }
        @if (auth.hasRole('ADMIN')) {
          <form (ngSubmit)="connect()" class="stack" style="margin-top:12px">
            <mat-form-field appearance="outline"><mat-label>Fine-grained token (minimum scopes: Issues read; add Issues write only if needed)</mat-label>
              <input matInput type="password" name="token" [(ngModel)]="token" autocomplete="off" /></mat-form-field>
            <mat-slide-toggle name="write" [(ngModel)]="write">Allow agents to post comments after approval</mat-slide-toggle>
            <div class="row"><button mat-flat-button type="submit" [disabled]="!token">Save connection</button>
              @if (conn()?.connected) { <button mat-button type="button" (click)="disconnect()">Disconnect</button> }</div>
          </form>
        }
        @if (auth.user()?.demo) { <div class="banner" style="margin-top:12px">Demo organisation: issues are synthetic and any approved comment is recorded in the audit log, never posted to GitHub.</div> }
      </section>
      <section class="panel">
        <h2>Repository</h2>
        <form class="row" (ngSubmit)="load()">
          <mat-form-field appearance="outline" subscriptSizing="dynamic" style="flex:1"><mat-label>owner/name</mat-label>
            <input matInput name="repo" [(ngModel)]="repo" [disabled]="!!auth.user()?.demo" /></mat-form-field>
          <button mat-stroked-button type="submit"><mat-icon>refresh</mat-icon> Load issues</button>
        </form>
        <p class="muted small">Run a multi-agent triage: the Issue Triage agent classifies the issue and finds duplicates, the RAG Knowledge agent finds relevant docs,
          then a triage comment is proposed and waits for your approval.</p>
      </section>
    </div>
    <ca-loading [active]="busy()" />
    <section class="panel" style="margin-top:16px">
      <h2>Open issues · {{ repo }}</h2>
      <table class="data">
        <thead><tr><th>#</th><th>Title</th><th>Labels</th><th></th></tr></thead>
        <tbody>
          @for (i of issues(); track i.number) {
            <tr>
              <td>{{ i.number }}</td>
              <td><strong>{{ i.title }}</strong><div class="muted small body">{{ i.body }}</div></td>
              <td>@for (l of i.labels; track l) { <span class="tag">{{ l }}</span> }</td>
              <td><button mat-flat-button (click)="triage(i)" [disabled]="starting()"><mat-icon>smart_toy</mat-icon> Analyse</button></td>
            </tr>
          }
        </tbody>
      </table>
    </section>
  `,
  styles: `.small { font-size: 12px; } .body { max-width: 720px; display: -webkit-box; -webkit-line-clamp: 2; -webkit-box-orient: vertical; overflow: hidden; }`,
})
export class GithubPage implements OnInit {
  private readonly api = inject(ApiService);
  private readonly router = inject(Router);
  readonly auth = inject(AuthService);
  readonly conn = signal<any>(null);
  readonly issues = signal<any[]>([]);
  readonly busy = signal(false);
  readonly starting = signal(false);
  readonly error = signal<string | null>(null);
  repo = 'orbit-demo/nimbus-deploy';
  token = '';
  write = false;

  async ngOnInit(): Promise<void> {
    this.conn.set(await this.api.get('/api/github/connection').catch(() => null));
    await this.load();
  }

  async load(): Promise<void> {
    this.busy.set(true);
    this.error.set(null);
    try {
      this.issues.set(await this.api.get<any[]>(`/api/github/issues?repo=${encodeURIComponent(this.repo)}`));
    } catch (e) {
      this.error.set((e as Error).message);
    } finally {
      this.busy.set(false);
    }
  }

  async connect(): Promise<void> {
    try {
      this.conn.set(await this.api.put('/api/github/connection', { token: this.token, writeEnabled: this.write }));
      this.token = '';
    } catch (e) {
      this.error.set((e as Error).message);
    }
  }

  async disconnect(): Promise<void> {
    this.conn.set(await this.api.delete('/api/github/connection').then(() => this.api.get('/api/github/connection')));
  }

  async triage(i: any): Promise<void> {
    this.starting.set(true);
    try {
      const run = await this.api.post<any>('/api/agents/runs', { workflow: 'issue-triage', inputs: { repo: this.repo, number: i.number, title: i.title } },
        { 'Idempotency-Key': crypto.randomUUID() });
      await this.router.navigate(['/agents/runs', run.id]);
    } catch (e) {
      this.error.set((e as Error).message);
    } finally {
      this.starting.set(false);
    }
  }
}
