# Architecture

## Principles
1. **The core is framework-free.** `ai-engine` (retrieval, metrics, agent runtime, guardrails) has no runtime dependencies,
   so the benchmark, the API, the MCP server and the CLI all run the *same* code and it can be unit-tested in milliseconds.
2. **Every model call goes through one gateway.** It handles routing, retries, fallback, quotas, budgets, structured output and metering. Agents,
   RAG, reranking, evaluation and the chat workspace never talk to a vendor SDK directly.
3. **Degrade honestly.** If a capability is unavailable, the response says so: `executed` vs `requested` strategy, notes such as
   "Reranker failed; showing fused order", or the agents' deterministic fallback path. A degraded result is never labelled as the requested one.
4. **Tenant isolation by construction.** Every repository method takes a tenant id from the authenticated principal. Background
   threads (agents, evaluation, streaming) carry an explicit `Caller` instead of relying on thread-local security context.

![Architecture](diagrams/architecture.svg)

## Backend modules (`backend/src/main/java/com/codeatlas`)
| Package | Responsibility |
|---|---|
| `security` | HS256 JWT, AES-GCM `CryptoService`, auth filter (JWT + `ca_` API tokens), rate-limit filter, `SecurityConfig` |
| `auth`, `tenant`, `admin` | Login with lockout, refresh, users and roles, API tokens, organisations, tenant creation, system status, demo seeder |
| `gateway` | `ModelGateway`, `ProviderService` (tenant settings over env defaults), `PricingService`, adapters in `gateway.provider` (plain Java) |
| `documents`, `rag` | Parsing (Spring AI PDF/Tika readers), ingestion, `ChunkStore` (pgvector + BM25 cache), `RetrievalService`, `LlmReranker`, `RagService`, chat workspace |
| `code`, `github` | Repository import (zipball / zip upload), symbols, scanner, GitHub client and service |
| `agents` | `AgentRegistry` (8 agents, allow-lists), `AgentToolbox` (12 tools), `WorkflowCatalog`, `AgentRunService`, approvals, SSE hub |
| `mcp` | MCP registry (probe via JSON-RPC `initialize` + `tools/list`), built-in tool implementations |
| `eval`, `analytics`, `audit` | Live evaluation and LLM judge, usage, cost and agent monitoring, audit log, security events, policies |

## Request flow: cited answer
![RAG pipeline](diagrams/rag-pipeline.svg)

## Request flow: agent workflow
![Agent flow](diagrams/agent-flow.svg)

## Data model
![ER diagram](diagrams/er.svg)

`document_chunks.embedding` is `vector(768)` with an HNSW cosine index, and `tsv` is a generated `tsvector`. Each chunk records
the **embedder** that produced it. Queries are embedded with that same embedder, and a mismatch is reported (re-embed from the Documents page).

## Optional infrastructure
| Component | When enabled | Purpose |
|---|---|---|
| Redis | `REDIS_ENABLED=true` | Cluster-wide fixed-window rate limits |
| Kafka | `KAFKA_ENABLED=true` | Agent run events published to `codeatlas.agent-events` |
| OpenSearch | `OPENSEARCH_URL` set | BM25 for corpora too large for the in-process index |
| Ollama | provider configured | Local models; the host must be in `ALLOWED_PRIVATE_HOSTS` |

The public demo runs without them to stay on free hosting. They are part of the Docker Compose stack.
