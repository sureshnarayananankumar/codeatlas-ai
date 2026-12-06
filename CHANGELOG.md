# Changelog

All notable changes to this project are documented here. Format: [Keep a Changelog](https://keepachangelog.com/), versioning: SemVer.

## [1.0.0] - 2026-12-06
### Added
- `ai-engine`: dependency-free retrieval core (structure-aware chunking, BM25, exact vector index, reciprocal rank fusion,
  reranking interface, context compression, citation validation), IR metrics, reproducible benchmark runner, agent runtime
  (supervisor, tool-calling agents, budgets, approvals, allow-lists) and guardrails (prompt-injection detector, SSRF guard,
  secret redactor, token-bucket limiter, static code scanner).
- Spring Boot 4.2 backend: JWT/RBAC multi-tenancy, universal model gateway (Gemini, OpenAI, Anthropic, OpenRouter, Ollama, AWS Bedrock)
  with streaming, structured output, tool calling, retry/fallback, health checks, cost tracking and benchmarking; document ingestion
  (Spring AI PDF/Tika readers); pgvector + BM25 hybrid search; RAG with citations; code intelligence; GitHub integration;
  eight agents and workflow orchestration with live SSE traces; MCP registry; live RAG evaluation; analytics; governance; admin.
- Java MCP server (STDIO + Streamable HTTP) exposing six tools.
- `codeatlas` developer CLI.
- Angular 22 + Material frontend with dark/light themes covering every module.
- Docker images, Docker Compose stack, GitHub Actions (CI, security, benchmark, Pages), Render blueprint.
