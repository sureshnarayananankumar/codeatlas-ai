package com.codeatlas.engine.agent;

@FunctionalInterface
public interface RunListener {
    void onEvent(RunEvent event);
}
