package com.codeatlas.gateway.provider;

import java.util.List;

/** Provider-neutral chat request. Roles: user | assistant. */
public record ChatCall(String model, String system, List<Msg> messages, double temperature, int maxTokens, boolean json) {

    public record Msg(String role, String content) {
    }
}
