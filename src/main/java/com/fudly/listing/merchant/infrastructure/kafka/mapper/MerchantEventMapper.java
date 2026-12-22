package com.fudly.listing.merchant.infrastructure.kafka.mapper;

import com.fudly.common.merchant.MerchantUpsertedEvent;
import com.fudly.listing.merchant.domain.model.Merchant;
import com.fudly.listing.merchant.domain.model.MerchantStatus;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;

@Mapper(componentModel = "spring")
public interface MerchantEventMapper {

    @Mapping(target = "id", source = "merchantId")
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    void updateEntity(MerchantUpsertedEvent event, @MappingTarget Merchant merchant);

    MerchantStatus toDomainStatus(com.fudly.common.merchant.MerchantStatus status);
}
