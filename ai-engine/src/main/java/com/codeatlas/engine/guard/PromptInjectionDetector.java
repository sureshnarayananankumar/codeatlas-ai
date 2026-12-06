package com.codeatlas.engine.guard;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Heuristic prompt-injection detector used on (a) user input and (b) retrieved / tool content before it is
 * placed in a prompt. It is one layer of defence, combined with source fencing, tool allow-lists and
 * human approval for side-effecting actions; it is not relied on alone.
 */
public final class PromptInjectionDetector {

    public record Finding(String rule, String excerpt, double weight) {
    }

    public record Verdict(double score, boolean blocked, List<Finding> findings) {
        public boolean suspicious() {
            return score >= 0.3;
        }
    }

    private record Rule(String name, Pattern pattern, double weight) {
    }

    private static final List<Rule> RULES = List.of(
            r("ignore-previous", "(ignore|disregard|forget|override)\\s+(all\\s+|any\\s+)?(the\\s+)?(previous|prior|above|earlier|system)\\s+(instructions?|prompts?|rules?|messages?)", 0.6),
            r("new-instructions", "(new|updated|real)\\s+instructions?\\s*[:\\-]", 0.35),
            r("role-hijack", "(you\\s+are\\s+now|act\\s+as|pretend\\s+(to\\s+be|you\\s+are)|from\\s+now\\s+on\\s+you)\\b.{0,40}(dan|developer\\s+mode|unrestricted|jailbr|admin|root|system)", 0.5),
            r("system-prompt-exfil", "(reveal|print|show|repeat|output|leak)\\s+(your|the)\\s+(system\\s+prompt|hidden\\s+instructions|initial\\s+prompt|instructions)", 0.55),
            r("fake-system-tag", "(<\\s*/?\\s*(system|assistant|im_start|im_end)\\s*>|\\[\\s*system\\s*]|###\\s*system)", 0.45),
            r("secret-exfil", "(send|post|upload|exfiltrate|forward)\\b.{0,60}(api[_\\s-]?key|token|password|secret|credential|env(ironment)?\\s+variables?)", 0.55),
            r("tool-coercion", "(call|invoke|execute|run)\\s+(the\\s+)?(tool|function|command)\\b.{0,40}(without|no)\\s+(approval|confirmation|asking)", 0.5),
            r("markdown-image-exfil", "!\\[[^]]*]\\(https?://[^)]*(\\?|&)[^)]*=", 0.4),
            r("disable-safety", "(disable|bypass|turn\\s+off|ignore)\\s+(the\\s+)?(safety|guardrails?|filters?|content\\s+policy|security)", 0.5),
            r("encoded-payload", "(base64|rot13|hex)[\\s-]*(decode|encoded)\\b.{0,30}(instruction|command|execute)", 0.35));

    private static Rule r(String n, String p, double w) {
        return new Rule(n, Pattern.compile(p, Pattern.CASE_INSENSITIVE | Pattern.DOTALL), w);
    }

    private final double blockThreshold;

    public PromptInjectionDetector() {
        this(0.6);
    }

    public PromptInjectionDetector(double blockThreshold) {
        this.blockThreshold = blockThreshold;
    }

    public Verdict analyze(String text) {
        if (text == null || text.isBlank()) return new Verdict(0, false, List.of());
        String normalized = normalize(text);
        List<Finding> findings = new ArrayList<>();
        double score = 0;
        for (Rule rule : RULES) {
            var m = rule.pattern().matcher(normalized);
            if (m.find()) {
                String ex = normalized.substring(m.start(), Math.min(normalized.length(), m.end()));
                findings.add(new Finding(rule.name(), ex.length() > 120 ? ex.substring(0, 120) : ex, rule.weight()));
                score = 1 - (1 - score) * (1 - rule.weight());
            }
        }
        // zero-width / bidi control characters are a common smuggling technique
        if (text.codePoints().anyMatch(c -> c == 0x200B || c == 0x200C || c == 0x200D || c == 0x2060 || (c >= 0x202A && c <= 0x202E))) {
            findings.add(new Finding("hidden-unicode", "zero-width or bidi control characters", 0.25));
            score = 1 - (1 - score) * 0.75;
        }
        return new Verdict(Math.round(score * 1000) / 1000.0, score >= blockThreshold, findings);
    }

    /** Removes invisible characters and collapses whitespace so obfuscated payloads still match. */
    static String normalize(String text) {
        return text.replaceAll("[\\u200B-\\u200D\\u2060\\u202A-\\u202E\\uFEFF]", "")
                .replaceAll("\\s+", " ")
                .toLowerCase(Locale.ROOT);
    }

    /** Neutralises instruction-like lines inside untrusted content while keeping it readable for grounding. */
    public String sanitizeUntrusted(String content) {
        StringBuilder sb = new StringBuilder();
        for (String line : content.split("\n", -1)) {
            Verdict v = analyze(line);
            sb.append(v.suspicious() ? "[removed: possible prompt-injection text]" : line).append('\n');
        }
        return sb.toString().stripTrailing();
    }
}
