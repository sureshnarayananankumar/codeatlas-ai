import { Page, Route } from '@playwright/test';

/** Deterministic fake API so UI journeys are tested without a backend. */
export async function mockApi(page: Page, role: 'ADMIN' | 'DEMO' = 'DEMO'): Promise<void> {
  const user = { id: 'u1', email: 'demo@codeatlas.dev', displayName: 'Demo User', role, tenantId: 't1', organization: 'CodeAtlas Demo', demo: role === 'DEMO' };
  const json = (route: Route, body: unknown, status = 200) => route.fulfill({ status, contentType: 'application/json', body: JSON.stringify(body) });
  await page.route('**/config.json', (r) => json(r, { apiUrl: 'http://api.test' }));
  await page.route('http://api.test/**', async (route) => {
    const url = new URL(route.request().url());
    const p = url.pathname;
    const method = route.request().method();
    if (p === '/api/auth/demo') return json(route, { accessToken: 'a', refreshToken: 'r', expiresInSeconds: 1800, user });
    if (p === '/api/auth/login') {
      const b = route.request().postDataJSON();
      return b.password === 'demo-pass' ? json(route, { accessToken: 'a', refreshToken: 'r', expiresInSeconds: 1800, user }) : json(route, { detail: 'Invalid e-mail or password' }, 401);
    }
    if (p === '/api/dashboard/summary')
      return json(route, { documents: 30, repositories: 1, chunks: { chunks: 31, tokens: 9000 }, agentRuns7d: 2, agentSuccessRate7d: 1,
        usage30d: { calls: 12, inputTokens: 5000, outputTokens: 800, costUsd: 0.0035, p50LatencyMs: 900, p95LatencyMs: 2100, fallbacks: 0 },
        providers: [{ provider: 'gemini', configured: true, health: 'UP' }], securityEvents: 1,
        recentRuns: [{ id: 'run-1', workflow: 'issue-triage', status: 'SUCCEEDED', startedAt: '2026-12-06T10:00:00Z', durationMs: 8200 }] });
    if (p === '/api/rag/ask')
      return json(route, { answer: 'Run `nimbus rollback` from the release console [1].', citedCount: 1,
        citations: [{ number: 1, title: 'Rolling back a release', section: 'How to roll back', snippet: 'Run nimbus rollback --service <name>', cited: true },
          { number: 2, title: 'Feature flags', section: '', snippet: 'Flags...', cited: false }],
        retrieval: { executed: 'HYBRID_RERANK', stageMillis: { bm25: 1.2, vector: 30.5, total: 420 }, notes: ['Reranked by gemini/gemini-3.5-flash-lite'], hits: [] },
        context: { tokensBefore: 600, tokensAfterCompression: 310 }, usage: { provider: 'gemini', model: 'gemini-3.5-flash-lite', inputTokens: 700, outputTokens: 40, latencyMs: 1100 } });
    if (p === '/api/rag/compare')
      return json(route, { query: 'q', strategies: ['BM25', 'VECTOR', 'HYBRID', 'HYBRID_RERANK'].map((s) => ({ requested: s, executed: s, stageMillis: { total: 5 }, notes: [],
        hits: [{ chunkId: 'c1', documentId: 'd1', title: 'Rolling back a release' }, { chunkId: 'c2', documentId: 'd' + s, title: 'Doc ' + s }] })) });
    if (p === '/api/agents/runs/run-1')
      return json(route, { id: 'run-1', goal: 'GitHub issue triage', status: 'WAITING_APPROVAL', startedAt: new Date().toISOString(), totalTokens: 1200, toolCalls: 3,
        events: [
          { seq: 1, type: 'RUN_STARTED', agent: 'supervisor', message: 'Workflow issue-triage', at: new Date().toISOString(), data: {} },
          { seq: 2, type: 'PLAN_CREATED', agent: 'supervisor', message: '3 steps planned', at: new Date().toISOString(),
            data: { steps: [{ id: 'triage', agent: 'issue_triage', instruction: 'Classify' }, { id: 'knowledge', agent: 'rag_knowledge', instruction: 'Find docs' }] } },
          { seq: 3, type: 'AGENT_STARTED', agent: 'issue_triage', message: 'Classify', at: new Date().toISOString(), data: { step: 'triage' } },
          { seq: 4, type: 'TOOL_CALLED', agent: 'issue_triage', tool: 'classify_issue', message: 'Calling classify_issue', at: new Date().toISOString(), data: {} },
          { seq: 5, type: 'AGENT_COMPLETED', agent: 'issue_triage', message: 'Type: bug', at: new Date().toISOString(), durationMs: 900, data: { step: 'triage' } },
          { seq: 6, type: 'APPROVAL_REQUESTED', agent: 'issue_triage', tool: 'post_issue_comment', message: 'Approval required', at: new Date().toISOString(), data: {} },
        ],
        approvals: [{ id: 'ap-1', runId: 'run-1', agent: 'issue_triage', action: 'post_issue_comment', details: { body: 'Looks like a duplicate of #1' }, status: 'PENDING' }] });
    if (p === '/api/agents/approvals/ap-1' && method === 'POST') return json(route, { id: 'ap-1', status: 'APPROVED' });
    if (p.endsWith('/stream')) return route.fulfill({ status: 200, contentType: 'text/event-stream', body: 'event: end\ndata: {}\n\n' });
    return json(route, []);
  });
}

export async function login(page: Page): Promise<void> {
  await page.goto('/');
  await page.getByLabel('E-mail').fill('demo@codeatlas.dev');
  await page.getByLabel('Password', { exact: true }).fill('demo-pass');
  await page.getByRole('button', { name: 'Sign in' }).click();
  await page.getByRole('heading', { name: 'Executive dashboard' }).waitFor();
}
