import { Component, OnInit, inject, signal } from '@angular/core';
import { JsonPipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { ApiService } from '../core/api.service';
import { AuthService } from '../core/auth.service';
import { ErrorBanner, Loading, PageHeader, StatusChip } from '../shared/ui';

@Component({
  selector: 'ca-mcp',
  imports: [JsonPipe, FormsModule, MatButtonModule, MatIconModule, MatFormFieldModule, MatInputModule, MatSelectModule, PageHeader, StatusChip, ErrorBanner, Loading],
  template: `
    <ca-page-header title="MCP server registry"
      subtitle="The built-in Java MCP server exposes six read-only tools over STDIO and Streamable HTTP. Register external MCP servers (HTTPS, SSRF-checked) to discover their tools." />
    <ca-error [message]="error()" />
    <div class="grid-2">
      <section class="panel">
        <h2>Servers</h2>
        @for (s of servers(); track s.id) {
          <div class="srv">
            <div class="row"><strong>{{ s.name }}</strong> <ca-status [label]="s.status" /> @if (s.builtin) { <span class="tag">built-in</span> }<span class="spacer"></span>
              @if (!s.builtin && auth.hasRole('MAINTAINER')) { <button mat-button (click)="probe(s)">Probe</button><button mat-button (click)="remove(s)">Remove</button> }</div>
            <div class="muted small">{{ s.description }}</div>
            <div class="small mono">{{ s.transport }} @if (s.endpoint) { · {{ s.endpoint }} } @if (s.command) { · {{ s.command }} }</div>
            <div>@for (t of s.tools ?? []; track t.name) { <span class="tag mono" [title]="t.description">{{ t.name }}</span> }</div>
          </div>
        }
        @if (auth.hasRole('MAINTAINER')) {
          <form class="stack" (ngSubmit)="register()" style="margin-top:12px">
            <div class="row">
              <mat-form-field appearance="outline" subscriptSizing="dynamic" style="width:180px"><mat-label>Name</mat-label><input matInput name="n" [(ngModel)]="name" /></mat-form-field>
              <mat-form-field appearance="outline" subscriptSizing="dynamic" style="flex:1"><mat-label>Streamable HTTP endpoint (https)</mat-label><input matInput name="e" [(ngModel)]="endpoint" /></mat-form-field>
              <button mat-flat-button type="submit" [disabled]="!name || !endpoint">Register</button>
            </div>
          </form>
        }
      </section>
      <section class="panel">
        <h2>Try a CodeAtlas tool</h2>
        <p class="muted small">Calls the same endpoint the MCP server uses, with your session's permissions.</p>
        <mat-form-field appearance="outline"><mat-label>Tool</mat-label>
          <mat-select [(ngModel)]="tool" (selectionChange)="args = samples[tool]">
            @for (t of toolNames; track t) { <mat-option [value]="t">{{ t }}</mat-option> }
          </mat-select></mat-form-field>
        <mat-form-field appearance="outline"><mat-label>Arguments (JSON)</mat-label><textarea matInput rows="4" class="mono" [(ngModel)]="args"></textarea></mat-form-field>
        <button mat-flat-button (click)="call()" [disabled]="busy()"><mat-icon>play_arrow</mat-icon> Call tool</button>
        <ca-loading [active]="busy()" />
        @if (result()) { <pre class="block" style="margin-top:12px">{{ result() | json }}</pre> }
      </section>
    </div>
    <section class="panel" style="margin-top:16px">
      <h2>Connect an MCP client</h2>
      <p class="muted">Create a personal API token under Settings, then add the server to your client (Claude Desktop, VS Code, etc.):</p>
      <pre class="block">{{ clientConfig }}</pre>
    </section>
  `,
  styles: `.small { font-size: 12px; } .srv { padding: 10px 0; border-bottom: 1px solid var(--grid); }`,
})
export class McpPage implements OnInit {
  private readonly api = inject(ApiService);
  readonly auth = inject(AuthService);
  readonly servers = signal<any[]>([]);
  readonly result = signal<any>(null);
  readonly busy = signal(false);
  readonly error = signal<string | null>(null);
  name = '';
  endpoint = '';
  readonly samples: Record<string, string> = {
    search_documentation: '{"query": "How long are audit logs kept?", "k": 3}',
    search_codebase: '{"query": "rollback to previous release", "k": 3}',
    analyse_github_issue: '{"repo": "orbit-demo/nimbus-deploy", "number": 5}',
    review_pull_request: '{"repo": "orbit-demo/nimbus-deploy", "number": 7}',
    generate_test_cases: '{"path": "Calc.java", "content": "public class Calc { public int add(int a, int b) { return a + b; } }"}',
    query_project_database: '{"query": "repositories"}',
  };
  readonly toolNames = Object.keys(this.samples);
  tool = 'search_documentation';
  args = this.samples['search_documentation'];
  readonly clientConfig = JSON.stringify({ mcpServers: { codeatlas: { command: 'java', args: ['-jar', '/path/to/codeatlas-mcp-server.jar', '--stdio'],
    env: { CODEATLAS_API_URL: '<your API URL>', CODEATLAS_TOKEN: 'ca_...' } } } }, null, 2);

  ngOnInit(): void {
    this.load();
  }

  async load(): Promise<void> {
    try {
      this.servers.set(await this.api.get<any[]>('/api/mcp/servers'));
    } catch (e) {
      this.error.set((e as Error).message);
    }
  }

  async register(): Promise<void> {
    this.error.set(null);
    try {
      await this.api.post('/api/mcp/servers', { name: this.name, endpoint: this.endpoint });
      this.name = this.endpoint = '';
      await this.load();
    } catch (e) {
      this.error.set((e as Error).message);
    }
  }

  async probe(s: any): Promise<void> {
    await this.api.post(`/api/mcp/servers/${s.id}/probe`);
    await this.load();
  }

  async remove(s: any): Promise<void> {
    await this.api.delete(`/api/mcp/servers/${s.id}`);
    await this.load();
  }

  async call(): Promise<void> {
    this.busy.set(true);
    this.error.set(null);
    this.result.set(null);
    try {
      this.result.set(await this.api.post(`/api/mcp/tools/${this.tool}`, JSON.parse(this.args || '{}')));
    } catch (e) {
      this.error.set((e as Error).message);
    } finally {
      this.busy.set(false);
    }
  }
}
