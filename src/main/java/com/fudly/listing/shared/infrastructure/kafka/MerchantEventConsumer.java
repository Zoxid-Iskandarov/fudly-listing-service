package com.fudly.listing.shared.infrastructure.kafka;

import com.fudly.common.EventEnvelope;
import com.fudly.common.merchant.BranchUpsertedEvent;
import com.fudly.common.merchant.MerchantEventType;
import com.fudly.common.merchant.MerchantUpsertedEvent;
import com.fudly.listing.branch.application.BranchService;
import com.fudly.listing.merchant.application.MerchantService;
import com.fudly.listing.shared.exception.InvalidMerchantEventPayloadException;
import com.fudly.listing.shared.exception.UnsupportedMerchantEventTypeException;
import lombok.RequiredArgsConstructor;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import java.util.Arrays;

@Component
@RequiredArgsConstructor
public class MerchantEventConsumer {
    private final MerchantService merchantService;
    private final BranchService branchService;
    private final ObjectMapper objectMapper;

    @KafkaListener(topics = "${app.kafka.merchant-events-topic}")
    public void consume(EventEnvelope envelope) {
        process(envelope);
    }

    private void process(EventEnvelope envelope) {
        MerchantEventType eventType = resolveEventType(envelope.type());

        switch (eventType) {
            case MERCHANT_UPSERTED -> merchantService.upsert(
                    readPayload(envelope, MerchantUpsertedEvent.class));
            case BRANCH_UPSERTED -> branchService.upsert(
                    readPayload(envelope, BranchUpsertedEvent.class));
        }
    }

    private MerchantEventType resolveEventType(String eventType) {
        return Arrays.stream(MerchantEventType.values())
                .filter(type -> type.value().equals(eventType))
                .findFirst()
                .orElseThrow(() -> new UnsupportedMerchantEventTypeException(eventType));
    }

    private <T> T readPayload(EventEnvelope envelope, Class<T> payloadType) {
        try {
            return objectMapper.treeToValue(envelope.payload(), payloadType);
        } catch (JacksonException | IllegalArgumentException exception) {
            throw new InvalidMerchantEventPayloadException(envelope.eventId(), envelope.type(), exception);
        }
    }
}
