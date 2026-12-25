package com.fudly.listing.branch.infrastructure.kafka.mapper;

import com.fudly.common.merchant.BranchStatus;
import com.fudly.common.merchant.BranchUpsertedEvent;
import org.junit.jupiter.api.Test;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.Point;
import org.locationtech.jts.geom.PrecisionModel;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class GeometryMapperTest {
    private static final int SRID_WGS84 = 4326;
    private static final double LATITUDE = 41.311;
    private static final double LONGITUDE = 69.24;

    private final GeometryMapper geometryMapper =
            new GeometryMapper(new GeometryFactory(new PrecisionModel(), SRID_WGS84));

    @Test
    void toPoint_whenEventIsGiven_shouldCreatePointWithLongitudeAsXLatitudeAsYAndSrid() {
        // Arrange
        BranchUpsertedEvent event = new BranchUpsertedEvent(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "123 Main Street",
                LATITUDE,
                LONGITUDE,
                "Asia/Tashkent",
                false,
                List.of(),
                BranchStatus.OPEN);

        // Act
        Point point = geometryMapper.toPoint(event);

        // Assert
        assertThat(point.getX()).isEqualTo(LONGITUDE);
        assertThat(point.getY()).isEqualTo(LATITUDE);
        assertThat(point.getSRID()).isEqualTo(SRID_WGS84);
    }
}
