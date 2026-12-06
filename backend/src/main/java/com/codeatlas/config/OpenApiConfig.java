package com.codeatlas.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    OpenAPI codeAtlasOpenApi() {
        return new OpenAPI()
                .info(new Info().title("CodeAtlas AI API").version("1.0.0")
                        .description("Model gateway, RAG, agents, code intelligence, MCP registry and governance APIs.")
                        .license(new License().name("MIT")))
                .components(new Components().addSecuritySchemes("bearer",
                        new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT or ca_ API token")))
                .addSecurityItem(new SecurityRequirement().addList("bearer"));
    }
}
