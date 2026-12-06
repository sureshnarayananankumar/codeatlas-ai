package com.codeatlas.config;

import com.codeatlas.engine.guard.PromptInjectionDetector;
import com.codeatlas.engine.guard.SsrfGuard;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

@Configuration
public class EngineConfig {

    @Bean
    PromptInjectionDetector promptInjectionDetector() {
        return new PromptInjectionDetector();
    }

    @Bean
    SsrfGuard ssrfGuard(AppProperties props) {
        String raw = props.security().allowedPrivateHosts() == null ? "" : props.security().allowedPrivateHosts();
        Set<String> allowed = Arrays.stream(raw.split(",")).map(String::trim).filter(s -> !s.isEmpty()).collect(Collectors.toSet());
        // https is required except for operator-approved private hosts such as a self-hosted Ollama.
        return new SsrfGuard(allowed, true);
    }
}
