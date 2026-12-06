package com.codeatlas.engine.agent;

import java.util.Map;

public interface Agent {

    record Task(String instruction, Map<String, Object> inputs, int depth) {
    }

    record Output(String summary, Map<String, Object> data, double confidence, long tokens) {
    }

    String name();

    String description();

    Output run(Task task, AgentContext ctx);
}
