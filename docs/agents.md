# Agents

| Agent | Allowed tools |
|---|---|
| Issue Triage | `fetch_issue`, `list_open_issues`, `classify_issue`, `search_documentation`, `post_issue_comment`*, `add_issue_labels`* |
| Repository Analysis | `repo_overview`, `read_file`, `search_codebase` |
| Code Review | `fetch_pull_request`, `read_file`, `search_codebase`, `search_documentation` |
| Security Review | `scan_repository`, `read_file`, `fetch_pull_request` |
| Test Generation | `read_file`, `generate_test_skeleton`, `search_codebase`, `repo_overview` |
| Documentation | `repo_overview`, `read_file`, `search_documentation`, `search_codebase` |
| RAG Knowledge | `search_documentation`, `search_codebase` |
| Supervisor | none. It plans, verifies, retries and falls back, and cannot be scheduled by another agent |

\* side-effecting: blocked until a human approves (the approval times out after 15 minutes and counts as rejected).

## Runtime
- **Protocol:** a provider-neutral JSON loop (`{"action":"tool"...}` / `{"action":"final"...}`) that works with every gateway provider.
  Malformed output gets up to two correction prompts.
- **Untrusted content:** tool output is wrapped in `<tool_output>`, screened by the prompt-injection detector, and neutralised line by line when suspicious.
- **Plans:** built from `WorkflowCatalog` templates and validated (known agents only, no supervisor steps, dependencies must point backwards, bounded size).
- **Shared state and memory:** a per-run blackboard (`output:<step>`) and redacted memory notes passed to dependent steps.
- **Reliability:** each step gets 3 attempts. The second is a retry; the third uses the agent's deterministic summariser over its tool results,
  so the output stays grounded even when no model is reachable. Downstream steps are skipped when a dependency fails.
- **Budgets:** steps, tool calls, tokens, delegation depth and wall-clock timeout per run, plus concurrent runs per tenant and demo daily quotas.
- **Observability:** every event is persisted (`agent_run_events`), streamed over SSE, and optionally published to Kafka.
  The Agent Monitoring page aggregates outcomes, tool usage, retries and approvals.
- **Idempotency:** an `Idempotency-Key` header on `POST /api/agents/runs` returns the original run when repeated.

## Workflows
`issue-triage`, `repo-analysis`, `pr-review`, `security-review`, `test-generation`, `documentation`, `knowledge-question`, `full-review`.
