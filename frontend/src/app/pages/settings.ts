import { Component, OnInit, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { ApiService } from '../core/api.service';
import { AuthService } from '../core/auth.service';
import { ErrorBanner, PageHeader, StatusChip } from '../shared/ui';

@Component({
  selector: 'ca-settings',
  imports: [DatePipe, FormsModule, MatButtonModule, MatIconModule, MatFormFieldModule, MatInputModule, PageHeader, StatusChip, ErrorBanner],
  template: `
    <ca-page-header title="API tokens" subtitle="Personal access tokens for the developer CLI and the MCP server. Only a SHA-256 hash is stored; a token never has more than DEVELOPER rights." />
    <ca-error [message]="error()" />
    @if (auth.user()?.demo) {
      <div class="banner">Token creation is disabled for the public demo account.</div>
    } @else {
      <section class="panel">
        <form class="row" (ngSubmit)="create()">
          <mat-form-field appearance="outline" subscriptSizing="dynamic" style="width:260px"><mat-label>Name</mat-label><input matInput name="n" [(ngModel)]="name" /></mat-form-field>
          <mat-form-field appearance="outline" subscriptSizing="dynamic" style="width:140px"><mat-label>Days valid</mat-label><input matInput type="number" name="d" [(ngModel)]="days" /></mat-form-field>
          <button mat-flat-button type="submit" [disabled]="!name"><mat-icon>key</mat-icon> Create token</button>
        </form>
        @if (created()) {
          <div class="banner" style="margin-top:12px">Copy now - it will not be shown again:<pre class="block mono">{{ created() }}</pre></div>
        }
      </section>
    }
    <section class="panel" style="margin-top:16px">
      <table class="data"><thead><tr><th>Name</th><th>Prefix</th><th>Expires</th><th>Last used</th><th>Status</th><th></th></tr></thead>
        <tbody>@for (t of tokens(); track t.id) {
          <tr><td>{{ t.name }}</td><td class="mono">{{ t.prefix }}…</td><td>{{ t.expiresAt | date: 'mediumDate' }}</td><td>{{ t.lastUsedAt ? (t.lastUsedAt | date: 'short') : 'never' }}</td>
            <td><ca-status [label]="t.revoked ? 'REJECTED' : 'READY'" /></td><td>@if (!t.revoked) { <button mat-button (click)="revoke(t)">Revoke</button> }</td></tr>
        }</tbody></table>
    </section>
  `,
})
export class SettingsPage implements OnInit {
  private readonly api = inject(ApiService);
  readonly auth = inject(AuthService);
  readonly tokens = signal<any[]>([]);
  readonly created = signal<string | null>(null);
  readonly error = signal<string | null>(null);
  name = 'cli';
  days = 30;

  ngOnInit(): void {
    this.load();
  }

  async load(): Promise<void> {
    this.tokens.set(await this.api.get<any[]>('/api/tokens').catch(() => []));
  }

  async create(): Promise<void> {
    try {
      const r = await this.api.post<any>('/api/tokens', { name: this.name, days: this.days });
      this.created.set(r.token);
      await this.load();
    } catch (e) {
      this.error.set((e as Error).message);
    }
  }

  async revoke(t: any): Promise<void> {
    await this.api.delete(`/api/tokens/${t.id}`);
    await this.load();
  }
}
