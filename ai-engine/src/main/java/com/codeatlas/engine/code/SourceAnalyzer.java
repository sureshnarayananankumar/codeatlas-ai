package com.codeatlas.engine.code;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Lightweight, regex-based symbol extraction for Java, TypeScript/JavaScript, Python, Go and Kotlin. */
public final class SourceAnalyzer {

    public record Symbol(String kind, String name, String signature, int line, String file) {
    }

    private static final Map<String, String> LANG = Map.ofEntries(
            Map.entry("java", "Java"), Map.entry("kt", "Kotlin"), Map.entry("ts", "TypeScript"), Map.entry("tsx", "TypeScript"),
            Map.entry("js", "JavaScript"), Map.entry("jsx", "JavaScript"), Map.entry("py", "Python"), Map.entry("go", "Go"),
            Map.entry("rb", "Ruby"), Map.entry("rs", "Rust"), Map.entry("cs", "C#"), Map.entry("php", "PHP"), Map.entry("sql", "SQL"),
            Map.entry("html", "HTML"), Map.entry("scss", "SCSS"), Map.entry("css", "CSS"), Map.entry("md", "Markdown"),
            Map.entry("yml", "YAML"), Map.entry("yaml", "YAML"), Map.entry("json", "JSON"), Map.entry("xml", "XML"), Map.entry("sh", "Shell"));

    private static final Pattern JAVA_TYPE = Pattern.compile("^\\s*(public\\s+|protected\\s+|private\\s+)?(abstract\\s+|final\\s+|sealed\\s+)*(class|interface|enum|record)\\s+(\\w+)");
    private static final Pattern JAVA_METHOD = Pattern.compile("^\\s*(public|protected|private)\\s+(static\\s+)?(final\\s+)?(synchronized\\s+)?([\\w<>\\[\\],.? ]+)\\s+(\\w+)\\s*\\(([^)]*)\\)");
    private static final Pattern TS_CLASS = Pattern.compile("^\\s*(export\\s+)?(default\\s+)?(abstract\\s+)?(class|interface)\\s+(\\w+)");
    private static final Pattern TS_FUNC = Pattern.compile("^\\s*(export\\s+)?(async\\s+)?function\\s+(\\w+)\\s*\\(([^)]*)\\)");
    private static final Pattern TS_METHOD = Pattern.compile("^\\s{2,}(public\\s+|private\\s+|protected\\s+)?(async\\s+)?(\\w+)\\s*\\(([^)]*)\\)\\s*(:\\s*[^{]+)?\\{");
    private static final Pattern PY_DEF = Pattern.compile("^(\\s*)(async\\s+)?def\\s+(\\w+)\\s*\\(([^)]*)\\)");
    private static final Pattern PY_CLASS = Pattern.compile("^\\s*class\\s+(\\w+)");
    private static final Pattern GO_FUNC = Pattern.compile("^func\\s+(\\([^)]*\\)\\s*)?(\\w+)\\s*\\(([^)]*)\\)");

    private SourceAnalyzer() {
    }

    public static String language(String path) {
        String p = path.toLowerCase(Locale.ROOT);
        int i = p.lastIndexOf('.');
        return i < 0 ? "Other" : LANG.getOrDefault(p.substring(i + 1), "Other");
    }

    public static boolean isSource(String path) {
        return switch (language(path)) {
            case "Java", "Kotlin", "TypeScript", "JavaScript", "Python", "Go", "Ruby", "Rust", "C#", "PHP" -> true;
            default -> false;
        };
    }

