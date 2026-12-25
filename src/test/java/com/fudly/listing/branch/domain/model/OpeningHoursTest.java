package com.fudly.listing.branch.domain.model;

import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class OpeningHoursTest {

    @Test
    void toWeekSpans_whenRegularDayShift_shouldReturnSingleSpan() {
        // Arrange
        OpeningHours hours = hours(DayOfWeek.MONDAY, 8, 0, 18, 0);

        // Act
        List<OpeningHours.Span> spans = hours.toWeekSpans();

        // Assert
        assertThat(spans).containsExactly(new OpeningHours.Span(480, 1_080));
    }

    @Test
    void toWeekSpans_whenOvernightShiftWithinWeek_shouldReturnSingleSpanAcrossDays() {
        // Arrange
        OpeningHours hours = hours(DayOfWeek.MONDAY, 22, 0, 2, 0);

        // Act
        List<OpeningHours.Span> spans = hours.toWeekSpans();

        // Assert
        assertThat(spans).containsExactly(new OpeningHours.Span(1_320, 1_560));
    }

    @Test
    void toWeekSpans_whenShiftWrapsAcrossWeekBoundary_shouldReturnTwoSpans() {
        // Arrange
        OpeningHours hours = hours(DayOfWeek.SUNDAY, 22, 0, 2, 0);

        // Act
        List<OpeningHours.Span> spans = hours.toWeekSpans();

        // Assert
        assertThat(spans).containsExactly(new OpeningHours.Span(9_960, 10_080), new OpeningHours.Span(0, 120));
    }

    @Test
    void toWeekSpans_whenShiftEndsAtEndOfWeek_shouldReturnSingleSpanWithoutWrap() {
        // Arrange
        OpeningHours hours = hours(DayOfWeek.SUNDAY, 22, 0, 0, 0);

        // Act
        List<OpeningHours.Span> spans = hours.toWeekSpans();

        // Assert
        assertThat(spans).containsExactly(new OpeningHours.Span(9_960, 10_080));
    }

    @Test
    void toWeekSpans_whenOpensAtEqualsClosesAt_shouldTreatShiftAsFullDay() {
        // Arrange
        OpeningHours hours = hours(DayOfWeek.MONDAY, 0, 0, 0, 0);

        // Act
        List<OpeningHours.Span> spans = hours.toWeekSpans();

        // Assert
        assertThat(spans).containsExactly(new OpeningHours.Span(0, 1_440));
    }

    private static OpeningHours hours(
            DayOfWeek dayOfWeek, int opensAtHour, int opensAtMinute, int closesAtHour, int closesAtMinute) {
        return new OpeningHours(
                dayOfWeek,
                LocalTime.of(opensAtHour, opensAtMinute),
                LocalTime.of(closesAtHour, closesAtMinute));
    }
}
