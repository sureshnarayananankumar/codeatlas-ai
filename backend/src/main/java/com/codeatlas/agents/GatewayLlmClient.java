package com.codeatlas.agents;

import com.codeatlas.engine.agent.LlmClient;
import com.codeatlas.gateway.Caller;
import com.codeatlas.gateway.ModelGateway;
import com.codeatlas.gateway.provider.ChatCall;

/** Adapts the model gateway to the engine's LlmClient so agents get retry, fallback, quotas and cost tracking. */
public class GatewayLlmClient implements LlmClient {

    private final ModelGateway gateway;
    private final Caller caller;
    private final boolean available;

    public GatewayLlmClient(ModelGateway gateway, Caller caller) {
        this.gateway = gateway;
        this.caller = caller;
        this.available = gateway.hasChatProvider(caller.tenantId());
    }

    @Override
    public Response chat(Request r) {
        ModelGateway.Response resp = gateway.chat(caller, new ModelGateway.Request(null, null, r.system(),
                r.messages().stream().map(m -> new ChatCall.Msg(m.role(), m.content())).toList(), r.temperature(), r.maxTokens(), r.json(), null, null));
        return new Response(resp.text(), resp.inputTokens(), resp.outputTokens(), resp.provider(), resp.model(), resp.latencyMs());
    }

    @Override
    public boolean available() {
        return available;
    }
}
