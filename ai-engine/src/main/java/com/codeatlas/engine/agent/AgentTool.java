package com.codeatlas.engine.agent;

import java.util.Map;

/** A capability an agent may call. Side-effecting tools always require human approval. */
public interface AgentTool {

    record Result(boolean ok, String summary, Object data) {
        public static Result ok(String summary, Object data) {
            return new Result(true, summary, data);
        }

        public static Result fail(String summary) {
            return new Result(false, summary, null);
        }
    }

    String name();

    String description();

    /** JSON-schema-like description of arguments, shown to the model. */
    default String argsSchema() {
        return "{}";
    }

    /** True if the tool changes external state (posts comments, opens PRs, writes data). */
    default boolean sideEffecting() {
        return false;
    }

    Result invoke(Map<String, Object> args, AgentContext ctx);
}
