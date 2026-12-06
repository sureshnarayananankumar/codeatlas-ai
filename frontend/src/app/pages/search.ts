import { Component, inject, signal } from '@angular/core';
import { DecimalPipe, KeyValuePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { ApiService } from '../core/api.service';
import { Markdown } from '../shared/markdown';
import { ErrorBanner, Loading, PageHeader } from '../shared/ui';

@Component({
  selector: 'ca-search',
  imports: [DecimalPipe, KeyValuePipe, FormsModule, MatButtonModule, MatIconModule, MatFormFieldModule, MatInputModule, MatButtonToggleModule, Markdown, PageHeader, ErrorBanner, Loading],
  template: `
    <ca-page-header title="RAG search"
      subtitle="Ask a question for a cited answer, inspect raw retrieval, or compare BM25, vector, hybrid (RRF) and hybrid + reranking side by side." />
    <section class="panel">
      <form (ngSubmit)="go()" class="row">
        <mat-form-field appearance="outline" subscriptSizing="dynamic" class="q"><mat-label>Question</mat-label>
          <input matInput name="q" [(ngModel)]="query" maxlength="2000" /></mat-form-field>
        <mat-button-toggle-group name="mode" [(ngModel)]="mode" aria-label="Mode">
          <mat-button-toggle value="ask">Answer</mat-button-toggle><mat-button-toggle value="search">Retrieve</mat-button-toggle><mat-button-toggle value="compare">Compare</mat-button-toggle>
        </mat-button-toggle-group>
        @if (mode !== 'compare') {
          <mat-button-toggle-group name="strategy" [(ngModel)]="strategy" aria-label="Strategy">
            @for (s of strategies; track s) { <mat-button-toggle [value]="s">{{ label(s) }}</mat-button-toggle> }
          </mat-button-toggle-group>
        }
        <button mat-flat-button type="submit" [disabled]="busy() || !query.trim()"><mat-icon>search</mat-icon> Run</button>
      </form>
      <div class="row examples">
        <span class="muted">Try:</span>
        @for (e of examples; track e) { <button mat-stroked-button type="button" (click)="query = e; go()">{{ e }}</button> }
      </div>
    </section>
    <ca-loading [active]="busy()" />
    <ca-error [message]="error()" />

    @if (answer(); as a) {
      <div class="grid-2 res">
        <section class="panel">
          <h2>Answer</h2>
          <ca-markdown [text]="a.answer" />
          @if (a.usage) { <p class="muted small">{{ a.usage.provider }}/{{ a.usage.model }} · {{ a.usage.inputTokens }}→{{ a.usage.outputTokens }} tokens ·
            {{ a.usage.latencyMs | number }} ms · context compressed {{ a.context.tokensBefore }}→{{ a.context.tokensAfterCompression }} tokens</p> }
        </section>
        <section class="panel">
          <h2>Citations</h2>
          @for (c of a.citations; track c.number) {
            <div class="cite" [class.used]="c.cited">
              <div><strong>[{{ c.number }}] {{ c.title }}</strong> @if (c.cited) { <span class="tag">cited</span> } <span class="muted small">{{ c.section }}</span></div>
              <div class="small">{{ c.snippet }}</div>
            </div>
          }
          <p class="muted small">Retrieval: {{ a.retrieval.executed }} · {{ timings(a.retrieval.stageMillis) }}</p>
          @for (n of a.retrieval.notes; track n) { <div class="note small">{{ n }}</div> }
        </section>
      </div>
    }

    @if (hits(); as r) {
      <section class="panel res">
        <h2>{{ label(r.executed) }} results <span class="muted small">{{ timings(r.stageMillis) }}</span></h2>
        @for (n of r.notes; track n) { <div class="note small">{{ n }}</div> }
        @for (h of r.hits; track h.chunkId) {
          <div class="hit"><div><strong>{{ h.rank }}. {{ h.title }}</strong> <span class="muted small">{{ h.section }} · score {{ h.score }}</span></div><div class="small">{{ h.text }}</div></div>
        }
      </section>
    }

    @if (comparison(); as c) {
      <div class="cmp res">
        @for (s of c.strategies; track s.requested) {
          <section class="panel">
            <h2>{{ label(s.requested) }}</h2>
            <div class="muted small">executed as {{ label(s.executed) }} · total {{ s.stageMillis.total | number: '1.0-1' }} ms</div>
            @for (k of s.stageMillis | keyvalue; track k.key) { @if (k.key !== 'total') { <span class="tag">{{ k.key }} {{ k.value | number: '1.0-1' }} ms</span> } }
            @for (n of s.notes; track n) { <div class="note small">{{ n }}</div> }
            <ol>@for (h of s.hits; track h.chunkId) { <li [class.agree]="isConsensus(h.documentId)">{{ h.title }}</li> }</ol>
          </section>
        }
      </div>
      <p class="muted small">Highlighted documents appear in the top results of every strategy.</p>
    }
  `,
  styles: `
    .q { flex: 1; min-width: 280px; } .examples { margin-top: 10px; } .examples button { font-size: 12px; } .res { margin-top: 16px; }
    .small { font-size: 12px; } .cite { padding: 8px 0; border-bottom: 1px solid var(--grid); opacity: .75; } .cite.used { opacity: 1; }
    .hit { padding: 10px 0; border-bottom: 1px solid var(--grid); } .note { color: var(--status-warning); margin: 4px 0; }
    .cmp { display: grid; grid-template-columns: repeat(auto-fit, minmax(240px, 1fr)); gap: 14px; }
    ol { padding-left: 18px; margin: 10px 0 0; } li { padding: 3px 0; font-size: 13px; } li.agree { font-weight: 650; color: var(--series-1); }
  `,
})
export class SearchPage {
  private readonly api = inject(ApiService);
  readonly strategies = ['BM25', 'VECTOR', 'HYBRID', 'HYBRID_RERANK'];
  readonly examples = ['How do I undo a bad deployment quickly?', 'What HTTP status is returned when the rate limit is exceeded?', 'Which safeguards apply when an AI agent wants to open a pull request?'];
  query = '';
  mode: 'ask' | 'search' | 'compare' = 'ask';
  strategy = 'HYBRID_RERANK';
  readonly busy = signal(false);
  readonly error = signal<string | null>(null);
  readonly answer = signal<any>(null);
  readonly hits = signal<any>(null);
  readonly comparison = signal<any>(null);
  private consensus = new Set<string>();

  label(s: string): string {
    return ({ BM25: 'BM25', VECTOR: 'Vector', HYBRID: 'Hybrid (RRF)', HYBRID_RERANK: 'Hybrid + rerank' } as Record<string, string>)[s] ?? s;
  }

  timings(m: Record<string, number>): string {
    return Object.entries(m ?? {}).map(([k, v]) => `${k} ${v.toFixed(1)} ms`).join(' · ');
  }

  isConsensus(doc: string): boolean {
    return this.consensus.has(doc);
  }

  async go(): Promise<void> {
    if (!this.query.trim()) return;
    this.busy.set(true);
    this.error.set(null);
    this.answer.set(null);
    this.hits.set(null);
    this.comparison.set(null);
    const body = { query: this.query.trim(), strategy: this.strategy, k: 5 };
    try {
      if (this.mode === 'ask') this.answer.set(await this.api.post('/api/rag/ask', body));
      else if (this.mode === 'search') this.hits.set(await this.api.post('/api/rag/search', body));
      else {
        const c = await this.api.post<any>('/api/rag/compare', body);
        const sets = c.strategies.map((s: any) => new Set(s.hits.map((h: any) => h.documentId)));
        this.consensus = new Set([...(sets[0] ?? [])].filter((d) => sets.every((s: Set<unknown>) => s.has(d))) as string[]);
        this.comparison.set(c);
      }
    } catch (e) {
      this.error.set((e as Error).message);
    } finally {
      this.busy.set(false);
    }
  }
}
