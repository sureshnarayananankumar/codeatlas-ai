import { Component, OnInit, inject, signal } from '@angular/core';
import { DatePipe, DecimalPipe, JsonPipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatTabsModule } from '@angular/material/tabs';
import { ApiService } from '../core/api.service';
import { AuthService } from '../core/auth.service';
import { ErrorBanner, Loading, PageHeader, StatusChip } from '../shared/ui';

@Component({
  selector: 'ca-providers',
  imports: [DatePipe, DecimalPipe, JsonPipe, FormsModule, MatButtonModule, MatIconModule, MatFormFieldModule, MatInputModule, MatSelectModule, MatSlideToggleModule,
    MatCheckboxModule, MatTabsModule, PageHeader, StatusChip, ErrorBanner, Loading],
  template: `
    <ca-page-header title="Universal model gateway"
      subtitle="Six providers behind one API with priority routing, retry, fallback, streaming, structured output and per-call token and cost accounting. Keys are encrypted server-side and never sent to the browser.">
      <button mat-stroked-button (click)="health()" [disabled]="busy()"><mat-icon>monitor_heart</mat-icon> Run health checks</button>
    </ca-page-header>
    <ca-loading [active]="busy()" />
    <ca-error [message]="error()" />
    <mat-tab-group animationDuration="0">
      <mat-tab label="Providers">
        <div class="panel tabpad scroll-x">
          <table class="data">
            <thead><tr><th>Provider</th><th>Source</th><th>Chat model</th><th>Embeddings</th><th>Key</th><th class="num">Priority</th><th>Health</th><th></th></tr></thead>
            <tbody>
              @for (p of providers(); track p.provider) {
                <tr>
                  <td><strong>{{ p.provider }}</strong> @if (p.supportsStreaming) { <span class="tag">stream</span> }</td>
                  <td><ca-status [label]="p.source" /></td>
                  <td class="mono">{{ p.chatModel }}</td>
                  <td class="mono">{{ p.supportsEmbeddings ? p.embeddingModel : '-' }}</td>
                  <td class="mono">{{ p.apiKeyHint ?? '-' }}</td>
                  <td class="num">{{ p.priority }}</td>
                  <td><ca-status [label]="p.health" /> @if (p.healthLatencyMs != null) { <span class="muted">{{ p.healthLatencyMs }} ms</span> }
                    @if (p.healthError) { <div class="muted small">{{ p.healthError }}</div> }</td>
                  <td>@if (auth.hasRole('ADMIN')) { <button mat-button (click)="edit(p)">Configure</button> }</td>
                </tr>
              }
            </tbody>
          </table>
          @if (!auth.hasRole('ADMIN')) { <p class="muted">Only administrators can change provider settings.</p> }
          @if (editing(); as e) {
            <form class="panel editor" (ngSubmit)="save()">
              <h2>Configure {{ e.provider }}</h2>
              <div class="grid-3">
                @if (e.provider !== 'ollama') {
                  <mat-form-field appearance="outline"><mat-label>{{ e.provider === 'bedrock' ? 'AWS access key id' : 'API key' }}</mat-label>
                    <input matInput type="password" name="apiKey" [(ngModel)]="form.apiKey" autocomplete="off" placeholder="Leave blank to keep current" /></mat-form-field>
                }
                @if (e.provider === 'bedrock') {
                  <mat-form-field appearance="outline"><mat-label>AWS secret access key</mat-label>
                    <input matInput type="password" name="secretKey" [(ngModel)]="form.secretKey" autocomplete="off" /></mat-form-field>
                  <mat-form-field appearance="outline"><mat-label>Region</mat-label><input matInput name="region" [(ngModel)]="form.region" /></mat-form-field>
                }
                <mat-form-field appearance="outline"><mat-label>Base URL {{ e.provider === 'ollama' ? '(e.g. http://ollama:11434/v1)' : '(optional)' }}</mat-label>
                  <input matInput name="baseUrl" [(ngModel)]="form.baseUrl" /></mat-form-field>
                <mat-form-field appearance="outline"><mat-label>Chat model</mat-label><input matInput name="chatModel" [(ngModel)]="form.chatModel" /></mat-form-field>
                <mat-form-field appearance="outline"><mat-label>Embedding model</mat-label><input matInput name="embeddingModel" [(ngModel)]="form.embeddingModel" /></mat-form-field>
                <mat-form-field appearance="outline"><mat-label>Priority (lower first)</mat-label><input matInput type="number" name="priority" [(ngModel)]="form.priority" /></mat-form-field>
              </div>
              <mat-slide-toggle name="enabled" [(ngModel)]="form.enabled">Enabled</mat-slide-toggle>
              <div class="row" style="margin-top:12px">
                <button mat-flat-button type="submit">Save</button>
                <button mat-button type="button" (click)="editing.set(null)">Cancel</button>
                @if (e.source === 'tenant') { <button mat-button type="button" (click)="remove(e.provider)">Remove tenant override</button> }
              </div>
            </form>
          }
        </div>
      </mat-tab>
      <mat-tab label="Playground">
        <div class="panel tabpad stack">
          <div class="grid-3">
            <mat-form-field appearance="outline"><mat-label>Provider</mat-label>
              <mat-select [(ngModel)]="pg.provider"><mat-option value="">Automatic</mat-option>
                @for (p of configured(); track p) { <mat-option [value]="p">{{ p }}</mat-option> }</mat-select></mat-form-field>
            <mat-form-field appearance="outline"><mat-label>Mode</mat-label>
              <mat-select [(ngModel)]="pg.mode"><mat-option value="stream">Streaming text</mat-option><mat-option value="json">Structured output (JSON schema)</mat-option></mat-select></mat-form-field>
            <mat-form-field appearance="outline"><mat-label>Max tokens</mat-label><input matInput type="number" [(ngModel)]="pg.maxTokens" /></mat-form-field>
          </div>
          <mat-form-field appearance="outline"><mat-label>Prompt</mat-label><textarea matInput rows="3" [(ngModel)]="pg.prompt"></textarea></mat-form-field>
          @if (pg.mode === 'json') {
            <mat-form-field appearance="outline"><mat-label>JSON schema</mat-label><textarea matInput rows="5" class="mono" [(ngModel)]="pg.schema"></textarea></mat-form-field>
          }
          <div><button mat-flat-button (click)="run()" [disabled]="pgBusy() || !pg.prompt.trim()"><mat-icon>play_arrow</mat-icon> Run</button></div>
          @if (output()) { <pre class="block">{{ output() }}</pre> }
          @if (usage(); as u) {
            <div class="muted">{{ u.provider }}/{{ u.model }} · {{ u.inputTokens }} in / {{ u.outputTokens }} out · \${{ u.costUsd | number: '1.0-6' }} · {{ u.latencyMs }} ms
              @if (u.fallbackFrom) { · fell back from {{ u.fallbackFrom }} }</div>
            @if (u.attempts) { <pre class="block">{{ u.attempts | json }}</pre> }
          }
        </div>
      </mat-tab>
      <mat-tab label="Benchmark">
        <div class="panel tabpad stack">
          <p class="muted">Runs a fixed set of three prompts against each selected provider and measures real latency, tokens, cost and success. Results are stored as evaluation runs.</p>
          <div class="row">
            @for (p of configured(); track p) { <mat-checkbox [checked]="bench.has(p)" (change)="toggleBench(p)">{{ p }}</mat-checkbox> }
            <mat-form-field appearance="outline" subscriptSizing="dynamic" style="width:140px"><mat-label>Repeats</mat-label><input matInput type="number" min="1" max="5" [(ngModel)]="repeats" /></mat-form-field>
            <button mat-flat-button (click)="runBench()" [disabled]="benchBusy() || !bench.size"><mat-icon>speed</mat-icon> Run benchmark</button>
          </div>
          <ca-loading [active]="benchBusy()" />
          @if (benchRows().length) {
            <table class="data">
              <thead><tr><th>Provider</th><th>Model</th><th class="num">Success</th><th class="num">p50 ms</th><th class="num">p95 ms</th><th class="num">Avg in</th><th class="num">Avg out</th><th class="num">Cost</th><th>Errors</th></tr></thead>
              <tbody>@for (r of benchRows(); track r.provider) {
                <tr><td>{{ r.provider }}</td><td class="mono">{{ r.model }}</td><td class="num">{{ r.succeeded }}/{{ r.calls }}</td><td class="num">{{ r.p50LatencyMs }}</td><td class="num">{{ r.p95LatencyMs }}</td>
                  <td class="num">{{ r.avgInputTokens }}</td><td class="num">{{ r.avgOutputTokens }}</td><td class="num">{{ r.priced ? '$' + (r.totalCostUsd | number: '1.0-6') : 'unpriced' }}</td>
                  <td class="small">{{ r.errors.join('; ') }}</td></tr>
              }</tbody>
            </table>
          }
        </div>
      </mat-tab>
      <mat-tab label="Prices">
        <div class="panel tabpad">
          <p class="muted">USD per million tokens used for cost estimates. Only vendor-verified prices are seeded; models without a price are reported as "unpriced", never guessed.</p>
          <table class="data"><thead><tr><th>Provider</th><th>Model</th><th class="num">Input</th><th class="num">Output</th><th>Source</th><th>Updated</th></tr></thead>
            <tbody>@for (p of prices(); track p.id) {
              <tr><td>{{ p.provider }}</td><td class="mono">{{ p.model }}</td><td class="num">{{ p.inputPerMillion }}</td><td class="num">{{ p.outputPerMillion }}</td><td class="small">{{ p.source }}</td><td>{{ p.updatedAt | date: 'mediumDate' }}</td></tr>
            }</tbody></table>
        </div>
      </mat-tab>
    </mat-tab-group>
  `,
  styles: `.tabpad { margin-top: 12px; } .editor { margin-top: 16px; } .small { font-size: 12px; }`,
})
export class ProvidersPage implements OnInit {
  private readonly api = inject(ApiService);
  readonly auth = inject(AuthService);
  readonly providers = signal<any[]>([]);
  readonly configured = signal<string[]>([]);
  readonly prices = signal<any[]>([]);
  readonly busy = signal(false);
  readonly error = signal<string | null>(null);
  readonly editing = signal<any>(null);
  form: any = {};
  pg = { provider: '', mode: 'stream', maxTokens: 400, prompt: 'Explain reciprocal rank fusion in two sentences.',
    schema: '{\n  "type": "object",\n  "required": ["summary", "confidence"],\n  "properties": { "summary": {"type": "string"}, "confidence": {"type": "number"} }\n}' };
  readonly output = signal('');
  readonly usage = signal<any>(null);
  readonly pgBusy = signal(false);
  bench = new Set<string>();
  repeats = 1;
  readonly benchRows = signal<any[]>([]);
  readonly benchBusy = signal(false);

