package com.fudly.listing.shared.outbox;

import com.fudly.common.listing.ListingCancelledEvent;
import com.fudly.common.listing.ListingCreatedEvent;
import com.fudly.common.listing.ListingEventType;
import com.fudly.common.listing.ListingExpirationChangedEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.UUID;

@Component
@RequiredArgsConstructor
public class OutboxEventPublisher {
    private static final String LISTING_STREAM = "listing";

    private final OutboxEventRepository outboxEventRepository;
    private final ObjectMapper objectMapper;

    public void publish(ListingCreatedEvent event) {
        save(ListingEventType.LISTING_CREATED, event, event.listingId());
    }

    public void publish(ListingCancelledEvent event) {
        save(ListingEventType.LISTING_CANCELLED, event, event.listingId());
    }

    public void publish(ListingExpirationChangedEvent event) {
        save(ListingEventType.LISTING_EXPIRATION_CHANGED, event, event.listingId());
    }

    private void save(ListingEventType type, Object event, UUID listingId) {
        OutboxEvent outboxEvent = new OutboxEvent();
        outboxEvent.setAggregateType(LISTING_STREAM);
        outboxEvent.setAggregateId(listingId);
        outboxEvent.setEventType(type.value());
        outboxEvent.setPayload(objectMapper.convertValue(event, JsonNode.class));

        outboxEventRepository.save(outboxEvent);
    }
}
