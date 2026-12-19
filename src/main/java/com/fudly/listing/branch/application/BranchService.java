package com.fudly.listing.branch.application;

import com.fudly.common.merchant.BranchUpsertedEvent;
import com.fudly.listing.branch.application.mapper.BranchEventMapper;
import com.fudly.listing.branch.domain.model.Branch;
import com.fudly.listing.branch.domain.repository.BranchRepository;
import com.fudly.listing.merchant.domain.repository.MerchantRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class BranchService {
    private final BranchRepository branchRepository;
    private final MerchantRepository merchantRepository;
    private final BranchEventMapper branchEventMapper;

    @Transactional
    public void upsert(BranchUpsertedEvent event) {
        Branch branch = branchRepository.findById(event.branchId())
                .orElseGet(Branch::new);
        branchEventMapper.updateEntity(event, branch);
        branch.setMerchant(merchantRepository.getReferenceById(event.merchantId()));

        branchRepository.save(branch);
    }
}
