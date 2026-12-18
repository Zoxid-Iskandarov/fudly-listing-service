package com.fudly.listing.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "app.kafka.retry")
public record KafkaRetryProperties(
        Duration interval,
        long maxRetries) {
}
