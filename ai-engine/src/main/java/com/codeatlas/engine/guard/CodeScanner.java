package com.codeatlas.engine.guard;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Deterministic static checks used by the Security Review and Code Review agents. Findings are
 * evidence the LLM must cite; the agent cannot invent line numbers because these come from the scanner.
 */
public final class CodeScanner {

    public enum Severity { LOW, MEDIUM, HIGH, CRITICAL }

    public record Finding(String ruleId, Severity severity, String file, int line, String message, String snippet, String cwe) {
    }

    private record Rule(String id, Severity sev, Pattern p, String msg, String cwe, String exts) {
    }

    private static final List<Rule> RULES = List.of(
            new Rule("hardcoded-secret", Severity.CRITICAL, Pattern.compile("(?i)(password|secret|api[_-]?key|token)\\s*[=:]\\s*\"[^\"\\s]{6,}\""), "Hard-coded credential", "CWE-798", "*"),
            new Rule("sql-concat", Severity.HIGH, Pattern.compile("(?i)(\"\\s*(select|insert|update|delete)\\b[^\"]*\"\\s*\\+|execute(Query|Update)?\\s*\\(\\s*\"[^\"]*\"\\s*\\+)"), "SQL built by string concatenation (SQL injection risk) - use bind parameters", "CWE-89", "java,kt,py,js,ts,cs,go,php"),
            new Rule("command-exec", Severity.HIGH, Pattern.compile("(Runtime\\.getRuntime\\(\\)\\.exec|new ProcessBuilder|os\\.system\\(|subprocess\\.(call|Popen|run)\\([^)]*shell\\s*=\\s*True|child_process\\.exec\\()"), "Operating-system command execution - validate inputs or avoid", "CWE-78", "*"),
            new Rule("eval", Severity.HIGH, Pattern.compile("(\\beval\\s*\\(|new Function\\s*\\(|ScriptEngine.*eval\\()"), "Dynamic code evaluation", "CWE-95", "js,ts,py,java"),
            new Rule("weak-hash", Severity.MEDIUM, Pattern.compile("(?i)(MessageDigest\\.getInstance\\(\"(MD5|SHA-?1)\"\\)|hashlib\\.(md5|sha1)\\(|createHash\\(['\"](md5|sha1)['\"]\\))"), "Weak hash algorithm", "CWE-328", "*"),
            new Rule("insecure-random", Severity.MEDIUM, Pattern.compile("(new java\\.util\\.Random\\(|\\bnew Random\\(|Math\\.random\\(\\))"), "Non-cryptographic random - use SecureRandom for tokens", "CWE-338", "java,js,ts"),
            new Rule("tls-disabled", Severity.HIGH, Pattern.compile("(?i)(verify\\s*=\\s*False|rejectUnauthorized\\s*:\\s*false|TrustAllCerts|NoopHostnameVerifier|InsecureSkipVerify:\\s*true)"), "TLS certificate verification disabled", "CWE-295", "*"),
            new Rule("deserialization", Severity.HIGH, Pattern.compile("(new ObjectInputStream\\(|pickle\\.loads?\\(|yaml\\.load\\((?![^)]*SafeLoader))"), "Unsafe deserialization", "CWE-502", "java,py"),
            new Rule("xss-innerhtml", Severity.MEDIUM, Pattern.compile("(\\.innerHTML\\s*=|bypassSecurityTrust(Html|Script|Url)|dangerouslySetInnerHTML)"), "Unescaped HTML injection sink", "CWE-79", "js,ts,tsx,jsx,html"),
            new Rule("cors-wildcard", Severity.MEDIUM, Pattern.compile("(allowedOrigins\\(\"\\*\"\\)|Access-Control-Allow-Origin\",\\s*\"\\*\"|@CrossOrigin\\(\\s*\\)|origins\\s*=\\s*\"\\*\")"), "Wildcard CORS", "CWE-942", "*"),
            new Rule("debug-log-secret", Severity.MEDIUM, Pattern.compile("(?i)log(ger)?\\.(info|debug|warn)\\(.*(password|token|secret)"), "Possible secret written to logs", "CWE-532", "*"),
            new Rule("todo-security", Severity.LOW, Pattern.compile("(?i)(TODO|FIXME).*(auth|security|validate|sanitize)"), "Unresolved security TODO", "CWE-1078", "*"));

    private CodeScanner() {
    }

    public static List<Finding> scan(String file, String content) {
        List<Finding> out = new ArrayList<>();
        String ext = file.contains(".") ? file.substring(file.lastIndexOf('.') + 1).toLowerCase() : "";
        String[] lines = content.split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            if (line.length() > 2000) continue;
            for (Rule r : RULES) {
                if (!r.exts().equals("*") && !List.of(r.exts().split(",")).contains(ext)) continue;
                if (r.p().matcher(line).find()) {
                    String snip = SecretRedactor.redact(line.strip());
                    out.add(new Finding(r.id(), r.sev(), file, i + 1, r.msg(), snip.length() > 160 ? snip.substring(0, 160) : snip, r.cwe()));
                }
            }
        }
        return out;
    }
}
