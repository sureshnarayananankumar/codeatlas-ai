import { Component, OnInit, inject, signal } from '@angular/core';
import { DatePipe, KeyValuePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatTabsModule } from '@angular/material/tabs';
import { ApiService } from '../core/api.service';
import { AuthService } from '../core/auth.service';
import { Markdown } from '../shared/markdown';
import { BarChart, BarDatum } from '../shared/charts';
import { Empty, ErrorBanner, Loading, PageHeader, StatusChip } from '../shared/ui';

@Component({
  selector: 'ca-code',
  imports: [DatePipe, KeyValuePipe, FormsModule, MatButtonModule, MatIconModule, MatFormFieldModule, MatInputModule, MatTabsModule, Markdown, BarChart, PageHeader,
    StatusChip, ErrorBanner, Loading, Empty],
  template: `
    <ca-page-header title="Code intelligence"
      subtitle="Index public GitHub repositories (read-only zipball) or uploaded projects; search code semantically, inspect symbols, run the static scanner and ask for explanations." />
    @if (auth.hasRole('DEVELOPER')) {
      <section class="panel">
        <div class="row">
          <mat-form-field appearance="outline" subscriptSizing="dynamic" style="flex:1;min-width:240px"><mat-label>Public GitHub repository (owner/name)</mat-label>
            <input matInput [(ngModel)]="repoName" placeholder="spring-projects/spring-petclinic" /></mat-form-field>
          <button mat-flat-button (click)="importRepo()" [disabled]="busy() || !repoName"><mat-icon>download</mat-icon> Index repository</button>
          <span class="muted">or</span>
          <input type="file" accept=".zip" #zip (change)="uploadZip(zip.files)" />
        </div>
      </section>
    }
    <ca-loading [active]="busy()" />
    <ca-error [message]="error()" />
    <div class="layout">
      <aside class="panel">
        <h2>Repositories</h2>
        @for (r of repos(); track r.id) {
          <div class="repo" [class.active]="r.id === repo()?.id" (click)="select(r)">
            <strong>{{ r.fullName }}</strong><div class="muted small">{{ r.fileCount }} files · {{ r.source }} · <ca-status [label]="r.status" /></div>
          </div>
        } @empty { <ca-empty text="No repositories indexed" icon="code" /> }
      </aside>
      <section class="panel main">
        @if (repo(); as r) {
          <mat-tab-group animationDuration="0">
            <mat-tab label="Overview">
              @if (overview(); as o) {
                <div class="grid-2 pad">
                  <div class="kv">
                    <div>Files</div><div>{{ o.files }}</div><div>Symbols</div><div>{{ o.symbols }}</div>
                    <div>Entry points</div><div>@for (e of o.entryPoints; track e) { <span class="tag mono">{{ e }}</span> }</div>
                    <div>Top level</div><div>@for (t of o.topLevel | keyvalue; track t.key) { <span class="tag">{{ t.key }} ({{ t.value }})</span> }</div>
                    <div>Indexed</div><div>{{ o.indexedAt | date: 'medium' }}</div>
                  </div>
                  <ca-bar-chart title="Lines by language" [data]="langBars()" />
                </div>
              }
            </mat-tab>
            <mat-tab label="Files">
              <div class="files pad">
                <div class="tree">@for (f of files(); track f.id) { <div class="file" [class.active]="f.id === file()?.id" (click)="openFile(f)"><span class="mono">{{ f.path }}</span></div> }</div>
                <div class="viewer">
                  @if (file(); as f) {
                    <div class="row"><strong class="mono">{{ f.path }}</strong><span class="spacer"></span>
                      <button mat-stroked-button (click)="explain()" [disabled]="explaining()"><mat-icon>psychology</mat-icon> Explain</button></div>
                    @if (f.findings.length) { <div class="findings">@for (x of f.findings; track $index) { <div><ca-status [label]="x.severity" /> line {{ x.line }}: {{ x.message }} <span class="muted">{{ x.cwe }}</span></div> }</div> }
                    <div class="symbols">@for (s of f.symbols; track $index) { <span class="tag mono">{{ s.kind }} {{ s.name }}:{{ s.line }}</span> }</div>
                    <pre class="block code">{{ f.content }}</pre>
                    <ca-loading [active]="explaining()" />
                    @if (explanation()) { <div class="panel"><ca-markdown [text]="explanation()" /></div> }
                  } @else { <ca-empty text="Select a file" icon="draft" /> }
                </div>
              </div>
            </mat-tab>
            <mat-tab label="Security scan">
              <div class="pad">
                <button mat-flat-button (click)="scan()"><mat-icon>security</mat-icon> Run scanner</button>
                @if (scanResult(); as s) {
                  <div class="row" style="margin:12px 0">@for (k of s.bySeverity | keyvalue; track k.key) { <span class="tag">{{ k.key }}: {{ k.value }}</span> }</div>
                  <table class="data"><thead><tr><th>Severity</th><th>Rule</th><th>Location</th><th>Message</th><th>Snippet</th></tr></thead>
                    <tbody>@for (f of s.findings; track $index) {
                      <tr><td><ca-status [label]="f.severity" /></td><td>{{ f.ruleId }}<div class="muted small">{{ f.cwe }}</div></td><td class="mono small">{{ f.file }}:{{ f.line }}</td><td>{{ f.message }}</td><td class="mono small">{{ f.snippet }}</td></tr>
                    }</tbody></table>
                }
              </div>
            </mat-tab>
          </mat-tab-group>
        } @else { <ca-empty text="Select a repository" icon="folder_open" /> }
        <h2 style="margin-top:20px">Semantic code search</h2>
        <form class="row" (ngSubmit)="search()">
          <mat-form-field appearance="outline" subscriptSizing="dynamic" style="flex:1"><mat-label>Search code (e.g. "where is the rollback implemented?")</mat-label>
            <input matInput name="q" [(ngModel)]="query" /></mat-form-field>
          <button mat-flat-button type="submit" [disabled]="!query.trim()">Search</button>
        </form>
        @for (h of hits(); track h.chunkId) {
          <div class="hit"><strong class="mono">{{ h.title }}</strong> <span class="muted small">{{ h.section }} · score {{ h.score }}</span><pre class="block small">{{ h.text }}</pre></div>
        }
      </section>
    </div>
  `,
  styles: `
    .layout { display: grid; grid-template-columns: 280px 1fr; gap: 16px; margin-top: 16px; } .small { font-size: 12px; }
    .repo { padding: 10px; border-radius: 8px; cursor: pointer; } .repo:hover, .repo.active { background: var(--surface-2); }
    .pad { padding-top: 14px; } .files { display: grid; grid-template-columns: 260px 1fr; gap: 14px; }
    .tree { max-height: 560px; overflow: auto; font-size: 12.5px; } .file { padding: 4px 6px; border-radius: 6px; cursor: pointer; } .file:hover, .file.active { background: var(--surface-2); }
    .viewer { min-width: 0; display: flex; flex-direction: column; gap: 8px; } .code { max-height: 460px; }
    .findings { font-size: 13px; display: grid; gap: 4px; } .hit { margin: 10px 0; }
    @media (max-width: 1000px) { .layout, .files { grid-template-columns: 1fr; } }
  `,
})
export class CodePage implements OnInit {
  private readonly api = inject(ApiService);
  readonly auth = inject(AuthService);
  readonly repos = signal<any[]>([]);
  readonly repo = signal<any>(null);
  readonly overview = signal<any>(null);
  readonly langBars = signal<BarDatum[]>([]);
  readonly files = signal<any[]>([]);
  readonly file = signal<any>(null);
  readonly scanResult = signal<any>(null);
  readonly hits = signal<any[]>([]);
  readonly explanation = signal('');
  readonly explaining = signal(false);
  readonly busy = signal(false);
  readonly error = signal<string | null>(null);
  repoName = '';
  query = '';

