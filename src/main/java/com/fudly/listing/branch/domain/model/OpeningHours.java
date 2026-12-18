package com.fudly.listing.branch.domain.model;

import java.time.DayOfWeek;
import java.time.LocalTime;

public record OpeningHours(
        DayOfWeek dayOfWeek,
        LocalTime opensAt,
        LocalTime closesAt) {
}
