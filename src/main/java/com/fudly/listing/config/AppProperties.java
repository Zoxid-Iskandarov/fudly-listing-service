package com.fudly.listing.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "app")
public record AppProperties(Kafka kafka, Branch branch) {

    public record Kafka(Retry retry) {
        public record Retry(Duration interval, long maxRetries) {
        }
    }

    public record Branch(Nearby nearby) {
        public record Nearby(int defaultRadiusMeters) {
        }
    }
}
