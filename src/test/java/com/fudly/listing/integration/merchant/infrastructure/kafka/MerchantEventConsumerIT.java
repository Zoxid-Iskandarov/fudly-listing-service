package com.fudly.listing.integration.merchant.infrastructure.kafka;

import com.fudly.common.EventEnvelope;
import com.fudly.common.merchant.BranchStatus;
import com.fudly.common.merchant.BranchUpsertedEvent;
import com.fudly.common.merchant.MerchantEventType;
import com.fudly.common.merchant.MerchantUpsertedEvent;
import com.fudly.common.merchant.OpeningHoursPayload;
import com.fudly.listing.branch.domain.model.Branch;
import com.fudly.listing.branch.domain.repository.BranchRepository;
import com.fudly.listing.integration.IntegrationTestBase;
import com.fudly.listing.integration.config.KafkaContainersConfig;
import com.fudly.listing.merchant.domain.model.Merchant;
import com.fudly.listing.merchant.domain.model.MerchantStatus;
import com.fudly.listing.merchant.domain.repository.MerchantRepository;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.kafka.autoconfigure.KafkaConnectionDetails;
import org.springframework.context.annotation.Import;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.test.utils.KafkaTestUtils;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.awaitility.Awaitility.await;

@Import(KafkaContainersConfig.class)
@TestPropertySource(properties = "spring.kafka.listener.auto-startup=true")
class MerchantEventConsumerIT extends IntegrationTestBase {
    private static final String TOPIC = "outbox.event.merchant";
    private static final String DLT_TOPIC = TOPIC + "-dlt";
    private static final Duration AWAIT_TIMEOUT = Duration.ofSeconds(15);

    @Autowired
    private KafkaTemplate<String, EventEnvelope> kafkaTemplate;
    @Autowired
    private KafkaConnectionDetails kafkaConnectionDetails;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private MerchantRepository merchantRepository;
    @Autowired
    private BranchRepository branchRepository;
    @Autowired
    private PlatformTransactionManager transactionManager;

    private TransactionTemplate transactionTemplate;

    @BeforeEach
    void setUp() {
        transactionTemplate = new TransactionTemplate(transactionManager);
        cleanDatabase();
    }

    @AfterEach
    void tearDown() {
        cleanDatabase();
    }

    @Test
    void consume_whenMerchantUpsertedEnvelope_shouldPersistMerchant() throws Exception {
        // Arrange
        UUID merchantId = UUID.randomUUID();
        MerchantUpsertedEvent event = merchantEvent(merchantId, "Starbucks", MerchantStatus.ACTIVE);

        // Act
        send(MerchantEventType.MERCHANT_UPSERTED, merchantId, event);

        // Assert
        await().atMost(AWAIT_TIMEOUT).untilAsserted(() -> {
            Merchant stored = merchantState(merchantId);
            assertThat(stored).isNotNull();
            assertThat(stored.getName()).isEqualTo("Starbucks");
            assertThat(stored.getStatus()).isEqualTo(MerchantStatus.ACTIVE);
        });
    }

    @Test
    void consume_whenBranchUpsertedEnvelope_shouldPersistBranch() throws Exception {
        // Arrange
        UUID merchantId = UUID.randomUUID();
        UUID branchId = UUID.randomUUID();
        MerchantUpsertedEvent merchantEvent = merchantEvent(merchantId, "Starbucks", MerchantStatus.ACTIVE);
        BranchUpsertedEvent branchEvent = new BranchUpsertedEvent(
                branchId,
                merchantId,
                "123 Main Street",
                41.311,
                69.24,
                "Asia/Tashkent",
                false,
                List.of(new OpeningHoursPayload(DayOfWeek.MONDAY, LocalTime.of(8, 0), LocalTime.of(18, 0))),
                BranchStatus.OPEN);
        send(MerchantEventType.MERCHANT_UPSERTED, merchantId, merchantEvent);

        // Act
        send(MerchantEventType.BRANCH_UPSERTED, merchantId, branchEvent);

        // Assert
        await().atMost(AWAIT_TIMEOUT).untilAsserted(() -> {
            Branch stored = branchWithMerchant(branchId);
            assertThat(stored).isNotNull();
            assertThat(stored.getMerchant().getId()).isEqualTo(merchantId);
            assertThat(stored.getAddress()).isEqualTo("123 Main Street");
            assertThat(stored.getLocation().getY()).isCloseTo(41.311, within(1e-6));
            assertThat(stored.getLocation().getX()).isCloseTo(69.24, within(1e-6));
        });
    }

