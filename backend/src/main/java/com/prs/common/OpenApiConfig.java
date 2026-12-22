package com.prs.common;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Configures Springdoc OpenAPI 3 specification and Swagger UI
 * with Bearer JWT authentication support.
 */
@Configuration
public class OpenApiConfig {

    public static final String BEARER_AUTH_SCHEME = "bearerAuth";

    @Bean
    public OpenAPI syncoraOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("Syncora — Intelligent Project Scheduling & Resource Management API")
                        .version("1.0.0")
                        .description("REST API for multi-tenant project management, DAG/CPM scheduling, "
                                + "resource conflict detection, transactional allocation protection, "
                                + "multi-objective schedule optimization, and Python AI/ML risk analysis.")
                        .contact(new Contact().name("Syncora Engineering"))
                        .license(new License().name("MIT")))
                .addSecurityItem(new SecurityRequirement().addList(BEARER_AUTH_SCHEME))
                .components(new Components()
                        .addSecuritySchemes(BEARER_AUTH_SCHEME, new SecurityScheme()
                                .name(BEARER_AUTH_SCHEME)
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")
                                .description("Enter JWT access token obtained from POST /api/auth/login or /api/auth/refresh.")));
    }
}
