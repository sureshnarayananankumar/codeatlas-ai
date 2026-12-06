import { Component, OnInit, inject, signal } from '@angular/core';
import { DatePipe, KeyValuePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { ApiService } from '../core/api.service';
import { ErrorBanner, PageHeader, StatusChip } from '../shared/ui';

@Component({
  selector: 'ca-admin',
  imports: [DatePipe, KeyValuePipe, FormsModule, MatButtonModule, MatFormFieldModule, MatInputModule, MatSelectModule, PageHeader, StatusChip, ErrorBanner],
  template: `
    <ca-page-header title="Administration" subtitle="System status, organisation settings, users and tenants." />
    <ca-error [message]="error()" />
    <div class="grid-2">
      <section class="panel">
        <h2>System</h2>
        @if (sys(); as s) {
          <div class="kv">
            <div>Version</div><div>{{ s.version }} (Java {{ s.java }})</div><div>Uptime</div><div>{{ (s.uptimeSeconds / 3600).toFixed(1) }} h</div>
            <div>PostgreSQL</div><div class="small">{{ s.postgres }}</div><div>pgvector</div><div>{{ s.pgvector }}</div>
            <div>Migrations</div><div>{{ s.migrationsApplied }}</div>
            <div>Encryption key</div><div><ca-status [label]="s.encryptionConfigured ? 'CONFIGURED' : 'NONE'" /></div>
            <div>JWT secret</div><div><ca-status [label]="s.jwtSecretConfigured ? 'CONFIGURED' : 'NONE'" /></div>
            <div>Integrations</div><div>@for (i of s.integrations | keyvalue; track i.key) { <span class="tag">{{ i.key }}: {{ i.value ? 'on' : 'off' }}</span> }</div>
          </div>
        }
      </section>
      <section class="panel">
        <h2>Organisation</h2>
        @if (org(); as o) {
          <form class="stack" (ngSubmit)="saveOrg()">
            <mat-form-field appearance="outline"><mat-label>Name</mat-label><input matInput name="name" [(ngModel)]="o.name" /></mat-form-field>
            <mat-form-field appearance="outline"><mat-label>Monthly token budget</mat-label><input matInput type="number" name="b" [(ngModel)]="o.monthlyTokenBudget" /></mat-form-field>
            <div><button mat-flat-button type="submit">Save</button> <span class="muted small">{{ o.slug }} @if (o.demo) { · demo organisation }</span></div>
          </form>
        }
      </section>
    </div>
    <section class="panel" style="margin-top:16px">
      <h2>Users</h2>
      <table class="data"><thead><tr><th>User</th><th>Role</th><th>Status</th><th>Last login</th></tr></thead>
        <tbody>@for (u of users(); track u.id) {
          <tr><td>{{ u.displayName }}<div class="muted small">{{ u.email }}</div></td>
            <td><mat-select [value]="u.role" (selectionChange)="setRole(u, $event.value)" style="width:150px">@for (r of roles; track r) { <mat-option [value]="r">{{ r }}</mat-option> }</mat-select></td>
            <td><button mat-button (click)="toggle(u)">{{ u.enabled ? 'Disable' : 'Enable' }}</button></td><td>{{ u.lastLoginAt ? (u.lastLoginAt | date: 'short') : '-' }}</td></tr>
        }</tbody></table>
      <form class="row" (ngSubmit)="addUser()" style="margin-top:12px">
        <mat-form-field appearance="outline" subscriptSizing="dynamic"><mat-label>E-mail</mat-label><input matInput name="e" [(ngModel)]="nu.email" /></mat-form-field>
        <mat-form-field appearance="outline" subscriptSizing="dynamic"><mat-label>Name</mat-label><input matInput name="dn" [(ngModel)]="nu.displayName" /></mat-form-field>
        <mat-form-field appearance="outline" subscriptSizing="dynamic"><mat-label>Initial password (12+ chars)</mat-label><input matInput type="password" name="p" [(ngModel)]="nu.password" /></mat-form-field>
        <mat-form-field appearance="outline" subscriptSizing="dynamic" style="width:160px"><mat-label>Role</mat-label>
          <mat-select name="r" [(ngModel)]="nu.role">@for (r of roles; track r) { <mat-option [value]="r">{{ r }}</mat-option> }</mat-select></mat-form-field>
        <button mat-flat-button type="submit">Add user</button>
      </form>
    </section>
  `,
  styles: `.small { font-size: 12px; }`,
})
export class AdminPage implements OnInit {
  private readonly api = inject(ApiService);
  readonly sys = signal<any>(null);
  readonly org = signal<any>(null);
  readonly users = signal<any[]>([]);
  readonly error = signal<string | null>(null);
  readonly roles = ['VIEWER', 'DEVELOPER', 'MAINTAINER', 'ADMIN', 'DEMO'];
  nu = { email: '', displayName: '', password: '', role: 'DEVELOPER' };

  async ngOnInit(): Promise<void> {
    await this.guard(async () => {
      const [s, o, u] = await Promise.all([this.api.get('/api/admin/system'), this.api.get('/api/admin/organization'), this.api.get<any[]>('/api/admin/users')]);
      this.sys.set(s);
      this.org.set(o);
      this.users.set(u);
    });
  }

  private async guard(fn: () => Promise<void>): Promise<void> {
    this.error.set(null);
    try {
      await fn();
    } catch (e) {
      this.error.set((e as Error).message);
    }
  }

  saveOrg(): Promise<void> {
    return this.guard(async () => this.org.set(await this.api.patch('/api/admin/organization', { name: this.org().name, monthlyTokenBudget: this.org().monthlyTokenBudget })));
  }

  setRole(u: any, role: string): Promise<void> {
    return this.guard(async () => {
      await this.api.patch(`/api/admin/users/${u.id}`, { role });
      this.users.set(await this.api.get<any[]>('/api/admin/users'));
    });
  }

  toggle(u: any): Promise<void> {
    return this.guard(async () => {
      await this.api.patch(`/api/admin/users/${u.id}`, { enabled: !u.enabled });
      this.users.set(await this.api.get<any[]>('/api/admin/users'));
    });
  }

  addUser(): Promise<void> {
    return this.guard(async () => {
      await this.api.post('/api/admin/users', this.nu);
      this.nu = { email: '', displayName: '', password: '', role: 'DEVELOPER' };
      this.users.set(await this.api.get<any[]>('/api/admin/users'));
    });
  }
}