  async ngOnInit(): Promise<void> {
    await this.load();
    if (this.repos().length) await this.select(this.repos()[0]);
  }

  async load(): Promise<void> {
    try {
      this.repos.set(await this.api.get<any[]>('/api/code/repos'));
    } catch (e) {
      this.error.set((e as Error).message);
    }
  }

  async select(r: any): Promise<void> {
    this.repo.set(r);
    this.file.set(null);
    this.scanResult.set(null);
    const [o, f] = await Promise.all([this.api.get<any>(`/api/code/repos/${r.id}/overview`), this.api.get<any[]>(`/api/code/repos/${r.id}/files`)]);
    this.overview.set(o);
    // language slot follows the language name, not its rank
    const slots: Record<string, number> = { Java: 1, TypeScript: 2, Python: 3, JavaScript: 4, Go: 5, Kotlin: 6, Markdown: 7 };
    this.langBars.set(Object.entries(o.languages ?? {}).map(([k, v]) => ({ label: k, value: v as number, slot: slots[k] ?? 8 })).sort((a, b) => b.value - a.value));
    this.files.set(f);
  }

  async run(fn: () => Promise<void>): Promise<void> {
    this.busy.set(true);
    this.error.set(null);
    try {
      await fn();
    } catch (e) {
      this.error.set((e as Error).message);
    } finally {
      this.busy.set(false);
    }
  }

  importRepo(): Promise<void> {
    return this.run(async () => {
      const r = await this.api.post<any>('/api/code/repos', { fullName: this.repoName.trim() });
      await this.load();
      await this.select(this.repos().find((x) => x.id === r.id));
    });
  }

  uploadZip(files: FileList | null): Promise<void> {
    const f = files?.[0];
    if (!f) return Promise.resolve();
    return this.run(async () => {
      await this.api.upload('/api/code/repos/upload', f);
      await this.load();
    });
  }

  async openFile(f: any): Promise<void> {
    this.explanation.set('');
    this.file.set(await this.api.get(`/api/code/files/${f.id}`));
  }

  async explain(): Promise<void> {
    this.explaining.set(true);
    try {
      const r = await this.api.post<any>('/api/code/explain', { fileId: this.file().id });
      this.explanation.set(r.explanation);
    } catch (e) {
      this.error.set((e as Error).message);
    } finally {
      this.explaining.set(false);
    }
  }

  scan(): Promise<void> {
    return this.run(async () => this.scanResult.set(await this.api.post(`/api/code/repos/${this.repo().id}/scan`)));
  }

  search(): Promise<void> {
    return this.run(async () => this.hits.set((await this.api.post<any>('/api/code/search', { query: this.query, strategy: 'HYBRID', k: 6 })).hits));
  }
}
