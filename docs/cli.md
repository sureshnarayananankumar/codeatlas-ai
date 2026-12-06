# Developer CLI (`codeatlas`)

## Install
```bash
sh developer-cli/install.sh                # builds with Maven and links ~/.local/bin/codeatlas (Java 21 required)
codeatlas init --api-url https://<api>    # token prompt is hidden; config saved to ~/.codeatlas/config.json (0600)
```
`CODEATLAS_API_URL` and `CODEATLAS_TOKEN` override the file, which is useful in CI.

## Commands
| Command | Description |
|---|---|
| `codeatlas index ./service` | Zips source files (skips `.git`, `node_modules`, build output, `.env`, keys; 200 KB per file, 150 files) and indexes them |
| `codeatlas index owner/repo [--ref main]` | Indexes a public GitHub repository (read-only) |
| `codeatlas search "query" [--code] [--strategy HYBRID_RERANK] [-k 5]` | Ranked results with stage timings |
| `codeatlas explain File.java [--question "..."]` | Line-referenced explanation |
| `codeatlas review [--staged] [--diff file]` | Static rules plus model review. **Exit code 3** on HIGH/CRITICAL findings (pre-commit friendly) |
| `codeatlas test File.java` | Generated unit tests printed to stdout |
| `codeatlas agent run issue-triage --input number=5` | Starts a workflow and streams its trace; exit 0 only on success |

Pre-commit hook example: `.git/hooks/pre-commit` → `codeatlas review --staged`.
