package com.codeatlas;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@ConfigurationPropertiesScan
@EnableScheduling
public class CodeAtlasApplication {

    public static void main(String[] args) {
        // Hosted Postgres providers show postgresql://user:pass@host/db URLs; translate them for JDBC.
        com.codeatlas.config.DatabaseUrl.springProperties(System.getenv("DATABASE_URL")).forEach(System::setProperty);
        SpringApplication.run(CodeAtlasApplication.class, args);
    }
}
