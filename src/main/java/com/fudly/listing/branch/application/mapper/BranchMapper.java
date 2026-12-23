package com.fudly.listing.branch.application.mapper;

import com.fudly.listing.branch.application.dto.BranchDetailsResponse;
import com.fudly.listing.branch.application.dto.NearbyBranchResponse;
import com.fudly.listing.branch.domain.model.WeeklyOpeningSchedule.OpeningState;
import com.fudly.listing.branch.domain.repository.projection.BranchDetailsProjection;
import com.fudly.listing.branch.domain.repository.projection.NearbyBranchProjection;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface BranchMapper {

    NearbyBranchResponse toNearbyResponse(NearbyBranchProjection row, OpeningState state);

    BranchDetailsResponse toDetailsResponse(BranchDetailsProjection row, OpeningState state);
}
