package com.fudly.listing.branch.domain.model;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.time.zone.ZoneOffsetTransition;
import java.util.BitSet;
import java.util.List;

public record WeeklyOpeningSchedule(boolean open24x7, String timezone, List<OpeningHours> hours) {

    public record OpeningState(Boolean openNow, OffsetDateTime closesAt) {}

    public OpeningState stateAt(Instant instant) {
        if (open24x7) return new OpeningState(true, null);
        if (hours == null || hours.isEmpty()) return new OpeningState(null, null);

        BitSet openMinutes = new BitSet(OpeningHours.MINUTES_PER_WEEK);
        for (OpeningHours interval : hours) {
            for (OpeningHours.Span span : interval.toWeekSpans()) {
                openMinutes.set(span.start(), span.end());
            }
        }

        if (openMinutes.nextClearBit(0) == OpeningHours.MINUTES_PER_WEEK) {
            return new OpeningState(true, null);
        }

        ZonedDateTime now = instant.atZone(ZoneId.of(timezone));
        if (!openMinutes.get(minuteOfWeek(now))) return new OpeningState(false, null);
        return new OpeningState(true, nextClosing(now, openMinutes));
    }

    private OffsetDateTime nextClosing(ZonedDateTime current, BitSet openMinutes) {
        while (openMinutes.get(minuteOfWeek(current))) {
            int start = minuteOfWeek(current);
            int end = openMinutes.nextClearBit(start);
            if (end == OpeningHours.MINUTES_PER_WEEK) end += openMinutes.nextClearBit(0);

            ZonedDateTime closing = current.truncatedTo(ChronoUnit.MINUTES).plusMinutes(end - start);
            ZoneOffsetTransition transition = current.getZone().getRules().nextTransition(current.toInstant());
            if (transition == null || transition.getInstant().isAfter(closing.toInstant())) {
                return closing.toOffsetDateTime();
            }
            current = transition.getInstant().atZone(current.getZone());
        }

        return current.toOffsetDateTime();
    }

    private int minuteOfWeek(ZonedDateTime time) {
        return (time.getDayOfWeek().getValue() - 1) * OpeningHours.MINUTES_PER_DAY +
                time.getHour() * 60 + time.getMinute();
    }
}
