import { Component, OnInit, inject, signal } from '@angular/core';
import { DatePipe, DecimalPipe, JsonPipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatTabsModule } from '@angular/material/tabs';
import { ApiService } from '../core/api.service';
import { AuthService } from '../core/auth.service';
import { Empty, ErrorBanner, Loading, PageHeader, StatusChip } from '../shared/ui';

@Component({
  selector: 'ca-agents',
  imports: [DatePipe, DecimalPipe, JsonPipe, FormsModule, RouterLink, MatButtonModule, MatIconModule, MatFormFieldModule, MatInputModule, MatSelectModule, MatTabsModule,
    PageHeader, StatusChip, ErrorBanner, Loading, Empty],
  template: `
    <ca-page-header title="Autonomous agent centre"
      subtitle="Supervisor-orchestrated workflows over eight specialised agents. Every tool is allow-listed per agent, runs have step/token/time budgets, and side effects need human approval." />
    <ca-error [message]="error()" />
    <mat-tab-group animationDuration="0">
      <mat-tab label="Run a workflow">
        <div class="grid-2 pad">
          <section class="panel">
            <h2>Start</h2>
            <mat-form-field appearance="outline"><mat-label>Workflow</mat-label>
              <mat-select [(ngModel)]="workflow" (selectionChange)="inputs = {}">
                @for (w of catalog()?.workflows ?? []; track w.id) { <mat-option [value]="w.id">{{ w.title }}</mat-option> }
              </mat-select></mat-form-field>
            @if (selected(); as w) {
              <p class="muted">{{ w.description }}</p>
              <p class="small">Agents: @for (a of w.agents; track $index) { <span class="tag">{{ a }}</span> }</p>
              @if (w.requiredInputs.includes('number')) {
                <mat-form-field appearance="outline"><mat-label>{{ workflow === 'pr-review' ? 'Pull request number (demo: 7)' : 'Issue number (demo: 1-8)' }}</mat-label>
                  <input matInput type="number" [(ngModel)]="inputs.number" /></mat-form-field>
              }
              @if (w.requiredInputs.includes('question')) {
                <mat-form-field appearance="outline"><mat-label>Question</mat-label><input matInput [(ngModel)]="inputs.question" /></mat-form-field>
              }
              <button mat-flat-button (click)="start()" [disabled]="starting()"><mat-icon>play_arrow</mat-icon> Start run</button>
            }
          </section>
          <section class="panel">
            <h2>Pending approvals</h2>
            @for (a of approvals(); track a.id) {
              <div class="approval">
                <div><strong>{{ a.agent }}</strong> wants to <span class="tag">{{ a.action }}</span> <a [routerLink]="['/agents/runs', a.runId]">view run</a></div>
                <pre class="block small">{{ a.details | json }}</pre>
              </div>
            } @empty { <ca-empty text="Nothing waiting for approval" icon="task_alt" /> }
          </section>
        </div>
      </mat-tab>
      <mat-tab label="Runs">
        <div class="panel pad scroll-x">
          <div class="row"><button mat-stroked-button (click)="load()"><mat-icon>refresh</mat-icon> Refresh</button></div>
          <ca-loading [active]="loading()" />
          <table class="data">
            <thead><tr><th>Workflow</th><th>Status</th><th>Started</th><th class="num">Duration</th><th class="num">Steps</th><th class="num">Tool calls</th><th class="num">Tokens</th></tr></thead>
            <tbody>@for (r of runs(); track r.id) {
              <tr class="clickable" [routerLink]="['/agents/runs', r.id]"><td>{{ r.goal }}</td><td><ca-status [label]="r.status" /></td><td>{{ r.startedAt | date: 'short' }}</td>
                <td class="num">{{ r.durationMs ? (r.durationMs / 1000 | number: '1.1-1') + ' s' : '-' }}</td><td class="num">{{ r.steps }}</td><td class="num">{{ r.toolCalls }}</td><td class="num">{{ r.totalTokens | number }}</td></tr>
            } @empty { <tr><td colspan="7"><ca-empty text="No runs yet" icon="smart_toy" /></td></tr> }</tbody>
          </table>
        </div>
      </mat-tab>
      <mat-tab label="Agents & tools">
        <div class="pad grid-2">
          <section class="panel">
            <h2>Agents</h2>
            @for (a of catalog()?.agents ?? []; track a.name) {
              <div class="agent"><strong>{{ a.title }}</strong> <span class="muted mono small">{{ a.name }}</span><div class="muted">{{ a.description }}</div>
                <div>@for (t of a.tools; track t) { <span class="tag mono">{{ t }}</span> } @empty { <span class="muted small">no tools: orchestrates other agents</span> }</div></div>
            }
          </section>
          <section class="panel">
            <h2>Tools</h2>
            <table class="data"><thead><tr><th>Tool</th><th>Description</th><th>Approval</th></tr></thead>
              <tbody>@for (t of catalog()?.tools ?? []; track t.name) {
                <tr><td class="mono">{{ t.name }}</td><td>{{ t.description }}<div class="muted mono small">{{ t.args }}</div></td><td>@if (t.requiresApproval) { <ca-status label="required" /> }</td></tr>
              }</tbody></table>
          </section>
        </div>
      </mat-tab>
    </mat-tab-group>
  `,
  styles: `.pad { margin-top: 12px; } .small { font-size: 12px; } .approval, .agent { padding: 10px 0; border-bottom: 1px solid var(--grid); }`,
})
export class AgentsPage implements OnInit {
  private readonly api = inject(ApiService);
  private readonly router = inject(Router);
  readonly auth = inject(AuthService);
  readonly catalog = signal<any>(null);
  readonly runs = signal<any[]>([]);
  readonly approvals = signal<any[]>([]);
  readonly loading = signal(false);
  readonly starting = signal(false);
  readonly error = signal<string | null>(null);
  workflow = 'security-review';
  inputs: any = {};

  selected() {
    return (this.catalog()?.workflows ?? []).find((w: any) => w.id === this.workflow);
  }

  async ngOnInit(): Promise<void> {
    try {
      this.catalog.set(await this.api.get('/api/agents'));
    } catch (e) {
      this.error.set((e as Error).message);
    }
    await this.load();
  }

  async load(): Promise<void> {
    this.loading.set(true);
    try {
      const [r, a] = await Promise.all([this.api.get<any[]>('/api/agents/runs'), this.api.get<any[]>('/api/agents/approvals')]);
      this.runs.set(r);
      this.approvals.set(a);
    } catch (e) {
      this.error.set((e as Error).message);
    } finally {
      this.loading.set(false);
    }
  }

  async start(): Promise<void> {
    this.starting.set(true);
    this.error.set(null);
    try {
      const run = await this.api.post<any>('/api/agents/runs', { workflow: this.workflow, inputs: this.inputs }, { 'Idempotency-Key': crypto.randomUUID() });
      await this.router.navigate(['/agents/runs', run.id]);
    } catch (e) {
      this.error.set((e as Error).message);
    } finally {
      this.starting.set(false);
    }
  }
}
