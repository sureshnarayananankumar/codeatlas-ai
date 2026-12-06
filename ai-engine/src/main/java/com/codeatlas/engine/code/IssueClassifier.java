package com.codeatlas.engine.code;

import com.codeatlas.engine.rag.Tokenizer;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Deterministic first-pass triage: type label, component guess, severity and duplicate candidates (Jaccard over
 * tokens). The Issue Triage Agent uses this as evidence and lets the model refine it when one is available.
 */
public final class IssueClassifier {

    public record Triage(String type, String severity, List<String> labels, List<Map<String, Object>> possibleDuplicates, List<String> signals) {
    }

    private static final Map<String, List<String>> TYPE_WORDS = new LinkedHashMap<>();

    static {
        TYPE_WORDS.put("security", List.of("vulnerab", "cve", "xss", "injection", "csrf", "leak", "exploit", "auth bypass", "token expos"));
        TYPE_WORDS.put("bug", List.of("error", "exception", "crash", "fail", "broken", "bug", "stack trace", "npe", "500", "regression", "doesn't work", "does not work"));
        TYPE_WORDS.put("performance", List.of("slow", "latency", "timeout", "memory", "cpu", "performance", "oom", "lag"));
        TYPE_WORDS.put("feature", List.of("feature", "support for", "add ", "would be nice", "enhancement", "request", "allow "));
        TYPE_WORDS.put("documentation", List.of("docs", "documentation", "readme", "typo", "example"));
        TYPE_WORDS.put("question", List.of("how do i", "how to", "question", "is it possible", "?"));
    }

    private IssueClassifier() {
    }

    public static Triage classify(String title, String body, Map<String, String> existingIssues) {
        String text = (title + "\n" + (body == null ? "" : body)).toLowerCase();
        Map<String, Integer> scores = new LinkedHashMap<>();
        List<String> signals = new ArrayList<>();
        TYPE_WORDS.forEach((type, words) -> {
            for (String w : words) {
                if (text.contains(w)) {
                    scores.merge(type, 1, Integer::sum);
                    signals.add(type + ":'" + w.strip() + "'");
                }
            }
        });
        String type = scores.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse("triage-needed");
        if (scores.getOrDefault("security", 0) > 0) type = "security";
        String severity;
        if (type.equals("security") || text.contains("data loss") || text.contains("production down") || text.contains("all users")) severity = "critical";
        else if (type.equals("bug") && (text.contains("crash") || text.contains("500") || text.contains("cannot") || text.contains("blocker"))) severity = "high";
        else if (type.equals("bug") || type.equals("performance")) severity = "medium";
        else severity = "low";
        List<String> labels = new ArrayList<>();
        labels.add(type);
        labels.add("severity:" + severity);
        for (String comp : List.of("api", "ui", "auth", "database", "search", "agent", "cli", "docs", "build")) {
            if (text.contains(comp)) labels.add("area:" + comp);
        }
        List<Map<String, Object>> dups = new ArrayList<>();
        Set<String> a = new HashSet<>(Tokenizer.tokenize(title + " " + body));
        if (existingIssues != null) {
            existingIssues.forEach((id, other) -> {
                Set<String> b = new HashSet<>(Tokenizer.tokenize(other));
                Set<String> inter = new HashSet<>(a);
                inter.retainAll(b);
                Set<String> union = new HashSet<>(a);
                union.addAll(b);
                double j = union.isEmpty() ? 0 : (double) inter.size() / union.size();
                if (j >= 0.25) dups.add(Map.of("issue", id, "similarity", Math.round(j * 100) / 100.0));
            });
            dups.sort((x, y) -> Double.compare((double) y.get("similarity"), (double) x.get("similarity")));
        }
        return new Triage(type, severity, labels, dups.size() > 3 ? dups.subList(0, 3) : dups, signals);
    }
}
