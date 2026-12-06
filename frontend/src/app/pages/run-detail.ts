import { Component, OnDestroy, OnInit, computed, inject, input, signal } from '@angular/core';
import { DatePipe, DecimalPipe, JsonPipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { ApiService } from '../core/api.service';
import { AuthService } from '../core/auth.service';
import { config } from '../core/config';
import { Markdown } from '../shared/markdown';
import { ErrorBanner, PageHeader, StatusChip } from '../shared/ui';

const ICONS: Record<string, string> = {
  RUN_STARTED: 'rocket_launch', PLAN_CREATED: 'account_tree', AGENT_STARTED: 'play_circle', LLM_CALL: 'psychology', TOOL_CALLED: 'build',
  TOOL_RESULT: 'output', RETRIEVAL: 'manage_search', APPROVAL_REQUESTED: 'front_hand', APPROVAL_DECIDED: 'gavel', RETRY: 'replay',
  FALLBACK: 'alt_route', VERIFICATION: 'verified', AGENT_COMPLETED: 'check_circle', AGENT_FAILED: 'error', RUN_COMPLETED: 'flag', RUN_FAILED: 'report',
};

@Component({
  selector: 'ca-run-detail',
  imports: [DatePipe, DecimalPipe, JsonPipe, FormsModule, RouterLink, MatButtonModule, MatIconModule, MatFormFieldModule, MatInputModule, Markdown, PageHeader, StatusChip, ErrorBanner],
  template: `
    <ca-page-header [title]="run()?.goal ?? 'Workflow run'" [subtitle]="'Run ' + id() + (live() ? ' · live' : '')">
      <a mat-button routerLink="/agents"><mat-icon>arrow_back</mat-icon> Agent centre</a>
      @if (active()) { <button mat-stroked-button (click)="cancel()"><mat-icon>cancel</mat-icon> Cancel run</button> }
    </ca-page-header>
    <ca-error [message]="error()" />
    @if (run(); as r) {
      <div class="grid-4">
        <div class="card box"><div class="muted small">Status</div><ca-status [label]="r.status" /></div>
        <div class="card box"><div class="muted small">Duration</div><strong>{{ r.durationMs ? (r.durationMs / 1000 | number: '1.1-1') + ' s' : elapsed() + ' s' }}</strong></div>
        <div class="card box"><div class="muted small">Tool calls / steps</div><strong>{{ toolCalls() }} / {{ steps().length }}</strong></div>
        <div class="card box"><div class="muted small">Tokens</div><strong>{{ (r.totalTokens || tokens()) | number }}</strong></div>
      </div>
    }
    @for (a of pending(); track a.id) {
      <section class="panel approval">
        <h2><mat-icon>front_hand</mat-icon> Approval required: {{ a.agent }} → {{ a.action }}</h2>
        <pre class="block">{{ a.details | json }}</pre>
        <mat-form-field appearance="outline" subscriptSizing="dynamic"><mat-label>Comment (optional)</mat-label><input matInput [(ngModel)]="comment" /></mat-form-field>
        <div class="row">
          <button mat-flat-button (click)="decide(a, true)"><mat-icon>check</mat-icon> Approve</button>
          <button mat-stroked-button (click)="decide(a, false)"><mat-icon>close</mat-icon> Reject</button>
          @if (auth.user()?.demo) { <span class="muted small">Demo: approved actions are simulated and written to the audit log only.</span> }
        </div>
      </section>
    }
    <div class="layout">
      <section class="panel">
        <h2>Agents</h2>
        @for (s of steps(); track s.key) {
          <div class="step" [class]="'step ' + s.state">
            <mat-icon>{{ s.state === 'done' ? 'check_circle' : s.state === 'failed' ? 'error' : s.state === 'running' ? 'progress_activity' : 'radio_button_unchecked' }}</mat-icon>
            <div><strong>{{ s.agent }}</strong><div class="muted small">{{ s.instruction }}</div>
              @if (s.durationMs != null) { <div class="small">{{ s.durationMs | number }} ms</div> }</div>
          </div>
        } @empty { <p class="muted">Waiting for plan…</p> }
      </section>
      <section class="panel trace">
        <h2>Execution trace <span class="muted small">{{ events().length }} events</span></h2>
        @for (e of events(); track e.seq) {
          <div class="ev" [class]="'ev ' + e.type">
            <mat-icon>{{ icon(e.type) }}</mat-icon>
            <div class="body">
              <div><span class="type">{{ e.type }}</span> @if (e.agent) { <span class="tag">{{ e.agent }}</span> } @if (e.tool) { <span class="tag mono">{{ e.tool }}</span> }
                <span class="muted small">{{ e.at | date: 'HH:mm:ss.SSS' }} @if (e.durationMs != null) { · {{ e.durationMs }} ms }</span></div>
              <div class="msg">{{ e.message }}</div>
              @if (hasData(e)) { <details><summary class="small">details</summary><pre class="block small">{{ e.data | json }}</pre></details> }
            </div>
          </div>
        }
      </section>
    </div>
    @if (run()?.summary) {
      <section class="panel" style="margin-top:16px"><h2>Result</h2><ca-markdown [text]="run()!.summary" /></section>
    }
  `,
  styles: `
    .box { padding: 14px 16px; } .small { font-size: 12px; }
    .approval { margin-top: 16px; border-color: var(--series-4); } .approval h2 { display: flex; gap: 8px; align-items: center; }
    .layout { display: grid; grid-template-columns: 320px 1fr; gap: 16px; margin-top: 16px; }
    .step { display: flex; gap: 10px; padding: 10px 0; border-bottom: 1px solid var(--grid); }
    .step.done mat-icon { color: var(--status-good); } .step.failed mat-icon { color: var(--status-critical); } .step.running mat-icon { color: var(--series-1); animation: spin 1.2s linear infinite; }
    @keyframes spin { to { transform: rotate(360deg); } }
    .trace { max-height: 720px; overflow: auto; }
    .ev { display: flex; gap: 10px; padding: 8px 0; border-bottom: 1px solid var(--grid); }
    .ev mat-icon { color: var(--text-secondary); flex: none; } .ev .body { min-width: 0; flex: 1; }
    .type { font-weight: 600; font-size: 12px; letter-spacing: .03em; } .msg { white-space: pre-wrap; word-break: break-word; font-size: 13px; }
    .ev.AGENT_COMPLETED mat-icon, .ev.RUN_COMPLETED mat-icon { color: var(--status-good); } .ev.AGENT_FAILED mat-icon, .ev.RUN_FAILED mat-icon { color: var(--status-critical); }
    .ev.APPROVAL_REQUESTED mat-icon, .ev.RETRY mat-icon, .ev.FALLBACK mat-icon { color: var(--status-warning); } .ev.TOOL_CALLED mat-icon, .ev.RETRIEVAL mat-icon { color: var(--series-1); }
    @media (max-width: 1000px) { .layout { grid-template-columns: 1fr; } }
  `,
})
export class RunDetailPage implements OnInit, OnDestroy {
  private readonly api = inject(ApiService);
  readonly auth = inject(AuthService);
  readonly id = input.required<string>();
  readonly run = signal<any>(null);
  readonly events = signal<any[]>([]);
  readonly approvals = signal<any[]>([]);
  readonly error = signal<string | null>(null);
  readonly live = signal(false);
  readonly now = signal(Date.now());
  comment = '';
  private source?: EventSource;
  private timer?: ReturnType<typeof setInterval>;

  readonly active = computed(() => ['RUNNING', 'WAITING_APPROVAL'].includes(this.run()?.status));
  readonly pending = computed(() => this.approvals().filter((a) => a.status === 'PENDING'));
  readonly toolCalls = computed(() => this.events().filter((e) => e.type === 'TOOL_CALLED').length);
  readonly tokens = computed(() => this.events().filter((e) => e.type === 'LLM_CALL').reduce((s, e) => s + (e.data?.inputTokens ?? 0) + (e.data?.outputTokens ?? 0), 0));
  readonly elapsed = computed(() => (this.run() ? Math.max(0, Math.round((this.now() - Date.parse(this.run().startedAt)) / 1000)) : 0));
  readonly steps = computed(() => {
    const plan = this.events().find((e) => e.type === 'PLAN_CREATED')?.data?.steps ?? [];
    return plan.map((p: any) => {
      const evs = this.events().filter((e) => e.data?.step === p.id);
      const done = evs.find((e) => e.type === 'AGENT_COMPLETED');
      const failed = evs.find((e) => e.type === 'AGENT_FAILED');
      const started = evs.some((e) => e.type === 'AGENT_STARTED');
      return { key: p.id, agent: p.agent, instruction: p.instruction, state: done ? 'done' : failed ? 'failed' : started ? 'running' : 'pending',
        durationMs: (done ?? failed)?.durationMs ?? null };
    });
  });

  async ngOnInit(): Promise<void> {
    await this.refresh();
    this.connect();
    this.timer = setInterval(() => this.now.set(Date.now()), 1000);
  }

  ngOnDestroy(): void {
    this.source?.close();
    clearInterval(this.timer);
  }

  icon(t: string): string {
    return ICONS[t] ?? 'circle';
  }

  hasData(e: any): boolean {
    return e.data && Object.keys(e.data).length > 0;
  }

  async refresh(): Promise<void> {
    try {
      const r = await this.api.get<any>(`/api/agents/runs/${this.id()}`);
      this.run.set(r);
      this.merge(r.events ?? []);
      this.approvals.set(r.approvals ?? []);
    } catch (e) {
      this.error.set((e as Error).message);
    }
  }

  private merge(list: any[]): void {
    const map = new Map(this.events().map((e) => [e.seq, e]));
    list.forEach((e) => map.set(e.seq, e));
    this.events.set([...map.values()].sort((a, b) => a.seq - b.seq));
  }

  /** EventSource cannot send headers, so the short-lived access token travels as a query parameter on this one endpoint. */
  private connect(): void {
    if (!this.active()) return;
    const url = `${config().apiUrl}/api/agents/runs/${this.id()}/stream?access_token=${encodeURIComponent(this.auth.token() ?? '')}`;
    this.source = new EventSource(url);
    this.live.set(true);
    this.source.addEventListener('event', (m) => {
      const e = JSON.parse((m as MessageEvent).data);
      this.merge([e]);
      if (['APPROVAL_REQUESTED', 'APPROVAL_DECIDED'].includes(e.type)) this.refresh();
    });
    this.source.addEventListener('end', () => this.finish());
    this.source.onerror = () => this.finish();
  }

  private finish(): void {
    this.source?.close();
    this.live.set(false);
    this.refresh();
  }

  async decide(a: any, approve: boolean): Promise<void> {
    try {
      await this.api.post(`/api/agents/approvals/${a.id}`, { approve, comment: this.comment || null });
      this.comment = '';
      await this.refresh();
    } catch (e) {
      this.error.set((e as Error).message);
    }
  }

  async cancel(): Promise<void> {
    await this.api.post(`/api/agents/runs/${this.id()}/cancel`);
    setTimeout(() => this.refresh(), 800);
  }
}
