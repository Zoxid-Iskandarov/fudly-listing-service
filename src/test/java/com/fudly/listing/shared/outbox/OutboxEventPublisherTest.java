package com.fudly.listing.shared.outbox;

import com.fudly.common.listing.ListingCancelledEvent;
import com.fudly.common.listing.ListingCreatedEvent;
import com.fudly.common.listing.ListingEventType;
import com.fudly.common.listing.ListingExpirationChangedEvent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class OutboxEventPublisherTest {
    @Mock
    private OutboxEventRepository outboxEventRepository;
    @Spy
    private ObjectMapper objectMapper = JsonMapper.builder().build();

    @InjectMocks
    private OutboxEventPublisher outboxEventPublisher;

    @Test
    void publish_whenListingCreatedEvent_shouldSaveCreatedOutboxEvent() {
        // Arrange
        UUID listingId = UUID.randomUUID();
        ListingCreatedEvent event = new ListingCreatedEvent(
                listingId, UUID.randomUUID(), 10, Instant.parse("2026-12-24T12:00:00Z"));

        // Act
        outboxEventPublisher.publish(event);

        // Assert
        ArgumentCaptor<OutboxEvent> captor = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(outboxEventRepository).save(captor.capture());
        OutboxEvent saved = captor.getValue();
        assertThat(saved.getAggregateType()).isEqualTo("listing");
        assertThat(saved.getAggregateId()).isEqualTo(listingId);
        assertThat(saved.getEventType()).isEqualTo(ListingEventType.LISTING_CREATED.value());
        assertThat(saved.getPayload()).isEqualTo(objectMapper.valueToTree(event));
    }

    @Test
    void publish_whenListingCancelledEvent_shouldSaveCancelledOutboxEvent() {
        // Arrange
        UUID listingId = UUID.randomUUID();
        ListingCancelledEvent event = new ListingCancelledEvent(listingId);

        // Act
        outboxEventPublisher.publish(event);

        // Assert
        ArgumentCaptor<OutboxEvent> captor = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(outboxEventRepository).save(captor.capture());
        OutboxEvent saved = captor.getValue();
        assertThat(saved.getAggregateType()).isEqualTo("listing");
        assertThat(saved.getAggregateId()).isEqualTo(listingId);
        assertThat(saved.getEventType()).isEqualTo(ListingEventType.LISTING_CANCELLED.value());
        assertThat(saved.getPayload()).isEqualTo(objectMapper.valueToTree(event));
    }

    @Test
    void publish_whenListingExpirationChangedEvent_shouldSaveExpirationChangedOutboxEvent() {
        // Arrange
        UUID listingId = UUID.randomUUID();
        Instant expiresAt = Instant.parse("2026-12-25T12:00:00Z");
        ListingExpirationChangedEvent event = new ListingExpirationChangedEvent(listingId, expiresAt);

        // Act
        outboxEventPublisher.publish(event);

        // Assert
        ArgumentCaptor<OutboxEvent> captor = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(outboxEventRepository).save(captor.capture());
        OutboxEvent saved = captor.getValue();
        assertThat(saved.getAggregateType()).isEqualTo("listing");
        assertThat(saved.getAggregateId()).isEqualTo(listingId);
        assertThat(saved.getEventType()).isEqualTo(ListingEventType.LISTING_EXPIRATION_CHANGED.value());
        assertThat(saved.getPayload()).isEqualTo(objectMapper.valueToTree(event));
    }
}
