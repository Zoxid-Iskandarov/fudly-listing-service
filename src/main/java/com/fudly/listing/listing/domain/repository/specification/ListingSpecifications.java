package com.fudly.listing.listing.domain.repository.specification;

import com.fudly.listing.listing.domain.model.Listing;
import com.fudly.listing.listing.domain.model.ListingStatus;
import com.fudly.listing.listing.domain.model.Listing_;
import org.springframework.data.jpa.domain.Specification;

import java.util.Objects;
import java.util.UUID;

public final class ListingSpecifications {

    private ListingSpecifications() {
    }

    public static Specification<Listing> belongsToBranch(UUID branchId) {
        return (root, query, criteriaBuilder) ->
                criteriaBuilder.equal(root.get(Listing_.branchId), branchId);
    }

    public static Specification<Listing> hasStatus(ListingStatus status) {
        return (root, query, criteriaBuilder) -> Objects.isNull(status)
                ? criteriaBuilder.conjunction()
                : criteriaBuilder.equal(root.get(Listing_.status), status);
    }
}
