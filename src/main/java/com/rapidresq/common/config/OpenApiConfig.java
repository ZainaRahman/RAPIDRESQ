package com.rapidresq.common.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;

@Configuration
public class OpenApiConfig {

    private static final String BASIC = "basicAuth";

    @Bean
    public OpenAPI rapidResqOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("RAPIDRESQ API")
                        .version("v1")
                        .description("Smart Emergency Response and Rescue Coordination System. "
                                + "Demonstration platform - not connected to real emergency services.")
                        .license(new License().name("Academic use")))
                // REST clients authenticate with HTTP Basic (email + password); browsers use the session.
                .components(new Components().addSecuritySchemes(BASIC, new SecurityScheme()
                        .type(SecurityScheme.Type.HTTP)
                        .scheme("basic")))
                .addSecurityItem(new SecurityRequirement().addList(BASIC));
    }
}
