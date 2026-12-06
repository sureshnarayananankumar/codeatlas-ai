package com.codeatlas.gateway;

import com.codeatlas.config.AppProperties;
import com.codeatlas.gateway.provider.AnthropicProvider;
import com.codeatlas.gateway.provider.BedrockProvider;
import com.codeatlas.gateway.provider.GatewayRouter;
import com.codeatlas.gateway.provider.GeminiProvider;
import com.codeatlas.gateway.provider.Http;
import com.codeatlas.gateway.provider.LlmProvider;
import com.codeatlas.gateway.provider.OpenAiCompatibleProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Configuration
public class GatewayConfig {

    @Bean
    Http providerHttp(AppProperties props) {
        return new Http(Duration.ofSeconds(Math.max(10, props.providers().requestTimeoutSeconds())));
    }

    @Bean
    ProviderCatalog providerCatalog(Http http, AppProperties props) {
        Map<String, LlmProvider> m = new LinkedHashMap<>();
        for (LlmProvider p : List.of(
                new GeminiProvider(http, props.providers().geminiChatModel(), props.providers().geminiEmbeddingModel()),
                OpenAiCompatibleProvider.openAi(http),
                new AnthropicProvider(http, "claude-haiku-4-5"),
                OpenAiCompatibleProvider.openRouter(http),
                OpenAiCompatibleProvider.ollama(http),
                new BedrockProvider(http, "amazon.nova-lite-v1:0"))) {
            m.put(p.id(), p);
        }
        return new ProviderCatalog(java.util.Collections.unmodifiableMap(m));
    }

    @Bean
    GatewayRouter gatewayRouter() {
        return GatewayRouter.defaults();
    }
}