  ngOnInit(): void {
    this.load();
  }

  async load(): Promise<void> {
    this.busy.set(true);
    try {
      const [p, prices] = await Promise.all([this.api.get<any[]>('/api/gateway/providers'), this.api.get<any[]>('/api/gateway/prices')]);
      this.providers.set(p);
      this.configured.set(p.filter((x) => x.configured && x.enabled).map((x) => x.provider));
      this.prices.set(prices);
      if (!this.bench.size) this.configured().forEach((c) => this.bench.add(c));
    } catch (e) {
      this.error.set((e as Error).message);
    } finally {
      this.busy.set(false);
    }
  }

  async health(): Promise<void> {
    this.busy.set(true);
    try {
      await this.api.post('/api/gateway/providers/health');
      await this.load();
    } catch (e) {
      this.error.set((e as Error).message);
      this.busy.set(false);
    }
  }

  edit(p: any): void {
    this.form = { apiKey: '', secretKey: '', baseUrl: p.baseUrl ?? '', chatModel: p.chatModel ?? '', embeddingModel: p.embeddingModel ?? '', region: p.region ?? '', priority: p.priority, enabled: p.enabled || !p.configured };
    this.editing.set(p);
  }

  async save(): Promise<void> {
    try {
      await this.api.put(`/api/gateway/providers/${this.editing().provider}`, this.form);
      this.form = {};
      this.editing.set(null);
      await this.load();
    } catch (e) {
      this.error.set((e as Error).message);
    }
  }

