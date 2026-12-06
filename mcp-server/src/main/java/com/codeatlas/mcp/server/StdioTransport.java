package com.codeatlas.mcp.server;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

/** MCP STDIO transport: newline-delimited JSON-RPC on stdin/stdout. Logs must go to stderr only. */
public class StdioTransport {

    private final McpProtocol protocol;

    public StdioTransport(McpProtocol protocol) {
        this.protocol = protocol;
    }

    public void run(InputStream in, OutputStream out) throws IOException {
        PrintStream ps = new PrintStream(out, true, StandardCharsets.UTF_8);
        try (BufferedReader br = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                if (line.isBlank()) continue;
                String resp = protocol.handle(line);
                if (resp != null) {
                    ps.print(resp);
                    ps.print('\n');
                    ps.flush();
                }
            }
        }
    }
}
