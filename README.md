# CodeAtlas AI — Autonomous AI Engineering Intelligence Platform

Enterprise AI engineering platform featuring **advanced RAG**, **multi-agent AI**, **Spring Boot**, **Angular**, **MCP**,
**GitHub automation** and **AI evaluation**.

[![CI](https://github.com/sureshnarayananankumar/codeatlas-ai/actions/workflows/ci.yml/badge.svg)](https://github.com/sureshnarayananankumar/codeatlas-ai/actions/workflows/ci.yml)
[![Dependency security](https://github.com/sureshnarayananankumar/codeatlas-ai/actions/workflows/security.yml/badge.svg)](https://github.com/sureshnarayananankumar/codeatlas-ai/actions/workflows/security.yml)
[![RAG benchmark](https://github.com/sureshnarayananankumar/codeatlas-ai/actions/workflows/benchmark.yml/badge.svg)](https://github.com/sureshnarayananankumar/codeatlas-ai/actions/workflows/benchmark.yml)
![Java 21](https://img.shields.io/badge/Java-21-blue) ![Spring Boot 4.2](https://img.shields.io/badge/Spring%20Boot-4.2-6db33f) ![Angular 22](https://img.shields.io/badge/Angular-22-dd0031) ![License MIT](https://img.shields.io/badge/license-MIT-lightgrey)

<!-- LIVE-DEMO:START -->
### Live demo

| | |
|---|---|
| **App** | https://sureshnarayananankumar.github.io/codeatlas-ai/ |
| **API** | https://codeatlas-api-r0sv.onrender.com ([health](https://codeatlas-api-r0sv.onrender.com/actuator/health), [OpenAPI](https://codeatlas-api-r0sv.onrender.com/swagger-ui.html)) |
| **Sign in** | Click **Try the demo (no sign-up)**: a restricted `DEMO` role on synthetic data. There is no shared password. |

The demo account can search, ask questions and run agents. It cannot create API tokens, change providers, see
administration or write to GitHub: approved side effects are simulated and only recorded in the audit log.
The API runs on Render's free tier and sleeps when idle, so the first request can take about a minute.
Stack: Render (API, Docker) · Neon (PostgreSQL + pgvector) · GitHub Pages (frontend) · Google Gemini (`gemini-3.5-flash-lite`, `gemini-embedding-001`).

| Cited RAG answer | Agent run paused for human approval |
|---|---|
| ![RAG search](docs/screenshots/rag-search.jpg) | ![Agent approval](docs/screenshots/agent-approval.jpg) |
| **Completed multi-agent trace** | **RAG evaluation (CI benchmark)** |
| ![Agent trace](docs/screenshots/agent-trace.jpg) | ![RAG evaluation](docs/screenshots/rag-evaluation.jpg) |

Screenshots are taken from the deployed app on 2026-12-07.
<!-- LIVE-DEMO:END -->

---

## What it does

| Module | Highlights |
|---|---|
| **Universal model gateway** | Gemini, OpenAI, Anthropic Claude, OpenRouter, AWS Bedrock (SigV4) and Ollama behind one API. Priority routing, retries with backoff, fallback to the next provider, SSE streaming, schema-validated structured output with one repair pass, provider-neutral tool calling, health checks, token, cost and latency metering, and a model benchmark. Keys are stored AES-256-GCM encrypted and never reach the browser. |
| **Advanced RAG** | PDF and DOCX via Spring AI readers, plus TXT, Markdown and source code. Secret redaction and prompt-injection screening at ingest. Structure-aware chunking, pgvector HNSW and BM25 search, Reciprocal Rank Fusion, reranking, context compression, and validated `[n]` citations. |
| **RAG evaluation** | Reproducible CI benchmark (Recall@5, Precision@5, MRR, nDCG@10, P50/P95, tokens) that compares **BM25, vector, hybrid and hybrid + rerank**. A live evaluation runs against the deployed stack, with an LLM judge for faithfulness, answer relevancy and citation precision/recall. |
| **Agent centre** | Eight agents: Issue Triage, Repository Analysis, Code Review, Security Review, Test Generation, Documentation, RAG Knowledge and a Supervisor. Plans come from validated templates. Every agent has a tool allow-list. Runs have step, tool-call, token, depth and time budgets and include retry, deterministic fallback and output verification. Side effects need **human approval**. A live SSE execution trace shows each step. |
| **Code intelligence** | Index public GitHub repos (zipball, read-only) or uploaded zips. Hybrid code search, symbol extraction, a static security scanner with CWE mapping, and LLM explanations. |
| **GitHub automation** | Read-only by default. Write access needs an admin-enabled token, a non-demo tenant and per-action approval. |
| **MCP** | Zero-dependency Java MCP server over **STDIO and Streamable HTTP** with six tools: `search_codebase`, `search_documentation`, `analyse_github_issue`, `review_pull_request`, `generate_test_cases`, `query_project_database`. Plus a registry for external MCP servers that probes `tools/list` and is SSRF-checked. |
| **Developer CLI** | `codeatlas init / index / search / explain / review / test / agent run`. |
| **Governance** | JWT + RBAC + multi-tenancy, API tokens, rate limiting (Redis optional), audit log, security events, SSRF guard, secret redaction, idempotency keys, execution limits, per-tenant token budgets. |
| **Frontend** | Angular 22 + Angular Material 3, built on signals and zoneless change detection, with dark and light themes. Screens: executive dashboard, AI workspace, providers, documents, search, code, GitHub, agents and live traces, evaluation, MCP, CLI and API docs, usage and cost, monitoring, governance, administration. |

## Architecture

![Architecture](docs/diagrams/architecture.svg)

```mermaid
flowchart LR
  UI[Angular SPA] -->|REST + SSE| API
  CLI[codeatlas CLI] --> API
  MCPC[MCP clients] --> MCP[MCP server] --> API
  subgraph API[Spring Boot 4.2 API]
    GW[Model gateway] --- RAG[RAG engine] --- AG[Agent runtime] --- CI[Code intelligence]
  end
  API --> ENG[[ai-engine: retrieval, metrics, agents, guardrails]]
  API --> PG[(PostgreSQL + pgvector)]
  GW --> LLM[Gemini / OpenAI / Claude / OpenRouter / Bedrock / Ollama]
  CI --> GH[GitHub]
```

More diagrams are in `docs/diagrams/`: the [RAG pipeline](docs/diagrams/rag-pipeline.svg), the [agent workflow](docs/diagrams/agent-flow.svg) and the [ER diagram](docs/diagrams/er.svg). Design notes are in [docs/architecture.md](docs/architecture.md).

### Repository layout

```
frontend/        Angular 22 SPA (Material 3, signals, Vitest, Playwright)
backend/         Spring Boot 4.2 API (Security, Data JPA, Flyway, Spring AI readers, OpenAPI 3)
ai-engine/       Pure-Java core: retrieval, evaluation metrics, agent runtime, guardrails + benchmark scripts
mcp-server/      Java MCP server (STDIO + Streamable HTTP), JDK only
developer-cli/   codeatlas CLI, JDK only
database/        Postgres init (pgvector); schema migrations live in backend/src/main/resources/db/migration
docker/          Dockerfiles, nginx config, docker-compose stack (Postgres, Redis, Kafka, OpenSearch, Ollama)
deployment/      Render, Neon, GitHub Pages and AWS deployment guides
docs/            Architecture, RAG evaluation, agents, MCP, CLI, API, testing, diagrams
tests/           Benchmark dataset (synthetic) and published results
.github/workflows/  CI, dependency security, RAG benchmark, Pages deployment
```

## Technology stack

| Layer | Technology |
|---|---|
| Frontend | Angular 22.3, TypeScript 6, Angular Material/CDK 22, RxJS, Signals, Vitest, Playwright |
| Backend | Java 21 (virtual threads), Spring Boot 4.2.0, Spring Security 7, Spring Data JPA (Hibernate 7), Flyway, Spring AI 2.1 document readers, springdoc OpenAPI 3, Maven |
| AI | Gemini, OpenAI, Anthropic, OpenRouter, AWS Bedrock (Converse + SigV4), Ollama; sentence-transformers and a cross-encoder for the offline benchmark |
| Data | PostgreSQL 16 + pgvector (HNSW, cosine), BM25 (in-process or OpenSearch), Redis (rate limits), Kafka (agent event stream) |
| Infrastructure | Docker, Docker Compose, GitHub Actions, Render, Neon, GitHub Pages; AWS ECS task definition included |

> **Version note:** you asked for Spring AI 2.0.x. Spring AI **2.0.x is built against Spring Boot 4.1**, and **2.1.0 is the line built against Boot 4.2**, so this project uses Spring AI 2.1.0 (verified against the Spring AI release POMs).

## Quick start (local)

```bash
git clone https://github.com/sureshnarayananankumar/codeatlas-ai && cd codeatlas-ai
cp .env.example .env     # set JWT_SECRET, ENCRYPTION_KEY, ADMIN_PASSWORD, DEMO_PASSWORD, and optionally GEMINI_API_KEY
docker compose -f docker/docker-compose.yml --env-file .env up --build
# UI: http://localhost:8081   API: http://localhost:8080/swagger-ui.html
```

Without any provider key the platform still works. It uses a clearly labelled local lexical embedder, and the agents
take their deterministic, tool-grounded path. Add `--profile local-llm` to run **Ollama** locally, then configure it on the
*Model gateway* page.

Develop without Docker: `mvn -B install` (needs Docker for Testcontainers), then
`java -jar backend/target/codeatlas-backend.jar`, then `cd frontend && npm ci && npm start`.

## Benchmarks

<!-- BENCHMARK:START -->
Generated by `.github/workflows/benchmark.yml` (run on 2026-12-06) on the synthetic dataset in `tests/benchmarks/dataset`:
30 documents, 31 chunks, 46 hand-labelled queries. Embedder `sentence-transformers/all-MiniLM-L6-v2`, reranker
`cross-encoder/ms-marco-MiniLM-L-6-v2`. Raw output: [`tests/benchmarks/results/`](tests/benchmarks/results/).

| Strategy | Recall@5 | Precision@5 | MRR | nDCG@10 | P50 ms | P95 ms |
|---|---|---|---|---|---|---|
| BM25 | 0.870 | 0.209 | 0.810 | 0.842 | 0.025 | 0.047 |
| Vector | 0.978 | 0.235 | **0.921** | **0.937** | 0.023 | 0.030 |
| Hybrid (RRF) | **1.000** | **0.239** | 0.899 | 0.923 | 0.062 | 0.092 |
| Hybrid + rerank | 0.946 | 0.226 | 0.905 | 0.921 | 0.084 | 0.114 |

Latency is in-process retrieval only. Model inference is measured separately: query embedding P50 ≈ 9.8 ms, and
cross-encoder reranking of 20 candidates P50 ≈ 425 ms on a CI CPU.

**Reading the results honestly:** hybrid retrieval was the only strategy that found a relevant chunk in the top 5 for
every query. Vector search ranked best (MRR and nDCG). On this small dataset the general-purpose cross-encoder
*lowered* recall compared with plain hybrid, so reranking is optional in the platform rather than always on.
<!-- BENCHMARK:END -->

The methodology is in [docs/rag-evaluation.md](docs/rag-evaluation.md). No number in this repository is hand-entered.

## Documentation

- [Architecture](docs/architecture.md) · [RAG & evaluation](docs/rag-evaluation.md) · [Agents](docs/agents.md) · [MCP server](docs/mcp.md)
- [Developer CLI](docs/cli.md) · [API](docs/api.md) · [Testing](docs/testing.md) · [Deployment](deployment/README.md) · [Security](SECURITY.md)

## License

MIT © 2026 Suresh Kumar N
