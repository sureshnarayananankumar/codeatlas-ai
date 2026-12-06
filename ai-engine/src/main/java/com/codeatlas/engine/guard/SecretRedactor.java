package com.codeatlas.engine.guard;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Redacts credentials from text before it is logged, stored in traces or sent to a model. */
public final class SecretRedactor {

    private record Rule(String label, Pattern pattern, int keepGroup) {
    }

    private static final List<Rule> RULES = List.of(
            new Rule("PRIVATE_KEY", Pattern.compile("-----BEGIN [A-Z ]*PRIVATE KEY-----[\\s\\S]*?-----END [A-Z ]*PRIVATE KEY-----"), 0),
            new Rule("ANTHROPIC_KEY", Pattern.compile("sk-ant-[A-Za-z0-9_\\-]{20,}"), 0),
            new Rule("OPENROUTER_KEY", Pattern.compile("sk-or-[A-Za-z0-9_\\-]{20,}"), 0),
            new Rule("OPENAI_KEY", Pattern.compile("sk-(proj-)?[A-Za-z0-9_\\-]{20,}"), 0),
            new Rule("GOOGLE_KEY", Pattern.compile("AIza[0-9A-Za-z_\\-]{35}"), 0),
            new Rule("GITHUB_TOKEN", Pattern.compile("(gh[pousr]_[A-Za-z0-9]{36,}|github_pat_[A-Za-z0-9_]{60,})"), 0),
            new Rule("AWS_ACCESS_KEY", Pattern.compile("\\b(AKIA|ASIA)[0-9A-Z]{16}\\b"), 0),
            new Rule("SLACK_TOKEN", Pattern.compile("xox[baprs]-[A-Za-z0-9-]{10,}"), 0),
            new Rule("JWT", Pattern.compile("\\beyJ[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{8,}\\b"), 0),
            new Rule("CONNECTION_STRING_PASSWORD", Pattern.compile("(://[^:/\\s]+:)([^@\\s]+)(@)"), 2),
            new Rule("ASSIGNED_SECRET", Pattern.compile("(?i)((?:password|passwd|secret|api[_-]?key|access[_-]?token|client[_-]?secret)\\s*[=:]\\s*[\"']?)([^\\s\"',;]{4,})"), 2));

    private SecretRedactor() {
    }

    public static String redact(String text) {
        if (text == null || text.isEmpty()) return text;
        String out = text;
        for (Rule r : RULES) {
            Matcher m = r.pattern().matcher(out);
            StringBuilder sb = new StringBuilder();
            while (m.find()) {
                String replacement;
                if (r.keepGroup() == 0) {
                    replacement = "[REDACTED:" + r.label() + "]";
                } else {
                    replacement = m.group(1) + "[REDACTED]" + (m.groupCount() >= 3 && m.group(3) != null ? m.group(3) : "");
                }
                m.appendReplacement(sb, Matcher.quoteReplacement(replacement));
            }
            m.appendTail(sb);
            out = sb.toString();
        }
        return out;
    }

    public static boolean containsSecret(String text) {
        return text != null && !redact(text).equals(text);
    }

    /** Masks a stored credential for display: keeps the last 4 characters. */
    public static String mask(String secret) {
        if (secret == null || secret.length() < 8) return "****";
        return "****" + secret.substring(secret.length() - 4);
    }
}