  async remove(provider: string): Promise<void> {
    await this.api.delete(`/api/gateway/providers/${provider}`);
    this.editing.set(null);
    await this.load();
  }

  async run(): Promise<void> {
    this.pgBusy.set(true);
    this.output.set('');
    this.usage.set(null);
    this.error.set(null);
    const body: any = { provider: this.pg.provider || null, messages: [{ role: 'user', content: this.pg.prompt }], maxTokens: this.pg.maxTokens };
    try {
      if (this.pg.mode === 'json') {
        body.schema = JSON.parse(this.pg.schema);
        const r = await this.api.post<any>('/api/gateway/chat', body);
        this.output.set(JSON.stringify(r.structured, null, 2));
        this.usage.set(r);
      } else {
        await this.api.stream('/api/gateway/chat/stream', body, (ev, data) => {
          if (ev === 'delta') this.output.update((o) => o + data.text);
          if (ev === 'done') this.usage.set(data);
          if (ev === 'error') throw new Error(data.message);
        });
      }
    } catch (e) {
      this.error.set((e as Error).message);
    } finally {
      this.pgBusy.set(false);
    }
  }

  toggleBench(p: string): void {
    if (this.bench.has(p)) this.bench.delete(p);
    else this.bench.add(p);
  }

  async runBench(): Promise<void> {
    this.benchBusy.set(true);
    this.error.set(null);
    try {
      const r = await this.api.post<any>('/api/gateway/benchmark', { providers: [...this.bench], repeats: Math.max(1, Math.min(5, this.repeats)) });
      this.benchRows.set(r.rows);
    } catch (e) {
      this.error.set((e as Error).message);
    } finally {
      this.benchBusy.set(false);
    }
  }
}
