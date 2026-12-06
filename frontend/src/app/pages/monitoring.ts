import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { DatePipe, DecimalPipe } from '@angular/common';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { ApiService } from '../core/api.service';
import { BarChart, BarDatum } from '../shared/charts';
import { Empty, ErrorBanner, Loading, PageHeader, Stat, StatusChip } from '../shared/ui';

@Component({
  selector: 'ca-monitoring',
  imports: [DatePipe, DecimalPipe, RouterLink, MatButtonModule, MatIconModule, BarChart, PageHeader, Stat, StatusChip, ErrorBanner, Loading, Empty],
  template: `
    <ca-page-header title="Agent monitoring" subtitle="Outcomes, durations, tool usage, retries and approvals across workflow runs (last 7 days).">
      <button mat-stroked-button (click)="load()"><mat-icon>refresh</mat-icon> Refresh</button>
    </ca-page-header>
    <ca-loading [active]="loading()" />
    <ca-error [message]="error()" />
    @if (m(); as m) {
      <div class="grid-4">
        <ca-stat label="Runs" [value]="m.runs" />
        <ca-stat label="Success rate" [value]="(m.successRate * 100 | number: '1.0-1') + '%'" />
        <ca-stat label="Duration p50 / p95" [value]="(m.p50DurationMs / 1000 | number: '1.1-1') + ' / ' + (m.p95DurationMs / 1000 | number: '1.1-1') + ' s'" />
        <ca-stat label="Approvals" [value]="m.approvalsRequested" [hint]="m.pendingApprovals + ' pending'" />
      </div>
      <div class="grid-2" style="margin-top:16px">
        <section class="panel"><ca-bar-chart title="Tool calls" [data]="toolBars()" /></section>
        <section class="panel"><ca-bar-chart title="Runs by workflow" [data]="workflowBars()" /></section>
      </div>
      <div class="grid-2" style="margin-top:16px">
        <section class="panel">
          <h2>Per-agent outcomes</h2>
          <table class="data"><thead><tr><th>Agent</th><th class="num">Completed</th><th class="num">Failed</th><th class="num">Retries / fallbacks</th></tr></thead>
            <tbody>@for (a of m.perAgent; track a.agent) { <tr><td>{{ a.agent }}</td><td class="num">{{ a.completed }}</td><td class="num">{{ a.failed }}</td><td class="num">{{ a.retriesOrFallbacks }}</td></tr> }</tbody></table>
        </section>
        <section class="panel">
          <h2>Recent failures</h2>
          @for (f of m.recentFailures; track f.id) {
            <div class="fail"><a [routerLink]="['/agents/runs', f.id]">{{ f.workflow }}</a> <ca-status [label]="f.status" /> <span class="muted small">{{ f.startedAt | date: 'short' }}</span><div class="small">{{ f.error }}</div></div>
          } @empty { <ca-empty text="No failed runs" icon="task_alt" /> }
        </section>
      </div>
    }
  `,
  styles: `.small { font-size: 12px; } .fail { padding: 8px 0; border-bottom: 1px solid var(--grid); }`,
})
export class MonitoringPage implements OnInit {
  private readonly api = inject(ApiService);
  readonly m = signal<any>(null);
  readonly loading = signal(false);
  readonly error = signal<string | null>(null);
  readonly toolBars = computed<BarDatum[]>(() => Object.entries(this.m()?.toolCalls ?? {}).map(([label, value]) => ({ label, value: value as number, slot: 1 })).sort((a, b) => b.value - a.value));
  readonly workflowBars = computed<BarDatum[]>(() => Object.entries(this.m()?.byWorkflow ?? {}).map(([label, value]) => ({ label, value: value as number, slot: 3 })).sort((a, b) => b.value - a.value));

  ngOnInit(): void {
    this.load();
  }

  async load(): Promise<void> {
    this.loading.set(true);
    try {
      this.m.set(await this.api.get('/api/monitoring/agents?days=7'));
    } catch (e) {
      this.error.set((e as Error).message);
    } finally {
      this.loading.set(false);
    }
  }
}
