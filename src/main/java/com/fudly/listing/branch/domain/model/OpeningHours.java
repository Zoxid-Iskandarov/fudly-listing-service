package com.fudly.listing.branch.domain.model;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.List;

public record OpeningHours(
        DayOfWeek dayOfWeek,
        LocalTime opensAt,
        LocalTime closesAt) {

    public static final int MINUTES_PER_DAY = 24 * 60;
    public static final int MINUTES_PER_WEEK = 7 * MINUTES_PER_DAY;

    public List<Span> toWeekSpans() {
        int opensAtMinute = opensAt.toSecondOfDay() / 60;
        int duration = closesAt.toSecondOfDay() / 60 - opensAtMinute;

        if (duration <= 0) {
            duration += MINUTES_PER_DAY;
        }

        int start = (dayOfWeek.getValue() - 1) * MINUTES_PER_DAY + opensAtMinute;
        int end = start + duration;

        if (end <= MINUTES_PER_WEEK) {
            return List.of(new Span(start, end));
        }

        return List.of(new Span(start, MINUTES_PER_WEEK), new Span(0, end - MINUTES_PER_WEEK));
    }

    public record Span(int start, int end) {}
}
