package com.fudly.listing.merchant.infrastructure.kafka;

import com.fudly.common.EventEnvelope;
import com.fudly.common.merchant.BranchStatus;
import com.fudly.common.merchant.BranchUpsertedEvent;
import com.fudly.common.merchant.MerchantEventType;
import com.fudly.common.merchant.MerchantStatus;
import com.fudly.common.merchant.MerchantUpsertedEvent;
import com.fudly.common.merchant.OpeningHoursPayload;
import com.fudly.listing.branch.application.BranchService;
import com.fudly.listing.merchant.application.MerchantService;
import com.fudly.listing.merchant.infrastructure.kafka.exception.InvalidMerchantEventPayloadException;
import com.fudly.listing.merchant.infrastructure.kafka.exception.UnsupportedMerchantEventTypeException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class MerchantEventConsumerTest {
    @Mock
    private MerchantService merchantService;
    @Mock
    private BranchService branchService;
    @Spy
    private ObjectMapper objectMapper = JsonMapper.builder().build();

    @InjectMocks
    private MerchantEventConsumer consumer;

    @Test
    void consume_whenMerchantUpsertedEnvelope_shouldDelegateToMerchantService() {
        // Arrange
        UUID merchantId = UUID.randomUUID();
        MerchantUpsertedEvent event = new MerchantUpsertedEvent(merchantId, "Starbucks", MerchantStatus.ACTIVE);

        // Act
        consumer.consume(envelope(MerchantEventType.MERCHANT_UPSERTED, event));

        // Assert
        ArgumentCaptor<MerchantUpsertedEvent> captor = ArgumentCaptor.forClass(MerchantUpsertedEvent.class);
        verify(merchantService).upsert(captor.capture());
        assertThat(captor.getValue()).isEqualTo(event);
        verifyNoInteractions(branchService);
    }

    @Test
    void consume_whenBranchUpsertedEnvelope_shouldDelegateToBranchService() {
        // Arrange
        UUID merchantId = UUID.randomUUID();
        UUID branchId = UUID.randomUUID();
        BranchUpsertedEvent event = new BranchUpsertedEvent(
                branchId,
                merchantId,
                "123 Main Street",
                41.311,
                69.24,
                "Asia/Tashkent",
                false,
                List.of(new OpeningHoursPayload(DayOfWeek.MONDAY, LocalTime.of(8, 0), LocalTime.of(18, 0))),
                BranchStatus.OPEN);

        // Act
        consumer.consume(envelope(MerchantEventType.BRANCH_UPSERTED, event));

        // Assert
        ArgumentCaptor<BranchUpsertedEvent> captor = ArgumentCaptor.forClass(BranchUpsertedEvent.class);
        verify(branchService).upsert(captor.capture());
        assertThat(captor.getValue()).isEqualTo(event);
        verifyNoInteractions(merchantService);
    }

    @Test
    void consume_whenEventTypeIsUnknown_shouldThrowUnsupportedMerchantEventTypeException() {
        // Arrange
        EventEnvelope envelope = new EventEnvelope(
                UUID.randomUUID(),
                "merchant.deleted",
                objectMapper.valueToTree(new MerchantUpsertedEvent(
                        UUID.randomUUID(), "Starbucks", MerchantStatus.ACTIVE)));

        // Act & Assert
        assertThatThrownBy(() -> consumer.consume(envelope))
                .isInstanceOf(UnsupportedMerchantEventTypeException.class)
                .hasMessageContaining("merchant.deleted");
        verifyNoInteractions(merchantService, branchService);
    }

    @Test
    void consume_whenMerchantPayloadDoesNotMatchContract_shouldThrowInvalidMerchantEventPayloadException() {
        // Arrange
        UUID eventId = UUID.randomUUID();
        EventEnvelope envelope = new EventEnvelope(
                eventId,
                MerchantEventType.MERCHANT_UPSERTED.value(),
                objectMapper.valueToTree(Map.of("merchantId", "not-a-uuid")));

        // Act & Assert
        assertThatThrownBy(() -> consumer.consume(envelope))
                .isInstanceOf(InvalidMerchantEventPayloadException.class)
                .hasMessageContaining(MerchantEventType.MERCHANT_UPSERTED.value())
                .hasMessageContaining(eventId.toString());
        verifyNoInteractions(merchantService, branchService);
    }

    @Test
    void consume_whenBranchPayloadDoesNotMatchContract_shouldThrowInvalidMerchantEventPayloadException() {
        // Arrange
        UUID eventId = UUID.randomUUID();
        EventEnvelope envelope = new EventEnvelope(
                eventId,
                MerchantEventType.BRANCH_UPSERTED.value(),
                objectMapper.valueToTree(Map.of("branchId", "not-a-uuid")));

        // Act & Assert
        assertThatThrownBy(() -> consumer.consume(envelope))
                .isInstanceOf(InvalidMerchantEventPayloadException.class)
                .hasMessageContaining(MerchantEventType.BRANCH_UPSERTED.value())
                .hasMessageContaining(eventId.toString());
        verifyNoInteractions(merchantService, branchService);
    }

    private EventEnvelope envelope(MerchantEventType eventType, Object event) {
        return new EventEnvelope(
                UUID.randomUUID(),
                eventType.value(),
                objectMapper.valueToTree(event));
    }
}
