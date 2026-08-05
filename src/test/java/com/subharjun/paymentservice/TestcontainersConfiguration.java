package com.subharjun.paymentservice;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Spins up a real PostgreSQL for integration tests.
 *
 * <p>Real database, not H2. H2 accepts SQL that Postgres rejects and vice versa, so an H2-backed
 * test suite can be entirely green while production is broken. Our Flyway migrations use Postgres
 * regex CHECK constraints and {@code TIMESTAMPTZ}, neither of which H2 handles the same way.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

    /**
     * Image tag is pinned deliberately. {@code postgres:latest} means today's green build and
     * tomorrow's red build can come from identical source — the single most annoying class of CI
     * flakiness to diagnose.
     */
    private static final DockerImageName POSTGRES_IMAGE = DockerImageName.parse("postgres:17.5-alpine");

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgresContainer() {
        return new PostgreSQLContainer(POSTGRES_IMAGE);
    }
}
