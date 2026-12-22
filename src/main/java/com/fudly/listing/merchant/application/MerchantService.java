package com.fudly.listing.merchant.application;

import com.fudly.common.merchant.MerchantUpsertedEvent;
import com.fudly.listing.merchant.infrastructure.kafka.mapper.MerchantEventMapper;
import com.fudly.listing.merchant.domain.model.Merchant;
import com.fudly.listing.merchant.domain.repository.MerchantRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MerchantService {
    private final MerchantRepository merchantRepository;
    private final MerchantEventMapper merchantEventMapper;

    @Transactional
    public void upsert(MerchantUpsertedEvent event) {
        Merchant merchant = merchantRepository.findById(event.merchantId())
                .orElseGet(Merchant::new);
        merchantEventMapper.updateEntity(event, merchant);

        merchantRepository.save(merchant);
    }
}
