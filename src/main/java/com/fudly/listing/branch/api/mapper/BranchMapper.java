package com.fudly.listing.branch.api.mapper;

import com.fudly.listing.branch.api.dto.NearbyBranchResponse;
import com.fudly.listing.branch.domain.repository.projection.NearbyBranchProjection;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface BranchMapper {

    NearbyBranchResponse toNearbyResponse(NearbyBranchProjection projection);
}