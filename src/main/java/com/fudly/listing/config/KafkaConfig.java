package com.fudly.listing.config;

import com.fudly.listing.shared.exception.InvalidMerchantEventPayloadException;
import com.fudly.listing.shared.exception.UnsupportedMerchantEventTypeException;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

@Configuration
@EnableConfigurationProperties(KafkaRetryProperties.class)
public class KafkaConfig {

    @Bean
    public DefaultErrorHandler kafkaErrorHandler(
            KafkaTemplate<?, ?> kafkaTemplate,
            KafkaRetryProperties retryProperties) {
        DefaultErrorHandler errorHandler = new DefaultErrorHandler(
                new DeadLetterPublishingRecoverer(kafkaTemplate),
                new FixedBackOff(retryProperties.interval().toMillis(), retryProperties.maxRetries()));
        errorHandler.addNotRetryableExceptions(
                UnsupportedMerchantEventTypeException.class,
                InvalidMerchantEventPayloadException.class);

        return errorHandler;
    }
}
