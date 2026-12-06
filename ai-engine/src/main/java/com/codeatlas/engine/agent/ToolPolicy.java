package com.codeatlas.engine.agent;

import java.util.Map;
import java.util.Set;

/** Per-agent tool allow-list. A tool not on an agent's list cannot be invoked, whatever the model asks. */
public final class ToolPolicy {

    private final Map<String, Set<String>> allowed;

    public ToolPolicy(Map<String, Set<String>> allowed) {
        this.allowed = Map.copyOf(allowed);
    }

    public boolean permits(String agent, String tool) {
        Set<String> s = allowed.get(agent);
        return s != null && s.contains(tool);
    }

    public Set<String> toolsFor(String agent) {
        return allowed.getOrDefault(agent, Set.of());
    }
}
