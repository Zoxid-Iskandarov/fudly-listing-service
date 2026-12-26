package com.fudly.listing.integration.config;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

@TestConfiguration(proxyBeanMethods = false)
public class PostgresContainersConfig {
    private static final DockerImageName POSTGIS_IMAGE = DockerImageName
            .parse("mirror.gcr.io/postgis/postgis:16-3.7-alpine")
            .asCompatibleSubstituteFor("postgres");

    @Bean
    @ServiceConnection
    public PostgreSQLContainer postgres() {
        return new PostgreSQLContainer(POSTGIS_IMAGE);
    }
}
