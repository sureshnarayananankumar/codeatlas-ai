import { Component, OnDestroy, OnInit, computed, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { MatTabsModule } from '@angular/material/tabs';
import { ApiService } from '../core/api.service';
import { BarChart, BarDatum } from '../shared/charts';
import { Empty, ErrorBanner, Loading, PageHeader, StatusChip } from '../shared/ui';

const SLOT: Record<string, number> = { BM25: 1, VECTOR: 2, HYBRID: 3, HYBRID_RERANK: 7 };
const LABEL: Record<string, string> = { BM25: 'BM25', VECTOR: 'Vector', HYBRID: 'Hybrid (RRF)', HYBRID_RERANK: 'Hybrid + rerank' };

@Component({
  selector: 'ca-evaluation',
  imports: [DatePipe, FormsModule, MatButtonModule, MatIconModule, MatSlideToggleModule, MatTabsModule, BarChart, PageHeader, StatusChip, ErrorBanner, Loading, Empty],
  template: `
    <ca-page-header title="RAG evaluation & benchmarking"
      subtitle="Every number here comes from a recorded run: the offline benchmark is produced in CI on a fixed synthetic dataset; live runs measure the deployed stack. Nothing is hand-entered." />
    <ca-error [message]="error()" />
    <mat-tab-group animationDuration="0">
      <mat-tab label="Published benchmark (CI)">
        <div class="pad stack">
          @if (bench(); as b) {
            <div class="banner">Generated {{ b.generatedAt | date: 'medium' }} · {{ b.dataset.documents }} documents, {{ b.dataset.chunks }} chunks, {{ b.dataset.queries }} labelled queries ·
              embedder <strong>{{ b.config.embedder }}</strong> · reranker <strong>{{ b.config.reranker }}</strong></div>
            <section class="panel scroll-x">
              <table class="data">
                <thead><tr><th>Strategy</th><th class="num">Recall&#64;5</th><th class="num">Precision&#64;5</th><th class="num">MRR</th><th class="num">nDCG&#64;10</th>
                  <th class="num">P50 ms</th><th class="num">P95 ms</th><th class="num">Context tokens (top 5)</th><th class="num">After compression</th></tr></thead>
                <tbody>@for (r of b.results; track r.strategy) {
                  <tr><td><strong>{{ label(r.strategy) }}</strong></td><td class="num">{{ r['recall@5'] }}</td><td class="num">{{ r['precision@5'] }}</td><td class="num">{{ r.mrr }}</td>
                    <td class="num">{{ r['ndcg@10'] }}</td><td class="num">{{ r.p50LatencyMs }}</td><td class="num">{{ r.p95LatencyMs }}</td><td class="num">{{ r.avgContextTokensTop5 }}</td><td class="num">{{ r.avgCompressedTokensTop5 }}</td></tr>
                }</tbody>
              </table>
              <p class="muted small">{{ b.config.latencyNote }} Precision&#64;5 is bounded at 0.2-0.4 because most queries have one or two relevant documents.</p>
            </section>
            <div class="grid-2">
              <section class="panel"><ca-bar-chart title="Recall@5 by strategy" [data]="metricBars('recall@5')" [decimals]="3" /></section>
              <section class="panel"><ca-bar-chart title="nDCG@10 by strategy" [data]="metricBars('ndcg@10')" [decimals]="3" /></section>
            </div>
            <section class="panel scroll-x">
              <h2>Recall&#64;5 by query type</h2>
              <table class="data"><thead><tr><th>Strategy</th>@for (t of queryTypes(); track t) { <th class="num">{{ t }}</th> }</tr></thead>
                <tbody>@for (r of b.results; track r.strategy) {
                  <tr><td>{{ label(r.strategy) }}</td>@for (t of queryTypes(); track t) { <td class="num">{{ r['recall@5ByQueryType'][t] }}</td> }</tr>
                }</tbody></table>
              @if (b.modelInference?.embedding?.queryEmbeddingP50Ms) {
                <p class="muted small">Model inference on {{ b.modelInference.embedding.hardware }}: query embedding p50 {{ b.modelInference.embedding.queryEmbeddingP50Ms }} ms /
                  p95 {{ b.modelInference.embedding.queryEmbeddingP95Ms }} ms; cross-encoder rerank of 20 candidates p50 {{ b.modelInference.rerank.rerankInferenceP50MsPerQuery }} ms.</p>
              }
              <p class="muted small">{{ b.answerQuality?.reason }}</p>
            </section>
          } @else if (!loading()) {
            <ca-empty text="The CI benchmark has not been published yet. Run the 'RAG benchmark' workflow in GitHub Actions." icon="science" />
          }
        </div>
      </mat-tab>
      <mat-tab label="Live evaluation">
        <div class="pad stack">
          <section class="panel">
            <h2>Evaluate the deployed stack</h2>
            <p class="muted">Runs the labelled queries through pgvector, the configured embedding provider and the LLM reranker. Optional LLM-as-judge scores answer
              faithfulness and relevancy, and checks citations against the labelled documents.</p>
            <div class="row">
              <mat-slide-toggle [(ngModel)]="judge">Judge answers with the configured model (uses more tokens)</mat-slide-toggle>
              <button mat-flat-button (click)="start()" [disabled]="running()"><mat-icon>science</mat-icon> Start live evaluation</button>
            </div>
          </section>
          <ca-loading [active]="running()" />
          @for (r of runs(); track r.id) {
            <section class="panel">
              <div class="row"><strong>{{ r.kind === 'MODEL_BENCH' ? 'Model benchmark' : 'Live RAG evaluation' }}</strong> <ca-status [label]="r.status" />
                <span class="muted small">{{ r.startedAt | date: 'medium' }}</span></div>
              @if (r.error) { <p class="small">{{ r.error }}</p> }
              @if (r.kind === 'RAG_LIVE' && r.results; as res) {
                <table class="data" style="margin-top:10px"><thead><tr><th>Strategy</th><th>Executed as</th><th class="num">Recall&#64;5</th><th class="num">Precision&#64;5</th><th class="num">MRR</th><th class="num">nDCG&#64;10</th><th class="num">P50 ms</th><th class="num">P95 ms</th></tr></thead>
                  <tbody>@for (s of res.retrieval; track s.strategy) {
                    <tr><td>{{ label(s.strategy) }}</td><td class="small">{{ s.executedAs.join(', ') }}</td><td class="num">{{ s['recall@5'] }}</td><td class="num">{{ s['precision@5'] }}</td><td class="num">{{ s.mrr }}</td><td class="num">{{ s['ndcg@10'] }}</td><td class="num">{{ s.p50LatencyMs }}</td><td class="num">{{ s.p95LatencyMs }}</td></tr>
                  }</tbody></table>
                <p class="muted small">{{ res.queries }} queries · {{ res.note }}</p>
                @if (res.answerQuality?.judge) {
                  <div class="grid-4">
                    <div class="card box"><div class="muted small">Faithfulness</div><strong>{{ res.answerQuality.faithfulness }}</strong></div>
                    <div class="card box"><div class="muted small">Answer relevancy</div><strong>{{ res.answerQuality.answerRelevancy }}</strong></div>
                    <div class="card box"><div class="muted small">Citation precision</div><strong>{{ res.answerQuality.citationPrecision }}</strong></div>
                    <div class="card box"><div class="muted small">Citation recall</div><strong>{{ res.answerQuality.citationRecall }}</strong></div>
                  </div>
                  <p class="muted small">Judge: {{ res.answerQuality.judge }} on {{ res.answerQuality.queries }} answers · avg {{ res.answerQuality.avgTokensPerAnswer }} tokens per answer (LLM-as-judge, not human ratings).</p>
                }
              }
              @if (r.kind === 'MODEL_BENCH' && r.results; as res) {
                <table class="data" style="margin-top:10px"><thead><tr><th>Provider</th><th class="num">Success</th><th class="num">p50 ms</th><th class="num">p95 ms</th><th class="num">Cost</th></tr></thead>
                  <tbody>@for (x of res.rows; track x.provider) { <tr><td>{{ x.provider }} <span class="muted small">{{ x.model }}</span></td><td class="num">{{ x.succeeded }}/{{ x.calls }}</td><td class="num">{{ x.p50LatencyMs }}</td><td class="num">{{ x.p95LatencyMs }}</td><td class="num">{{ x.priced ? '$' + x.totalCostUsd : 'unpriced' }}</td></tr> }</tbody></table>
              }
            </section>
          } @empty { <ca-empty text="No evaluation runs yet" icon="science" /> }
        </div>
      </mat-tab>
    </mat-tab-group>
  `,
  styles: `.pad { margin-top: 12px; } .small { font-size: 12px; } .box { padding: 12px 14px; }`,
})
export class EvaluationPage implements OnInit, OnDestroy {
  private readonly api = inject(ApiService);
  readonly bench = signal<any>(null);
  readonly runs = signal<any[]>([]);
  readonly loading = signal(true);
  readonly error = signal<string | null>(null);
  readonly running = computed(() => this.runs().some((r) => r.status === 'RUNNING'));
  judge = false;
  private timer?: ReturnType<typeof setInterval>;

  readonly queryTypes = computed(() => Object.keys(this.bench()?.results?.[0]?.['recall@5ByQueryType'] ?? {}));

  label(s: string): string {
    return LABEL[s] ?? s;
  }

  metricBars(metric: string): BarDatum[] {
    return (this.bench()?.results ?? []).map((r: any) => ({ label: LABEL[r.strategy], value: r[metric], slot: SLOT[r.strategy] }));
  }

  async ngOnInit(): Promise<void> {
    this.bench.set(await this.api.get('/api/eval/benchmarks/retrieval').catch(() => null));
    this.loading.set(false);
    await this.loadRuns();
    this.timer = setInterval(() => this.running() && this.loadRuns(), 3000);
  }

  ngOnDestroy(): void {
    clearInterval(this.timer);
  }

  async loadRuns(): Promise<void> {
    try {
      this.runs.set(await this.api.get<any[]>('/api/eval/runs'));
    } catch (e) {
      this.error.set((e as Error).message);
    }
  }

  async start(): Promise<void> {
    this.error.set(null);
    try {
      await this.api.post('/api/eval/runs', { maxQueries: 12, judge: this.judge });
      await this.loadRuns();
    } catch (e) {
      this.error.set((e as Error).message);
    }
  }
}
