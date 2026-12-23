package com.fudly.listing.branch.domain.repository;

import com.fudly.listing.branch.domain.model.Branch;
import com.fudly.listing.branch.domain.repository.projection.BranchDetailsProjection;
import com.fudly.listing.branch.domain.repository.projection.NearbyBranchProjection;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface BranchRepository extends JpaRepository<Branch, UUID> {

    @EntityGraph(attributePaths = "merchant")
    @Query("select b from Branch b where b.id = :branchId")
    Optional<Branch> findWithMerchantById(@Param("branchId") UUID branchId);

    @Query(value = """
            SELECT b.id AS "branchId",
                   m.name AS "merchantName",
                   b.address AS "address",
                   CASE
                       WHEN CAST(:lat AS double precision) IS NULL
                           OR CAST(:lng AS double precision) IS NULL THEN NULL
                       ELSE CAST(ROUND(ST_Distance(b.location,
                               ST_SetSRID(ST_MakePoint(CAST(:lng AS double precision),
                                       CAST(:lat AS double precision)), 4326)::geography)) AS BIGINT)
                   END AS "distanceMeters",
                   b.open24x7 AS "open24x7",
                   b.timezone AS "timezone",
                   CAST(b.opening_hours AS text) AS "openingHoursJson"
            FROM branch b
            JOIN merchant m ON m.id = b.merchant_id
            WHERE b.id = :branchId
            AND b.status = 'OPEN'
            AND m.status = 'ACTIVE'
            """, nativeQuery = true)
    Optional<BranchDetailsProjection> findVisibleDetailsById(
            @Param("branchId") UUID branchId,
            @Param("lat") Double lat,
            @Param("lng") Double lng);

    @Query(value = """
            SELECT b.id AS "branchId",
                   m.name AS "merchantName",
                   b.address AS "address",
                   ST_Y(b.location::geometry) AS "latitude",
                   ST_X(b.location::geometry) AS "longitude",
                   CAST(ROUND(ST_Distance(b.location, ST_SetSRID(ST_MakePoint(:lng, :lat), 4326)::geography)) AS BIGINT)
                                   AS "distanceMeters",
                   lc.cnt AS "activeListingsCount",
                   lc.max_discount_percent AS "maxDiscountPercent",
                   b.open24x7 AS "open24x7",
                   b.timezone AS "timezone",
                   CAST(b.opening_hours AS text) AS "openingHoursJson"
            FROM branch b
            JOIN merchant m ON m.id = b.merchant_id
            JOIN LATERAL (
                SELECT count(*) AS cnt,
                       CAST(FLOOR(MAX((l.original_price - l.discounted_price) * 100.0 / l.original_price)) AS INTEGER)
                                AS max_discount_percent
                FROM listing l
                WHERE l.branch_id = b.id
                AND l.status = 'ACTIVE'
                AND l.expires_at > :now) lc ON lc.cnt > 0
            WHERE b.status = 'OPEN'
            AND m.status = 'ACTIVE'
            AND ST_DWithin(b.location, ST_SetSRID(ST_MakePoint(:lng, :lat), 4326)::geography, :radiusMeters)
            ORDER BY "distanceMeters", b.id
            """,
            countQuery = """
            SELECT count(*)
            FROM branch b
            JOIN merchant m ON m.id = b.merchant_id
            WHERE b.status = 'OPEN'
            AND m.status = 'ACTIVE'
            AND ST_DWithin(b.location, ST_SetSRID(ST_MakePoint(:lng, :lat), 4326)::geography, :radiusMeters)
            AND EXISTS (
                    SELECT 1
                    FROM listing l
                    WHERE l.branch_id = b.id
                    AND l.status = 'ACTIVE'
                    AND l.expires_at > :now)
            """, nativeQuery = true)
    Page<NearbyBranchProjection> findNearby(
            @Param("lat") double lat,
            @Param("lng") double lng,
            @Param("radiusMeters") int radiusMeters,
            @Param("now") Instant now,
            Pageable pageable);
}
