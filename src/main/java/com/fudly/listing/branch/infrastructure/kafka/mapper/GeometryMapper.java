package com.fudly.listing.branch.infrastructure.kafka.mapper;

import com.fudly.common.merchant.BranchUpsertedEvent;
import lombok.RequiredArgsConstructor;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.Point;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class GeometryMapper {
    private final GeometryFactory geometryFactory;

    public Point toPoint(BranchUpsertedEvent event) {
        return geometryFactory.createPoint(new Coordinate(event.longitude(), event.latitude()));
    }
}
