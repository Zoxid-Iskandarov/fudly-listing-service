package com.fudly.listing.merchant.application;

import com.fudly.common.merchant.MerchantStatus;
import com.fudly.common.merchant.MerchantUpsertedEvent;
import com.fudly.listing.merchant.domain.model.Merchant;
import com.fudly.listing.merchant.domain.repository.MerchantRepository;
import com.fudly.listing.merchant.infrastructure.kafka.mapper.MerchantEventMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class MerchantServiceTest {
    private static final UUID MERCHANT_ID = UUID.randomUUID();

    @Mock
    private MerchantRepository merchantRepository;
    @Mock
    private MerchantEventMapper merchantEventMapper;

    @InjectMocks
    private MerchantService merchantService;

    @Test
    void upsert_whenMerchantIsNew_shouldCreateMerchantMapEventAndSave() {
        // Arrange
        MerchantUpsertedEvent event = new MerchantUpsertedEvent(
                MERCHANT_ID, "Starbucks", MerchantStatus.ACTIVE);
        doReturn(Optional.empty()).when(merchantRepository).findById(MERCHANT_ID);
        doAnswer(invocation -> {
            Merchant merchant = invocation.getArgument(1);
            merchant.setId(event.merchantId());
            merchant.setName(event.name());
            merchant.setStatus(com.fudly.listing.merchant.domain.model.MerchantStatus.ACTIVE);
            return null;
        }).when(merchantEventMapper).updateEntity(eq(event), any(Merchant.class));

        // Act
        merchantService.upsert(event);

        // Assert
        ArgumentCaptor<Merchant> updatedCaptor = ArgumentCaptor.forClass(Merchant.class);
        verify(merchantEventMapper).updateEntity(eq(event), updatedCaptor.capture());
        ArgumentCaptor<Merchant> savedCaptor = ArgumentCaptor.forClass(Merchant.class);
        verify(merchantRepository).save(savedCaptor.capture());
        verify(merchantRepository).findById(MERCHANT_ID);
        assertThat(savedCaptor.getValue()).isSameAs(updatedCaptor.getValue());
        assertThat(savedCaptor.getValue().getId()).isEqualTo(MERCHANT_ID);
        assertThat(savedCaptor.getValue().getName()).isEqualTo("Starbucks");
        assertThat(savedCaptor.getValue().getStatus())
                .isEqualTo(com.fudly.listing.merchant.domain.model.MerchantStatus.ACTIVE);
    }

    @Test
    void upsert_whenMerchantExists_shouldUpdateExistingMerchantAndSaveWithoutCreatingNew() {
        // Arrange
        Merchant existing = new Merchant();
        existing.setId(MERCHANT_ID);
        existing.setName("Starbucks");
        existing.setStatus(com.fudly.listing.merchant.domain.model.MerchantStatus.ACTIVE);
        MerchantUpsertedEvent event = new MerchantUpsertedEvent(
                MERCHANT_ID, "Panera Bread", MerchantStatus.SUSPENDED);
        doReturn(Optional.of(existing)).when(merchantRepository).findById(MERCHANT_ID);
        doAnswer(invocation -> {
            Merchant merchant = invocation.getArgument(1);
            merchant.setName(event.name());
            merchant.setStatus(com.fudly.listing.merchant.domain.model.MerchantStatus.SUSPENDED);
            return null;
        }).when(merchantEventMapper).updateEntity(eq(event), any(Merchant.class));

        // Act
        merchantService.upsert(event);

        // Assert
        ArgumentCaptor<Merchant> updatedCaptor = ArgumentCaptor.forClass(Merchant.class);
        verify(merchantEventMapper).updateEntity(eq(event), updatedCaptor.capture());
        ArgumentCaptor<Merchant> savedCaptor = ArgumentCaptor.forClass(Merchant.class);
        verify(merchantRepository).save(savedCaptor.capture());
        verify(merchantRepository).findById(MERCHANT_ID);
        assertThat(updatedCaptor.getValue()).isSameAs(existing);
        assertThat(savedCaptor.getValue()).isSameAs(existing);
        assertThat(savedCaptor.getValue().getName()).isEqualTo("Panera Bread");
        assertThat(savedCaptor.getValue().getStatus())
                .isEqualTo(com.fudly.listing.merchant.domain.model.MerchantStatus.SUSPENDED);
    }
}
