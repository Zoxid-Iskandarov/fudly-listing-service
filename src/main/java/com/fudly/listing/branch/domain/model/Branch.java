package com.fudly.listing.branch.domain.model;

import com.fudly.listing.merchant.domain.model.Merchant;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;
import org.locationtech.jts.geom.Point;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Entity
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class Branch {
    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(nullable = false)
    private String address;

    @JdbcTypeCode(SqlTypes.GEOGRAPHY)
    @Column(nullable = false, columnDefinition = "geography(Point, 4326)")
    private Point location;

    @Column(nullable = false, length = 50)
    private String timezone;

    @Column(name = "open24x7", nullable = false)
    private boolean open24x7;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "opening_hours", columnDefinition = "jsonb")
    private List<OpeningHours> openingHours;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 50)
    private BranchStatus status;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "merchant_id", nullable = false)
    private Merchant merchant;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public Boolean openAt(Instant instant) {
        return openingStateAt(instant).openNow();
    }

    public OffsetDateTime closesAt(Instant instant) {
        return openingStateAt(instant).closesAt();
    }

    public WeeklyOpeningSchedule.OpeningState openingStateAt(Instant instant) {
        if (status != BranchStatus.OPEN) return new WeeklyOpeningSchedule.OpeningState(false, null);
        return new WeeklyOpeningSchedule(open24x7, timezone, openingHours).stateAt(instant);
    }
}
