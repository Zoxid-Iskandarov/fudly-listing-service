package com.fudly.listing.branch.infrastructure.kafka.mapper;

import com.fudly.common.merchant.BranchUpsertedEvent;
import com.fudly.listing.branch.domain.model.Branch;
import com.fudly.listing.branch.domain.model.BranchStatus;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;

@Mapper(componentModel = "spring", uses = GeometryMapper.class)
public interface BranchEventMapper {

    @Mapping(target = "id", source = "branchId")
    @Mapping(target = "merchant", ignore = true)
    @Mapping(target = "location", source = ".")
    @Mapping(target = "openingHours", defaultExpression = "java(java.util.List.of())")
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    void updateEntity(BranchUpsertedEvent event, @MappingTarget Branch branch);

    BranchStatus toDomainStatus(com.fudly.common.merchant.BranchStatus status);
}
