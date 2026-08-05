package com.subharjun.paymentservice.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Publishes the API contract at {@code /swagger-ui.html}.
 *
 * <p>On a real project this is how the frontend and QA teams learn what the API does without
 * reading your Java. Generating it from the code means it cannot silently drift out of date the way
 * a hand-maintained Confluence page always does.
 */
@Configuration
public class OpenApiConfig {

    @Bean
    OpenAPI paymentServiceApi(@Value("${spring.application.version:0.1.0-SNAPSHOT}") String version) {
        return new OpenAPI()
                .info(new Info()
                        .title("Payment Service API")
                        .version(version)
                        .description("""
                                Accounts, transfers and a double-entry ledger.

                                All transfer requests require an `Idempotency-Key` header so that
                                retries cannot move money twice.
                                """)
                        .contact(new Contact().name("Subharjun Bose").email("akashgomez28@gmail.com"))
                        .license(new License().name("MIT")));
    }
}