    public static List<Symbol> symbols(String path, String content) {
        String lang = language(path);
        List<Symbol> out = new ArrayList<>();
        String[] lines = content.split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            String l = lines[i];
            Matcher m;
            switch (lang) {
                case "Java", "Kotlin" -> {
                    if ((m = JAVA_TYPE.matcher(l)).find()) out.add(new Symbol(m.group(3), m.group(4), l.strip(), i + 1, path));
                    else if ((m = JAVA_METHOD.matcher(l)).find() && !m.group(6).equals("if") && !m.group(5).contains("new "))
                        out.add(new Symbol("method", m.group(6), l.strip().replaceAll("\\{\\s*$", "").strip(), i + 1, path));
                }
                case "TypeScript", "JavaScript" -> {
                    if ((m = TS_CLASS.matcher(l)).find()) out.add(new Symbol(m.group(4), m.group(5), l.strip(), i + 1, path));
                    else if ((m = TS_FUNC.matcher(l)).find()) out.add(new Symbol("function", m.group(3), l.strip(), i + 1, path));
                    else if ((m = TS_METHOD.matcher(l)).find() && !List.of("if", "for", "while", "switch", "catch", "constructor").contains(m.group(3)))
                        out.add(new Symbol("method", m.group(3), l.strip().replaceAll("\\{\\s*$", "").strip(), i + 1, path));
                }
                case "Python" -> {
                    if ((m = PY_CLASS.matcher(l)).find()) out.add(new Symbol("class", m.group(1), l.strip(), i + 1, path));
                    else if ((m = PY_DEF.matcher(l)).find()) out.add(new Symbol(m.group(1).isEmpty() ? "function" : "method", m.group(3), l.strip(), i + 1, path));
                }
                case "Go" -> {
                    if ((m = GO_FUNC.matcher(l)).find()) out.add(new Symbol("function", m.group(2), l.strip(), i + 1, path));
                }
                default -> {
                }
            }
        }
        return out;
    }

    public static Map<String, Long> languageBreakdown(Map<String, String> files) {
        Map<String, Long> out = new LinkedHashMap<>();
        files.forEach((p, c) -> out.merge(language(p), (long) c.split("\n", -1).length, Long::sum));
        return out;
    }

    /**
     * Generates a JUnit 5 / Jest / pytest test skeleton for public symbols. Used when no model is available
     * and as a scaffold the LLM fills in. The generated code is returned to the user, never executed on the host.
     */
    public static String testSkeleton(String path, String content) {
        String lang = language(path);
        List<Symbol> syms = symbols(path, content);
        StringBuilder sb = new StringBuilder();
        String cls = syms.stream().filter(s -> !s.kind().equals("method") && !s.kind().equals("function")).map(Symbol::name).findFirst()
                .orElse(baseName(path));
        switch (lang) {
            case "Java", "Kotlin" -> {
                sb.append("import org.junit.jupiter.api.Test;\nimport static org.junit.jupiter.api.Assertions.*;\n\nclass ").append(cls).append("Test {\n");
                for (Symbol s : syms) if (s.kind().equals("method") && s.signature().startsWith("public")) {
                    sb.append("\n    @Test\n    void ").append(s.name()).append("_handlesTypicalInput() {\n")
                            .append("        // Arrange: build ").append(cls).append(" and inputs for ").append(s.name()).append("\n")
                            .append("        // Act + Assert: ").append(s.signature()).append("\n        fail(\"not implemented\");\n    }\n");
                    sb.append("\n    @Test\n    void ").append(s.name()).append("_rejectsInvalidInput() {\n        fail(\"not implemented\");\n    }\n");
                }
                sb.append("}\n");
            }
            case "TypeScript", "JavaScript" -> {
                sb.append("describe('").append(cls).append("', () => {\n");
                for (Symbol s : syms) if (s.kind().equals("method") || s.kind().equals("function")) {
                    sb.append("  it('").append(s.name()).append(" handles typical input', () => {\n    // ").append(s.signature()).append("\n    expect(true).toBe(false); // TODO\n  });\n");
                }
                sb.append("});\n");
            }
            case "Python" -> {
                sb.append("import pytest\n\n");
                for (Symbol s : syms) if (s.kind().equals("function") || s.kind().equals("method")) {
                    if (s.name().startsWith("_")) continue;
                    sb.append("\ndef test_").append(s.name()).append("_typical():\n    # ").append(s.signature()).append("\n    pytest.fail('not implemented')\n");
                }
            }
            default -> sb.append("// No test template for ").append(lang).append('\n');
        }
        return sb.toString();
    }

    private static String baseName(String path) {
        String f = path.substring(path.lastIndexOf('/') + 1);
        int dot = f.indexOf('.');
        return dot > 0 ? f.substring(0, dot) : f;
    }
}
