import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { DecimalPipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { ApiService } from '../core/api.service';
import { BarChart, BarDatum, LineChart, Point } from '../shared/charts';
import { ErrorBanner, Loading, PageHeader, Stat } from '../shared/ui';

const PROVIDER_SLOT: Record<string, number> = { gemini: 1, openai: 3, anthropic: 2, openrouter: 7, bedrock: 4, ollama: 6 };

@Component({
  selector: 'ca-analytics',
  imports: [DecimalPipe, FormsModule, MatButtonToggleModule, BarChart, LineChart, PageHeader, Stat, ErrorBanner, Loading],
  template: `
    <ca-page-header title="AI usage & cost analytics" subtitle="Every gateway call is metered: tokens, latency, success, fallbacks and estimated cost from verified prices.">
      <mat-button-toggle-group [(ngModel)]="days" (change)="load()" aria-label="Time range">
        <mat-button-toggle [value]="7">7 days</mat-button-toggle><mat-button-toggle [value]="30">30 days</mat-button-toggle><mat-button-toggle [value]="90">90 days</mat-button-toggle>
      </mat-button-toggle-group>
    </ca-page-header>
    <ca-loading [active]="loading()" />
    <ca-error [message]="error()" />
    @if (u(); as u) {
      <div class="grid-4">
        <ca-stat label="Model calls" [value]="(u.totals.calls | number) ?? ''" [hint]="u.totals.errors + ' errors · ' + u.totals.fallbacks + ' fallbacks'" />
        <ca-stat label="Tokens" [value]="(u.totals.inputTokens + u.totals.outputTokens | number) ?? ''" [hint]="(u.totals.inputTokens | number) + ' in / ' + (u.totals.outputTokens | number) + ' out'" />
        <ca-stat label="Estimated cost" [value]="'$' + (u.totals.costUsd | number: '1.2-4')" [hint]="u.unpricedModels.length ? u.unpricedModels.length + ' unpriced model(s)' : 'all models priced'" />
        <ca-stat label="Latency p50 / p95" [value]="(u.totals.p50LatencyMs | number: '1.0-0') + ' / ' + (u.totals.p95LatencyMs | number: '1.0-0') + ' ms'" />
      </div>
      <div class="grid-2" style="margin-top:16px">
        <section class="panel"><ca-line-chart title="Tokens per day" unit="tokens" [data]="tokenSeries()" /></section>
        <section class="panel"><ca-line-chart title="Cost per day (USD)" unit="USD" [decimals]="4" [data]="costSeries()" /></section>
      </div>
      <div class="grid-2" style="margin-top:16px">
        <section class="panel"><ca-bar-chart title="Calls by provider" [data]="providerBars()" /></section>
        <section class="panel"><ca-bar-chart title="Tokens by feature" [data]="featureBars()" /></section>
      </div>
      <section class="panel" style="margin-top:16px">
        <h2>Monthly budget</h2>
        <div class="budget"><div class="fill" [style.width.%]="min(100, u.budget.percent)"></div></div>
        <p class="muted">{{ u.budget.usedThisMonth | number }} of {{ u.budget.monthlyTokenBudget | number }} tokens ({{ u.budget.percent }}%). Calls are refused once the budget is exhausted.</p>
        <table class="data" style="margin-top:12px">
          <thead><tr><th>Model</th><th class="num">Calls</th><th class="num">Tokens</th><th class="num">Cost</th><th class="num">Error rate</th><th class="num">p95 ms</th></tr></thead>
          <tbody>@for (m of u.byModel; track m.key) {
            <tr><td class="mono">{{ m.key }}</td><td class="num">{{ m.calls }}</td><td class="num">{{ m.inputTokens + m.outputTokens | number }}</td><td class="num">\${{ m.costUsd | number: '1.2-6' }}</td>
              <td class="num">{{ m.errorRate * 100 | number: '1.0-1' }}%</td><td class="num">{{ m.p95LatencyMs | number: '1.0-0' }}</td></tr>
          }</tbody>
        </table>
      </section>
    }
  `,
  styles: `.budget { height: 12px; background: var(--grid); border-radius: 0 4px 4px 0; } .budget .fill { height: 12px; background: var(--series-1); border-radius: 0 4px 4px 0; }`,
})
export class AnalyticsPage implements OnInit {
  private readonly api = inject(ApiService);
  readonly u = signal<any>(null);
  readonly loading = signal(false);
  readonly error = signal<string | null>(null);
  days = 30;
  readonly min = Math.min;

  readonly tokenSeries = computed<Point[]>(() => Object.entries(this.u()?.daily ?? {}).map(([x, v]: [string, any]) => ({ x, y: v.tokens })));
  readonly costSeries = computed<Point[]>(() => Object.entries(this.u()?.daily ?? {}).map(([x, v]: [string, any]) => ({ x, y: v.costUsd })));
  readonly providerBars = computed<BarDatum[]>(() => (this.u()?.byProvider ?? []).map((p: any) => ({ label: p.key, value: p.calls, slot: PROVIDER_SLOT[p.key] ?? 8, note: `$${p.costUsd}` })));
  readonly featureBars = computed<BarDatum[]>(() =>
    (this.u()?.byFeature ?? []).map((f: any, i: number) => ({ label: f.key, value: f.inputTokens + f.outputTokens, slot: 1 })).sort((a: BarDatum, b: BarDatum) => b.value - a.value).slice(0, 10),
  );

  ngOnInit(): void {
    this.load();
  }

  async load(): Promise<void> {
    this.loading.set(true);
    this.error.set(null);
    try {
      this.u.set(await this.api.get(`/api/analytics/usage?days=${this.days}`));
    } catch (e) {
      this.error.set((e as Error).message);
    } finally {
      this.loading.set(false);
    }
  }
}
