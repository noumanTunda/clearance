package com.tundalabs.clearance.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    public static final String BEARER_AUTH = "bearerAuth";

    @Bean
    public OpenAPI clearanceOpenApi() {
        SecurityScheme bearerScheme = new SecurityScheme()
                .name(BEARER_AUTH)
                .type(SecurityScheme.Type.HTTP)
                .scheme("bearer")
                .bearerFormat("JWT")
                .in(SecurityScheme.In.HEADER)
                .description("Paste a Keycloak access token.");

        return new OpenAPI()
                .info(new Info()
                        .title("Clearance Core Service API")
                        .version("v1")
                        .description("Digital certificate and official clearance management.")
                        .license(new License().name("Apache License 2.0")))
                .servers(List.of(new Server().url("http://localhost:8081").description("Local")))
                .components(new Components().addSecuritySchemes(BEARER_AUTH, bearerScheme));
    }
}
