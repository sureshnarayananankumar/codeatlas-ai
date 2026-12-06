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
E2E_LIVE_URL=https://<site> E2E_EMAIL=... E2E_PASSWORD=... npx playwright test e2e/live.spec.ts
```

<!-- TEST-REPORT:START -->
The latest execution report is in the CI run summary and the uploaded `java-test-reports` and `playwright-report` artifacts.
<!-- TEST-REPORT:END -->
