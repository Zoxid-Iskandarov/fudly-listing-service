package com.fudly.listing.branch.domain.repository;

import com.fudly.listing.branch.domain.model.Branch;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface BranchRepository extends JpaRepository<Branch, UUID> {

    @EntityGraph(attributePaths = "merchant")
    @Query("select b from Branch b where b.id = :branchId")
    Optional<Branch> findWithMerchantById(@Param("branchId") UUID branchId);
}
