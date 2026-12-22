package com.fudly.listing.branch.application;

import com.fudly.common.merchant.BranchUpsertedEvent;
import com.fudly.listing.branch.application.dto.NearbyBranchResponse;
import com.fudly.listing.branch.application.dto.NearbyBranchesQuery;
import com.fudly.listing.branch.application.mapper.BranchMapper;
import com.fudly.listing.branch.infrastructure.kafka.mapper.BranchEventMapper;
import com.fudly.listing.branch.domain.model.Branch;
import com.fudly.listing.branch.domain.model.OpeningHours;
import com.fudly.listing.branch.domain.model.WeeklyOpeningSchedule;
import com.fudly.listing.branch.domain.repository.BranchRepository;
import com.fudly.listing.branch.domain.repository.projection.NearbyBranchProjection;
import com.fudly.listing.config.AppProperties;
import com.fudly.listing.merchant.domain.repository.MerchantRepository;
import com.fudly.listing.shared.dto.PageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class BranchService {
    private final BranchRepository branchRepository;
    private final MerchantRepository merchantRepository;
    private final BranchEventMapper branchEventMapper;
    private final BranchMapper branchMapper;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final AppProperties appProperties;

    @Transactional
    public void upsert(BranchUpsertedEvent event) {
        Branch branch = branchRepository.findById(event.branchId())
                .orElseGet(Branch::new);
        branchEventMapper.updateEntity(event, branch);
        branch.setMerchant(merchantRepository.getReferenceById(event.merchantId()));

        branchRepository.save(branch);
    }

    public PageResponse<NearbyBranchResponse> getNearbyBranches(NearbyBranchesQuery query, Pageable pageable) {
        int radius = query.getRadiusMeters() != null
                ? query.getRadiusMeters() : appProperties.branch().nearby().defaultRadiusMeters();
        Instant now = clock.instant();

        Page<NearbyBranchProjection> branches = branchRepository.findNearby(
                query.getLat(), query.getLng(), radius, now, pageable);

        return PageResponse.from(branches.map(row -> branchMapper.toNearbyResponse(row, openingStateAt(row, now))));
    }

    private WeeklyOpeningSchedule.OpeningState openingStateAt(NearbyBranchProjection row, Instant now) {
        List<OpeningHours> hours = row.openingHoursJson() == null
                ? List.of()
                : objectMapper.readValue(row.openingHoursJson(), new TypeReference<>() {});

        return new WeeklyOpeningSchedule(row.open24x7(), row.timezone(), hours).stateAt(now);
    }
}
