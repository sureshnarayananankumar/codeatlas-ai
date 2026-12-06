import { Component, OnInit, inject, signal } from '@angular/core';
import { DatePipe, DecimalPipe } from '@angular/common';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { ApiService } from '../core/api.service';
import { Empty, ErrorBanner, Loading, PageHeader, Stat, StatusChip } from '../shared/ui';

@Component({
  selector: 'ca-dashboard',
  imports: [DatePipe, DecimalPipe, RouterLink, MatButtonModule, MatIconModule, PageHeader, Stat, StatusChip, Loading, ErrorBanner, Empty],
  template: `
    <ca-page-header title="Executive dashboard" subtitle="Knowledge base, agent activity, model usage and platform health for your organisation.">
      <button mat-stroked-button (click)="load()"><mat-icon>refresh</mat-icon> Refresh</button>
    </ca-page-header>
    <ca-loading [active]="loading()" />
    <ca-error [message]="error()" />
    @if (d(); as d) {
      <div class="grid-4">
        <ca-stat label="Documents" [value]="d.documents" [hint]="(d.chunks?.chunks ?? 0) + ' chunks indexed'" />
        <ca-stat label="Repositories" [value]="d.repositories" hint="Code indexed for search and agents" />
        <ca-stat label="Agent runs (7 days)" [value]="d.agentRuns7d" [hint]="'Success rate ' + ((d.agentSuccessRate7d ?? 0) * 100 | number: '1.0-0') + '%'" />
        <ca-stat label="Model calls (30 days)" [value]="d.usage30d?.calls ?? 0" [hint]="(d.usage30d?.inputTokens + d.usage30d?.outputTokens | number) + ' tokens · $' + (d.usage30d?.costUsd | number: '1.2-4')" />
      </div>
      <div class="grid-2" style="margin-top:16px">
        <section class="panel">
          <h2>Recent workflow runs</h2>
          @if (d.recentRuns?.length) {
            <table class="data">
              <thead><tr><th>Workflow</th><th>Status</th><th>Started</th><th class="num">Duration</th></tr></thead>
              <tbody>
                @for (r of d.recentRuns; track r.id) {
                  <tr class="clickable" [routerLink]="['/agents/runs', r.id]">
                    <td>{{ r.workflow }}</td><td><ca-status [label]="r.status" /></td>
                    <td>{{ r.startedAt | date: 'short' }}</td><td class="num">{{ r.durationMs ? (r.durationMs / 1000 | number: '1.1-1') + ' s' : '-' }}</td>
                  </tr>
                }
              </tbody>
            </table>
          } @else {
            <ca-empty text="No runs yet - start one in the Agent centre" icon="smart_toy" />
          }
          <a mat-button routerLink="/agents">Open agent centre</a>
        </section>
        <section class="panel">
          <h2>Model providers</h2>
          <table class="data">
            <thead><tr><th>Provider</th><th>Configured</th><th>Health</th></tr></thead>
            <tbody>
              @for (p of d.providers; track p.provider) {
                <tr><td>{{ p.provider }}</td><td><ca-status [label]="p.configured ? 'configured' : 'none'" /></td><td><ca-status [label]="p.health" /></td></tr>
              }
            </tbody>
          </table>
          <div class="row" style="margin-top:10px">
            <span class="muted">p50 latency {{ d.usage30d?.p50LatencyMs | number: '1.0-0' }} ms · p95 {{ d.usage30d?.p95LatencyMs | number: '1.0-0' }} ms ·
              {{ d.usage30d?.fallbacks }} fallbacks · {{ d.securityEvents }} security events</span>
          </div>
        </section>
      </div>
      <div class="grid-3" style="margin-top:16px">
        @for (q of quick; track q.path) {
          <a class="card quick" [routerLink]="q.path"><mat-icon>{{ q.icon }}</mat-icon><div><strong>{{ q.title }}</strong><div class="muted">{{ q.text }}</div></div></a>
        }
      </div>
    }
  `,
  styles: `.quick { display: flex; gap: 14px; padding: 16px; text-decoration: none; color: inherit; } .quick mat-icon { color: var(--series-1); } .quick:hover { border-color: var(--series-1); }`,
})
export class DashboardPage implements OnInit {
  private readonly api = inject(ApiService);
  readonly d = signal<any>(null);
  readonly loading = signal(false);
  readonly error = signal<string | null>(null);
  readonly quick = [
    { path: '/search', icon: 'manage_search', title: 'Ask the knowledge base', text: 'Hybrid search with citations' },
    { path: '/github', icon: 'merge', title: 'Triage a GitHub issue', text: 'Multi-agent analysis with approval' },
    { path: '/evaluation', icon: 'analytics', title: 'Compare retrieval strategies', text: 'Benchmarks and live evaluation' },
  ];

  ngOnInit(): void {
    this.load();
  }

  async load(): Promise<void> {
    this.loading.set(true);
    this.error.set(null);
    try {
      this.d.set(await this.api.get('/api/dashboard/summary'));
    } catch (e) {
      this.error.set((e as Error).message);
    } finally {
      this.loading.set(false);
    }
  }
}
