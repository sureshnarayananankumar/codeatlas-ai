import { Component, OnInit, inject, signal } from '@angular/core';
import { DatePipe, KeyValuePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatTabsModule } from '@angular/material/tabs';
import { ApiService } from '../core/api.service';
import { AuthService } from '../core/auth.service';
import { Empty, ErrorBanner, PageHeader, StatusChip } from '../shared/ui';

@Component({
  selector: 'ca-governance',
  imports: [DatePipe, KeyValuePipe, FormsModule, MatButtonModule, MatFormFieldModule, MatInputModule, MatTabsModule, PageHeader, StatusChip, ErrorBanner, Empty],
  template: `
    <ca-page-header title="Security & governance" subtitle="Effective policies, security events (prompt injection, redactions) and the immutable audit trail." />
    <ca-error [message]="error()" />
    <mat-tab-group animationDuration="0">
      <mat-tab label="Policies">
        @if (p(); as p) {
          <div class="grid-2 pad">
            <section class="panel">
              <h2>Controls</h2>
              <div class="kv">
                @for (k of textKeys; track k) { <div>{{ k }}</div><div>{{ p[k] }}</div> }
                <div>RBAC roles</div><div>@for (r of p.rbac; track r) { <span class="tag">{{ r }}</span> }</div>
                <div>Approval required</div><div>@for (t of p.humanApprovalRequiredFor; track t) { <span class="tag mono">{{ t }}</span> }</div>
              </div>
            </section>
            <section class="panel">
              <h2>Rate limits & agent budgets</h2>
              <div class="kv">
                @for (e of p.rateLimits | keyvalue; track e.key) { <div>{{ e.key }}</div><div>{{ e.value }}</div> }
                @for (e of p.agentBudgets | keyvalue; track e.key) { <div>{{ e.key }}</div><div>{{ e.value }}</div> }
              </div>
              <h2 style="margin-top:16px">Tool allow-lists</h2>
              @for (a of p.toolAllowLists; track a.agent) { <div class="small"><strong>{{ a.agent }}</strong>: @for (t of a.tools; track t) { <span class="tag mono">{{ t }}</span> }</div> }
            </section>
          </div>
        }
      </mat-tab>
      <mat-tab label="Security events">
        <section class="panel pad scroll-x">
          <table class="data"><thead><tr><th>When</th><th>Kind</th><th class="num">Score</th><th>Details</th></tr></thead>
            <tbody>@for (e of events(); track e.id) { <tr><td>{{ e.at | date: 'short' }}</td><td><ca-status [label]="e.kind" /></td><td class="num">{{ e.score }}</td><td class="small">{{ e.details }}</td></tr> }
              @empty { <tr><td colspan="4"><ca-empty text="No security events" icon="verified_user" /></td></tr> }</tbody></table>
        </section>
      </mat-tab>
      <mat-tab label="Audit log">
        <section class="panel pad scroll-x">
          @if (auth.hasRole('MAINTAINER')) {
            <div class="row">
              <mat-form-field appearance="outline" subscriptSizing="dynamic" style="width:260px"><mat-label>Filter by action (e.g. LOGIN)</mat-label><input matInput [(ngModel)]="action" (keyup.enter)="loadAudit(0)" /></mat-form-field>
              <button mat-stroked-button (click)="loadAudit(0)">Apply</button><span class="spacer"></span>
              <button mat-button [disabled]="page() === 0" (click)="loadAudit(page() - 1)">Previous</button>
              <span class="muted">page {{ page() + 1 }} / {{ audit()?.totalPages || 1 }}</span>
              <button mat-button [disabled]="page() + 1 >= (audit()?.totalPages || 1)" (click)="loadAudit(page() + 1)">Next</button>
            </div>
            <table class="data"><thead><tr><th>When</th><th>Actor</th><th>Action</th><th>Target</th><th>Outcome</th><th>Details</th><th>IP</th></tr></thead>
              <tbody>@for (a of audit()?.items ?? []; track a.id) {
                <tr><td>{{ a.at | date: 'short' }}</td><td>{{ a.actor }}</td><td class="mono">{{ a.action }}</td><td>{{ a.target }}</td><td><ca-status [label]="a.outcome" /></td><td class="small">{{ a.details }}</td><td class="mono small">{{ a.ip }}</td></tr>
              }</tbody></table>
          } @else {
            <ca-empty text="The audit log is visible to maintainers and administrators." icon="lock" />
          }
        </section>
      </mat-tab>
    </mat-tab-group>
  `,
  styles: `.pad { margin-top: 12px; } .small { font-size: 12px; }`,
})
export class GovernancePage implements OnInit {
  private readonly api = inject(ApiService);
  readonly auth = inject(AuthService);
  readonly p = signal<any>(null);
  readonly events = signal<any[]>([]);
  readonly audit = signal<any>(null);
  readonly page = signal(0);
  readonly error = signal<string | null>(null);
  readonly textKeys = ['authentication', 'github', 'secrets', 'promptInjection', 'ssrf', 'codeExecution', 'idempotency'];
  action = '';

  async ngOnInit(): Promise<void> {
    try {
      const [p, e] = await Promise.all([this.api.get('/api/governance/policies'), this.api.get<any[]>('/api/governance/security-events')]);
      this.p.set(p);
      this.events.set(e);
      if (this.auth.hasRole('MAINTAINER')) await this.loadAudit(0);
    } catch (err) {
      this.error.set((err as Error).message);
    }
  }

  async loadAudit(page: number): Promise<void> {
    this.page.set(page);
    const q = this.action.trim() ? `&action=${encodeURIComponent(this.action.trim().toUpperCase())}` : '';
    this.audit.set(await this.api.get(`/api/governance/audit?page=${page}${q}`));
  }
}
