package com.codeatlas.engine.agent;

import java.util.List;
import java.util.Map;

/** An ordered list of agent steps. A step may depend on earlier steps; outputs flow through shared state. */
public record Plan(String workflow, String goal, List<Step> steps) {

    public record Step(String id, String agent, String instruction, List<String> dependsOn, Map<String, Object> inputs) {
    }
}
