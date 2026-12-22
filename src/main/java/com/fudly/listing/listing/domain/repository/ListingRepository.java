package com.fudly.listing.listing.domain.repository;

import com.fudly.listing.listing.domain.model.Listing;
import com.fudly.listing.listing.domain.model.ListingStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface ListingRepository extends JpaRepository<Listing, UUID>, JpaSpecificationExecutor<Listing> {

    List<Listing> findAllByBranchIdAndStatusAndExpiresAtAfterOrderByCreatedAtDescIdAsc(
            UUID branchId, ListingStatus status, Instant expiresAt);

    @Query("select l.branchId from Listing l where l.id = :listingId")
    Optional<UUID> findBranchIdById(@Param("listingId") UUID listingId);

    @Modifying
    @Query("""
            update Listing l
            set l.status = com.fudly.listing.listing.domain.model.ListingStatus.EXPIRED,
                l.updatedAt = :now,
                l.version = l.version + 1
            where l.status = com.fudly.listing.listing.domain.model.ListingStatus.ACTIVE
              and l.expiresAt <= :now
            """)
    int expireOutdated(@Param("now") Instant now);
}