    @Test
    void consume_whenEventIsNotProcessable_shouldPublishItToDlt() throws Exception {
        // Arrange
        UUID merchantId = UUID.randomUUID();
        UUID unknownTypeEventId = UUID.randomUUID();
        UUID invalidMerchantPayloadEventId = UUID.randomUUID();
        UUID invalidBranchPayloadEventId = UUID.randomUUID();
        EventEnvelope unknownTypeEnvelope = new EventEnvelope(
                unknownTypeEventId,
                "merchant.deleted",
                objectMapper.valueToTree(merchantEvent(merchantId, "Starbucks", MerchantStatus.ACTIVE)));
        EventEnvelope invalidMerchantPayloadEnvelope = new EventEnvelope(
                invalidMerchantPayloadEventId,
                MerchantEventType.MERCHANT_UPSERTED.value(),
                objectMapper.valueToTree(Map.of("merchantId", "not-a-uuid")));
        EventEnvelope invalidBranchPayloadEnvelope = new EventEnvelope(
                invalidBranchPayloadEventId,
                MerchantEventType.BRANCH_UPSERTED.value(),
                objectMapper.valueToTree(Map.of("branchId", "not-a-uuid")));

        // Act
        kafkaTemplate.send(TOPIC, merchantId.toString(), unknownTypeEnvelope).get(5, TimeUnit.SECONDS);
        kafkaTemplate.send(TOPIC, merchantId.toString(), invalidMerchantPayloadEnvelope).get(5, TimeUnit.SECONDS);
        kafkaTemplate.send(TOPIC, merchantId.toString(), invalidBranchPayloadEnvelope).get(5, TimeUnit.SECONDS);

        // Assert
        List<ConsumerRecord<String, String>> dltRecords = awaitDltRecords(3);
        List<EventEnvelope> dltEnvelopes = dltRecords.stream()
                .map(record -> objectMapper.readValue(record.value(), EventEnvelope.class))
                .toList();
        assertThat(dltRecords).extracting(ConsumerRecord::key).containsOnly(merchantId.toString());
        assertThat(dltEnvelopes)
                .extracting(EventEnvelope::eventId)
                .containsExactlyInAnyOrder(
                        unknownTypeEventId,
                        invalidMerchantPayloadEventId,
                        invalidBranchPayloadEventId);
        assertThat(merchantState(merchantId)).isNull();
        assertThat(branchCount()).isZero();
    }

    private void send(MerchantEventType eventType, UUID merchantId, Object event) throws Exception {
        EventEnvelope envelope = new EventEnvelope(
                UUID.randomUUID(),
                eventType.value(),
                objectMapper.valueToTree(event));

        kafkaTemplate.send(TOPIC, merchantId.toString(), envelope).get(5, TimeUnit.SECONDS);
    }

    private List<ConsumerRecord<String, String>> awaitDltRecords(int expectedRecords) {
        Map<String, Object> properties = KafkaTestUtils.consumerProps(
                kafkaConnectionDetails.getBootstrapServers().getFirst(),
                "dlt-test-" + UUID.randomUUID(),
                false);
        properties.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);

        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(properties)) {
            consumer.subscribe(List.of(DLT_TOPIC));
            ConsumerRecords<String, String> records =
                    KafkaTestUtils.getRecords(consumer, Duration.ofSeconds(15), expectedRecords);
            List<ConsumerRecord<String, String>> result = new ArrayList<>();
            records.forEach(result::add);

            return result;
        }
    }

    private static MerchantUpsertedEvent merchantEvent(UUID merchantId, String name, MerchantStatus status) {
        return new MerchantUpsertedEvent(
                merchantId,
                name,
                com.fudly.common.merchant.MerchantStatus.valueOf(status.name()));
    }

    private Merchant merchantState(UUID merchantId) {
        return transactionTemplate.execute(tx -> merchantRepository.findById(merchantId).orElse(null));
    }

    private Branch branchWithMerchant(UUID branchId) {
        return transactionTemplate.execute(tx ->
                branchRepository.findWithMerchantById(branchId).orElse(null));
    }

    private long branchCount() {
        return Objects.requireNonNull(transactionTemplate.execute(tx -> branchRepository.count()));
    }

    private void cleanDatabase() {
        transactionTemplate.executeWithoutResult(tx -> {
            branchRepository.deleteAll();
            merchantRepository.deleteAll();
        });
    }
}
