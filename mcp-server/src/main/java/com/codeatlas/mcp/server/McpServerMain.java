package com.codeatlas.mcp.server;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Entry point.
 * <pre>
 *   CODEATLAS_API_URL=https://api.example.com CODEATLAS_TOKEN=ca_... java -jar codeatlas-mcp-server.jar --stdio
 *   java -jar codeatlas-mcp-server.jar --http --port 8090 [--host 0.0.0.0]
 * </pre>
 */
public final class McpServerMain {

    private McpServerMain() {
    }

    public static void main(String[] args) throws Exception {
        String api = env("CODEATLAS_API_URL", "http://localhost:8080");
        String token = env("CODEATLAS_TOKEN", "");
        BackendClient client = new BackendClient(api, token);
        McpProtocol protocol = new McpProtocol(client::callTool);
        boolean http = Arrays.asList(args).contains("--http");
        if (http) {
            int port = Integer.parseInt(arg(args, "--port", env("PORT", "8090")));
            String host = arg(args, "--host", "127.0.0.1");
            Set<String> origins = Arrays.stream(env("MCP_ALLOWED_ORIGINS", "http://localhost").split(",")).map(String::trim).collect(Collectors.toSet());
            int bound = new HttpTransport(protocol, origins).start(host, port);
            System.err.println("CodeAtlas MCP server (Streamable HTTP) on http://" + host + ":" + bound + "/mcp -> " + api);
            Thread.currentThread().join();
        } else {
            System.err.println("CodeAtlas MCP server (STDIO) -> " + api);
            new StdioTransport(protocol).run(System.in, System.out);
        }
    }

    static String env(String k, String def) {
        String v = System.getenv(k);
        return v == null || v.isBlank() ? def : v;
    }

    static String arg(String[] args, String name, String def) {
        for (int i = 0; i < args.length - 1; i++) if (args[i].equals(name)) return args[i + 1];
        return def;
    }
}
