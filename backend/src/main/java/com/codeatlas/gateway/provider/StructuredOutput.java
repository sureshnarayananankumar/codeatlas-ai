package com.codeatlas.gateway.provider;

import com.codeatlas.engine.json.Json;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Provider-neutral structured output and tool calling. The model is instructed to reply with JSON; the reply is
 * extracted, parsed and validated against the schema's {@code required} keys and declared top-level types.
 */
public final class StructuredOutput {

    private StructuredOutput() {
    }

    public record ToolSpec(String name, String description, Map<String, Object> parameters) {
    }

    public record ToolCall(String name, Map<String, Object> arguments) {
    }

    public record Validation(boolean valid, Map<String, Object> value, List<String> errors) {
    }

    public static String toolInstructions(List<ToolSpec> tools) {
        StringBuilder sb = new StringBuilder("You may call tools. Available tools (JSON schema for arguments):\n");
        for (ToolSpec t : tools) {
            sb.append("- ").append(t.name()).append(": ").append(t.description()).append(" parameters=").append(Json.write(t.parameters())).append('\n');
        }
        sb.append("Reply with JSON only: {\"tool_calls\":[{\"name\":\"<tool>\",\"arguments\":{...}}]} to call tools, ")
                .append("or {\"content\":\"<final answer>\"} when no tool is needed.");
        return sb.toString();
    }

    public static String schemaInstructions(Map<String, Object> schema) {
        return "Reply with a single JSON object that conforms to this JSON schema. No prose, no code fences.\nSchema: " + Json.write(schema);
    }

    public static String extractJson(String text) {
        String t = text == null ? "" : text.strip();
        if (t.startsWith("```")) {
            t = t.replaceFirst("^```[a-zA-Z]*", "");
            int end = t.lastIndexOf("```");
            if (end >= 0) t = t.substring(0, end);
        }
        int s = t.indexOf('{');
        int e = t.lastIndexOf('}');
        if (s < 0 || e < s) throw new IllegalArgumentException("No JSON object in model output");
        return t.substring(s, e + 1);
    }

    public static List<ToolCall> parseToolCalls(String text, List<ToolSpec> allowed) {
        Map<String, Object> m = Json.parseObject(extractJson(text));
        List<ToolCall> out = new ArrayList<>();
        for (Object o : Json.arr(m.get("tool_calls"))) {
            Map<String, Object> tc = Json.obj(o);
            String name = Json.str(tc, "name", "");
            if (allowed.stream().noneMatch(t -> t.name().equals(name))) {
                throw new IllegalArgumentException("Model requested unknown tool: " + name);
            }
            Map<String, Object> args = tc.get("arguments") instanceof Map<?, ?> ? Json.obj(tc.get("arguments")) : Map.of();
            out.add(new ToolCall(name, args));
        }
        return out;
    }

    public static Validation validate(String text, Map<String, Object> schema) {
        List<String> errors = new ArrayList<>();
        Map<String, Object> value;
        try {
            value = Json.parseObject(extractJson(text));
        } catch (RuntimeException e) {
            return new Validation(false, null, List.of("Output is not a JSON object: " + e.getMessage()));
        }
        for (Object req : Json.arr(schema.get("required"))) {
            if (!value.containsKey(req.toString())) errors.add("Missing required property '" + req + "'");
        }
        if (schema.get("properties") instanceof Map<?, ?> props) {
            Json.obj(props).forEach((k, spec) -> {
                if (!value.containsKey(k) || !(spec instanceof Map<?, ?>)) return;
                String type = Json.str(Json.obj(spec), "type", null);
                Object v = value.get(k);
                if (type != null && !matches(type, v)) errors.add("Property '" + k + "' should be " + type);
                Object en = Json.obj(spec).get("enum");
                if (en != null && !Json.arr(en).contains(v)) errors.add("Property '" + k + "' must be one of " + en);
            });
        }
        return new Validation(errors.isEmpty(), value, errors);
    }

    private static boolean matches(String type, Object v) {
        return switch (type) {
            case "string" -> v instanceof String;
            case "number" -> v instanceof Number;
            case "integer" -> v instanceof Long || v instanceof Integer;
            case "boolean" -> v instanceof Boolean;
            case "array" -> v instanceof List<?>;
            case "object" -> v instanceof Map<?, ?>;
            case "null" -> v == null;
            default -> true;
        };
    }
}
