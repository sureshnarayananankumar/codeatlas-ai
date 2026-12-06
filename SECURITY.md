# Security policy

## Reporting a vulnerability
Please report vulnerabilities privately through GitHub's **Security > Report a vulnerability** on this repository.
Do not open public issues for security problems. You will get an acknowledgement within 5 working days.

## Supported versions
Only the latest `main` is supported.

## Security design (summary)
| Area | Control |
|---|---|
| Authentication | HS256 JWT (30 min access / 12 h refresh, type-checked); personal API tokens stored as SHA-256 hashes and capped at DEVELOPER rights; login lockout after 5 failures; constant-time password check for unknown accounts |
| Authorisation | RBAC (`DEMO`, `VIEWER`, `DEVELOPER`, `MAINTAINER`, `ADMIN`); every query is scoped to the caller's tenant id |
| Secrets | Provider keys and GitHub tokens encrypted with AES-256-GCM (random IV); masked in responses; redacted from logs, traces, audit entries, stored documents and prompts |
| AI safety | Prompt-injection detector on user input and on tool/retrieved content; sources fenced as untrusted data; per-agent tool allow-lists; human approval for every side-effecting tool; step, tool-call, token, depth and time budgets; agents cannot invoke the supervisor |
| Network | SSRF guard for every user-supplied URL (https only, no credentials, DNS-resolved private/link-local/metadata ranges blocked); GitHub hosts fixed |
| Code execution | Generated code and tests are returned as text and are never executed on the application host |
| Abuse | Per-user/IP rate limiting (Redis optional), demo quotas, monthly token budgets, idempotency keys for agent runs |
| Supply chain | Trivy and npm audit in CI; Dependabot-compatible manifests; dependency review on pull requests |
| GitHub | Read-only by default; write requires an admin-enabled connection, a non-demo tenant and per-action approval; the demo tenant never writes |

The public demo uses synthetic data only. Never upload confidential material to it.
