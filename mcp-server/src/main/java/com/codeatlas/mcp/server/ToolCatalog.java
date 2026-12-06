package com.codeatlas.mcp.server;

import java.util.List;
import java.util.Map;

/** Tool definitions advertised through tools/list (JSON Schema input descriptions). */
public final class ToolCatalog {

    private ToolCatalog() {
    }

    private static Map<String, Object> schema(Map<String, Object> props, List<String> required) {
        return Map.of("type", "object", "properties", props, "required", required);
    }

    private static Map<String, Object> str(String d) {
        return Map.of("type", "string", "description", d);
    }

    public static final List<Map<String, Object>> TOOLS = List.of(
            Map.of("name", "search_codebase",
                    "description", "Hybrid (BM25 + vector + reranking) search over source code indexed in CodeAtlas.",
                    "inputSchema", schema(Map.of("query", str("What to look for"), "k", Map.of("type", "integer", "minimum", 1, "maximum", 10),
                            "strategy", Map.of("type", "string", "enum", List.of("BM25", "VECTOR", "HYBRID", "HYBRID_RERANK"))), List.of("query"))),
            Map.of("name", "search_documentation",
                    "description", "Hybrid search over documents indexed in CodeAtlas; results include chunk ids for citation.",
                    "inputSchema", schema(Map.of("query", str("Question or keywords"), "k", Map.of("type", "integer", "minimum", 1, "maximum", 10)), List.of("query"))),
            Map.of("name", "analyse_github_issue",
                    "description", "Classify a GitHub issue (type, severity, labels), find likely duplicates and related documentation. Read-only.",
                    "inputSchema", schema(Map.of("repo", str("owner/name"), "number", Map.of("type", "integer")), List.of("number"))),
            Map.of("name", "review_pull_request",
                    "description", "Review a pull request (by repo+number) or a raw unified diff: static security rules plus model review. Read-only.",
                    "inputSchema", schema(Map.of("repo", str("owner/name"), "number", Map.of("type", "integer"), "diff", str("Unified diff text")), List.of())),
            Map.of("name", "generate_test_cases",
                    "description", "Generate unit tests for an indexed file (fileId) or for provided source (path + content). Tests are returned, never run.",
                    "inputSchema", schema(Map.of("fileId", str("Indexed file id"), "path", str("File name"), "content", str("Source code")), List.of())),
            Map.of("name", "query_project_database",
                    "description", "Read-only named queries over project metadata. No SQL accepted.",
                    "inputSchema", schema(Map.of("query", Map.of("type", "string", "enum", List.of("documents", "repositories", "files", "agent_runs", "usage_summary")),
                            "repositoryId", str("Required for query=files")), List.of("query"))));
}
