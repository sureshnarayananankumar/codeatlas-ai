# MCP server

A Model Context Protocol server written in plain Java (JDK only).

- **Transports:** STDIO (newline-delimited JSON-RPC, logs to stderr) and Streamable HTTP (`POST /mcp`, `Mcp-Session-Id` sessions,
  `202` for notifications, Origin validation against DNS rebinding, binds to `127.0.0.1` by default).
- **Protocol versions:** negotiates `2025-06-18`, `2025-03-26`, `2024-11-05`.
- **Tools:** `search_codebase`, `search_documentation`, `analyse_github_issue`, `review_pull_request`, `generate_test_cases`,
  `query_project_database`. All are read-only, and tool errors are returned in-band (`isError: true`).
- **Auth:** calls the CodeAtlas API with a personal token (`CODEATLAS_TOKEN`). Tenant isolation, quotas and audit apply.

```bash
mvn -B -pl mcp-server -am package
CODEATLAS_API_URL=https://<api> CODEATLAS_TOKEN=ca_... java -jar mcp-server/target/codeatlas-mcp-server.jar --stdio
java -jar mcp-server/target/codeatlas-mcp-server.jar --http --port 8090      # http://127.0.0.1:8090/mcp
```

Claude Desktop (`claude_desktop_config.json`):
```json
{ "mcpServers": { "codeatlas": { "command": "java",
  "args": ["-jar", "/abs/path/codeatlas-mcp-server.jar", "--stdio"],
  "env": { "CODEATLAS_API_URL": "https://<api>", "CODEATLAS_TOKEN": "ca_..." } } } }
```

`query_project_database` accepts only named queries (`documents`, `repositories`, `files`, `agent_runs`, `usage_summary`). SQL text is never executed.
