package com.fudly.listing.integration.merchant.application;

import com.fudly.common.merchant.MerchantUpsertedEvent;
import com.fudly.listing.integration.IntegrationTestBase;
import com.fudly.listing.merchant.application.MerchantService;
import com.fudly.listing.merchant.domain.model.Merchant;
import com.fudly.listing.merchant.domain.model.MerchantStatus;
import com.fudly.listing.merchant.domain.repository.MerchantRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class MerchantServiceIT extends IntegrationTestBase {
    private static final String MERCHANT_NAME = "Starbucks";
    private static final String UPDATED_MERCHANT_NAME = "Panera Bread";

    @Autowired
    private MerchantService merchantService;
    @Autowired
    private MerchantRepository merchantRepository;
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

    @ParameterizedTest
    @EnumSource(MerchantStatus.class)
    void upsert_whenMerchantIsNew_shouldPersistMerchantWithMappedStatus(MerchantStatus status) {
        // Arrange
        UUID merchantId = UUID.randomUUID();
        MerchantUpsertedEvent event = merchantEvent(merchantId, MERCHANT_NAME, status);

        // Act
        merchantService.upsert(event);

        // Assert
        Merchant stored = merchantState(merchantId);
        assertThat(stored.getId()).isEqualTo(merchantId);
        assertThat(stored.getName()).isEqualTo(MERCHANT_NAME);
        assertThat(stored.getStatus()).isEqualTo(status);
        assertThat(stored.getCreatedAt()).isNotNull();
        assertThat(stored.getUpdatedAt()).isNotNull();
        assertThat(merchantCount()).isEqualTo(1L);
    }

    @Test
    void upsert_whenMerchantAlreadyExists_shouldUpdateNameAndStatusWithoutDuplicating() {
        // Arrange
        UUID merchantId = UUID.randomUUID();
        merchantService.upsert(merchantEvent(merchantId, MERCHANT_NAME, MerchantStatus.ACTIVE));
        Instant initialCreatedAt = merchantState(merchantId).getCreatedAt();

        // Act
        merchantService.upsert(merchantEvent(merchantId, UPDATED_MERCHANT_NAME, MerchantStatus.SUSPENDED));

        // Assert
        assertThat(merchantCount()).isEqualTo(1L);
        Merchant stored = merchantState(merchantId);
        assertThat(stored.getId()).isEqualTo(merchantId);
        assertThat(stored.getName()).isEqualTo(UPDATED_MERCHANT_NAME);
        assertThat(stored.getStatus()).isEqualTo(MerchantStatus.SUSPENDED);
        assertThat(stored.getCreatedAt()).isEqualTo(initialCreatedAt);
        assertThat(stored.getUpdatedAt()).isNotNull();
    }

    @Test
    void upsert_whenSameEventDeliveredTwice_shouldKeepSingleMerchant() {
        // Arrange
        UUID merchantId = UUID.randomUUID();
        MerchantUpsertedEvent event = merchantEvent(merchantId, MERCHANT_NAME, MerchantStatus.ACTIVE);

        // Act
        merchantService.upsert(event);
        merchantService.upsert(event);

        // Assert
        assertThat(merchantCount()).isEqualTo(1L);
        Merchant stored = merchantState(merchantId);
        assertThat(stored.getId()).isEqualTo(merchantId);
        assertThat(stored.getName()).isEqualTo(MERCHANT_NAME);
        assertThat(stored.getStatus()).isEqualTo(MerchantStatus.ACTIVE);
    }

    private static MerchantUpsertedEvent merchantEvent(UUID merchantId, String name, MerchantStatus status) {
        return new MerchantUpsertedEvent(
                merchantId,
                name,
                com.fudly.common.merchant.MerchantStatus.valueOf(status.name()));
    }

    private Merchant merchantState(UUID merchantId) {
        return Objects.requireNonNull(transactionTemplate.execute(tx ->
                merchantRepository.findById(merchantId).orElseThrow()));
    }

    private long merchantCount() {
        return Objects.requireNonNull(transactionTemplate.execute(tx -> merchantRepository.count()));
    }

    private void cleanDatabase() {
        transactionTemplate.executeWithoutResult(tx -> merchantRepository.deleteAll());
    }
}
