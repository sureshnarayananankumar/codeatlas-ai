import { Component } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { RouterLink } from '@angular/router';
import { config } from '../core/config';
import { PageHeader } from '../shared/ui';

@Component({
  selector: 'ca-cli-docs',
  imports: [PageHeader, RouterLink, MatButtonModule],
  template: `
    <ca-page-header title="Developer CLI" subtitle="codeatlas brings search, explanations, reviews, test generation and agent runs to your terminal. Java 21, no other runtime dependencies." />
    <div class="grid-2">
      <section class="panel">
        <h2>Install</h2>
        <pre class="block">git clone https://github.com/sureshnarayananankumar/codeatlas-ai
cd codeatlas-ai
sh developer-cli/install.sh        # builds and links ~/.local/bin/codeatlas</pre>
        <h2 style="margin-top:16px">Authenticate</h2>
        <p class="muted">Create a token on the <a routerLink="/settings">Settings</a> page (tokens never exceed DEVELOPER rights), then:</p>
        <pre class="block">codeatlas init --api-url {{ api }}
# paste the ca_... token when prompted (input hidden); stored in ~/.codeatlas/config.json (chmod 600)</pre>
      </section>
      <section class="panel">
        <h2>Commands</h2>
        <table class="data"><tbody>
          @for (c of commands; track c[0]) { <tr><td class="mono">{{ c[0] }}</td><td>{{ c[1] }}</td></tr> }
        </tbody></table>
      </section>
    </div>
    <section class="panel" style="margin-top:16px">
      <h2>Examples</h2>
      <pre class="block">$ codeatlas search "how do we rotate database credentials?" -k 3
$ codeatlas index ./my-service              # zips source files (skips .env, keys, node_modules, build output)
$ codeatlas review --staged                 # exits 3 when HIGH/CRITICAL findings exist - usable as a pre-commit hook
$ codeatlas test src/main/java/com/acme/PriceCalculator.java > PriceCalculatorTest.java
$ codeatlas agent run issue-triage --input number=5   # streams the execution trace until done</pre>
    </section>
  `,
})
export class CliDocsPage {
  readonly api = config().apiUrl;
  readonly commands = [
    ['codeatlas init', 'Save API URL and personal access token'],
    ['codeatlas index <path|owner/repo>', 'Index a local project or a public GitHub repository'],
    ['codeatlas search "<q>" [--code]', 'Hybrid search over docs (or code) with ranked results'],
    ['codeatlas explain <file>', 'Explain a local source file'],
    ['codeatlas review [--diff F | --staged]', 'Static rules + model review of a diff'],
    ['codeatlas test <file>', 'Generate unit tests (printed, never executed remotely)'],
    ['codeatlas agent run <workflow>', 'Start a workflow and stream its trace'],
  ];
}

@Component({
  selector: 'ca-api-docs',
  imports: [PageHeader, MatButtonModule, MatIconModule],
  template: `
    <ca-page-header title="API" subtitle="OpenAPI 3 specification generated from the Spring Boot controllers.">
      <a mat-flat-button [href]="api + '/swagger-ui.html'" target="_blank" rel="noopener"><mat-icon>open_in_new</mat-icon> Swagger UI</a>
      <a mat-stroked-button [href]="api + '/v3/api-docs'" target="_blank" rel="noopener">OpenAPI JSON</a>
    </ca-page-header>
    <section class="panel">
      <h2>Authentication</h2>
      <pre class="block">POST {{ api }}/api/auth/login      {{ '{' }}"email": "...", "password": "..."{{ '}' }}  ->  accessToken (30 min), refreshToken (12 h)
Authorization: Bearer &lt;accessToken | ca_ personal token&gt;
Errors: RFC 9457 problem+json with traceId · 429 includes Retry-After · Idempotency-Key supported on POST /api/agents/runs</pre>
    </section>
    <section class="panel" style="margin-top:16px">
      <h2>Main endpoints</h2>
      <table class="data"><tbody>@for (e of endpoints; track e[0]) { <tr><td class="mono">{{ e[0] }}</td><td>{{ e[1] }}</td></tr> }</tbody></table>
    </section>
  `,
})
export class ApiDocsPage {
  readonly api = config().apiUrl;
  readonly endpoints = [
    ['POST /api/gateway/chat · /chat/stream', 'Provider-agnostic chat; structured output (schema), tools, SSE streaming'],
    ['GET|PUT /api/gateway/providers', 'Provider settings (admin), health checks, prices, benchmark'],
    ['POST /api/documents (multipart)', 'Ingest PDF/DOCX/TXT/MD/code'],
    ['POST /api/rag/search · /ask · /compare', 'Retrieval with strategy selection, cited answers, strategy comparison'],
    ['POST /api/chat/conversations/{id}/messages', 'Streaming AI workspace replies (optionally grounded)'],
    ['POST /api/code/repos · /search · /explain', 'Code intelligence'],
    ['GET /api/github/issues', 'Issues (synthetic in the demo tenant)'],
    ['POST /api/agents/runs · GET /runs/{id}/stream', 'Start workflows, live SSE trace, approvals'],
    ['POST /api/mcp/tools/{tool}', 'Built-in MCP tools over REST'],
    ['GET /api/eval/benchmarks/retrieval · POST /api/eval/runs', 'Published benchmark and live evaluation'],
    ['GET /api/analytics/usage · /api/monitoring/agents', 'Usage, cost and agent monitoring'],
    ['GET /api/governance/audit · /policies', 'Audit log and effective security policies'],
  ];
}
