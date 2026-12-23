package com.fudly.listing.branch.application.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class BranchDetailsQuery {
    @DecimalMin("-90.0")
    @DecimalMax("90.0")
    private Double lat;

    @DecimalMin("-180.0")
    @DecimalMax("180.0")
    private Double lng;

    @AssertTrue(message = "lat and lng must be provided together")
    public boolean isCoordinatesPairValid() {
        return (lat == null) == (lng == null);
    }
}
