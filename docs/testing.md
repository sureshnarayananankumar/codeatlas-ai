# Testing

| Suite | Tooling | What it covers |
|---|---|---|
| `ai-engine` | JUnit 5 | BM25 ranking, RRF maths, hybrid + rerank, chunking budgets, citations, compression, IR metrics vs hand-computed values, prompt-injection detection (incl. zero-width obfuscation), SSRF (metadata, private, localhost, credentials, ports), secret redaction, rate limiter, code scanner, JSON, agent tool loop, allow-list enforcement, approvals, retry, fallback, budget exhaustion, dependency skipping |
| `backend` unit | JUnit 5 | Provider wire formats against fake HTTP servers (OpenAI chat and streaming, Gemini thoughts and usage, Anthropic SSE, error mapping), SigV4 signature matched byte-for-byte with botocore, gateway retry/fallback/streaming rules, JWT tampering and expiry, AES-GCM, structured output validation |
| `backend` integration | Spring Boot test + MockMvc + **Testcontainers** (`pgvector/pgvector:pg16`) | Auth, RBAC (demo cannot reach admin), all four retrieval strategies on the seeded corpus, honest rerank degradation, prompt-injection blocking, SSRF rejection, tenant isolation, agent workflow end-to-end with fallback and idempotency, MCP query tool rejecting SQL |
| `mcp-server` | JUnit 5 | JSON-RPC handling, version negotiation, notifications, in-band tool errors, STDIO framing, Streamable HTTP sessions and Origin checks, backend client |
| `developer-cli` | JUnit 5 | init/search/review/index/agent against a fake API, exit codes, secret-file exclusion |
| `frontend` unit | Vitest | Markdown XSS escaping, SSE parser (split chunks, CRLF), charts, status chips, role checks |
| `frontend` e2e | Playwright | Login (good and bad), dashboard, RBAC navigation, cited answers, strategy comparison, live trace + approval, theme toggle. `e2e/live.spec.ts` runs the same journey against the deployment |

```bash
mvn -B verify                                   # all Java suites (Docker needed for Testcontainers)
cd frontend && npm run test:ci && npx playwright test
E2E_LIVE_URL=https://<site> npx playwright test e2e/live.spec.ts   # uses the one-click demo
```

<!-- TEST-REPORT:START -->
Latest report: [CI run #12](https://github.com/sureshnarayananankumar/codeatlas-ai/actions/runs/47800403693) on 2026-12-07, all green.

| Suite | Tool | Tests | Result |
|---|---|---|---|
| ai-engine: retrieval, metrics, agents, guardrails | JUnit 5 | 30 | 30 passed |
| backend: Testcontainers integration (Postgres 16 + pgvector, full Spring context) | JUnit 5, Spring Boot Test, Testcontainers | 11 | 11 passed |
| backend: provider adapters, gateway router (retry/fallback) | JUnit 5, Mockito | 12 | 12 passed |
| backend: security primitives, DB URL parsing, demo seeding | JUnit 5 | 10 | 10 passed |
| mcp-server: JSON-RPC protocol, STDIO + HTTP transports | JUnit 5 | 6 | 6 passed |
| developer-cli: commands and config | JUnit 5 | 6 | 6 passed |
| frontend: services and components | Vitest | 9 | 9 passed |
| frontend: UI journeys against a mocked API | Playwright | 8 | 8 passed |
| **Total** | | **92** | **92 passed, 0 failed** |

The live Playwright spec (`e2e/live.spec.ts`) is skipped in CI because it needs a deployment URL. Its journey (one-click
demo sign-in → cited RAG answer → evaluation page) was run by hand against the live deployment on 2026-12-07, and so was a
multi-agent issue-triage run through the human-approval gate. Screenshots are in `docs/screenshots/`.
<!-- TEST-REPORT:END -->
