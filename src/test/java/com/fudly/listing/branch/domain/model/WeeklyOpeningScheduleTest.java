package com.fudly.listing.branch.domain.model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class WeeklyOpeningScheduleTest {
    private static final String TASHKENT_TIMEZONE = "Asia/Tashkent";

    @ParameterizedTest
    @CsvSource({
            "2026-10-25T02:15+02:00, 2026-10-25T02:30+02:00",
            "2026-10-25T02:15+01:00, 2026-10-25T02:30+01:00",
            "2026-03-29T01:45+01:00, 2026-03-29T03:00+02:00"
    })
    void stateAt_whenClocksChange_shouldReturnNextActualClosing(String current, String expected) {
        // Arrange
        WeeklyOpeningSchedule schedule = new WeeklyOpeningSchedule(false, "Europe/Berlin",
                List.of(hours(DayOfWeek.SUNDAY, 1, 0, 2, 30)));
        Instant now = OffsetDateTime.parse(current).toInstant();

        // Act
        WeeklyOpeningSchedule.OpeningState state = schedule.stateAt(now);

        // Assert
        assertThat(state.openNow()).isTrue();
        assertThat(state.closesAt()).isEqualTo(OffsetDateTime.parse(expected));
        assertThat(state.closesAt().toInstant()).isAfter(now);
    }

    @Test
    void stateAt_whenOpen24x7_shouldReturnAlwaysOpenWithoutClosingTime() {
        // Arrange
        WeeklyOpeningSchedule schedule = new WeeklyOpeningSchedule(true, null, null);

        // Act
        WeeklyOpeningSchedule.OpeningState state =
                schedule.stateAt(instantAt(DayOfWeek.MONDAY, 3, 0));

        // Assert
        assertThat(state).isEqualTo(new WeeklyOpeningSchedule.OpeningState(true, null));
    }

    @Test
    void stateAt_whenHoursAreNull_shouldReturnUndefinedOpeningState() {
        // Arrange
        WeeklyOpeningSchedule schedule = new WeeklyOpeningSchedule(false, TASHKENT_TIMEZONE, null);

        // Act
        WeeklyOpeningSchedule.OpeningState state = schedule.stateAt(instantAt(DayOfWeek.MONDAY, 12, 0));

        // Assert
        assertThat(state).isEqualTo(new WeeklyOpeningSchedule.OpeningState(null, null));
    }

    @Test
    void stateAt_whenHoursAreEmpty_shouldReturnUndefinedOpeningState() {
        // Arrange
        WeeklyOpeningSchedule schedule = new WeeklyOpeningSchedule(false, TASHKENT_TIMEZONE, List.of());

        // Act
        WeeklyOpeningSchedule.OpeningState state = schedule.stateAt(instantAt(DayOfWeek.MONDAY, 12, 0));

        // Assert
        assertThat(state).isEqualTo(new WeeklyOpeningSchedule.OpeningState(null, null));
    }

    @Test
    void stateAt_whenScheduleCoversWholeWeek_shouldReturnAlwaysOpenWithoutClosingTime() {
        // Arrange
        WeeklyOpeningSchedule schedule = new WeeklyOpeningSchedule(false, TASHKENT_TIMEZONE, fullWeekHours());

        // Act
        WeeklyOpeningSchedule.OpeningState state = schedule.stateAt(instantAt(DayOfWeek.MONDAY, 12, 0));

        // Assert
        assertThat(state).isEqualTo(new WeeklyOpeningSchedule.OpeningState(true, null));
    }

    @Test
    void stateAt_whenScheduleCoversNow_shouldReturnOpenWithClosingTime() {
        // Arrange
        WeeklyOpeningSchedule schedule = new WeeklyOpeningSchedule(
                false, TASHKENT_TIMEZONE, List.of(hours(DayOfWeek.MONDAY, 8, 0, 18, 0)));

        // Act
        WeeklyOpeningSchedule.OpeningState state =
                schedule.stateAt(instantAt(DayOfWeek.MONDAY, 12, 0));

        // Assert
        assertThat(state).isEqualTo(new WeeklyOpeningSchedule.OpeningState(
                true, OffsetDateTime.parse("2026-12-07T18:00:00+05:00")));
    }

    @Test
    void stateAt_whenNowIsAtOpeningBoundary_shouldReturnOpen() {
        // Arrange
        WeeklyOpeningSchedule schedule = new WeeklyOpeningSchedule(
                false, TASHKENT_TIMEZONE, List.of(hours(DayOfWeek.MONDAY, 8, 0, 18, 0)));

        // Act
        WeeklyOpeningSchedule.OpeningState state =
                schedule.stateAt(instantAt(DayOfWeek.MONDAY, 8, 0));

        // Assert
        assertThat(state).isEqualTo(new WeeklyOpeningSchedule.OpeningState(
                true, OffsetDateTime.parse("2026-12-07T18:00:00+05:00")));
    }

    @Test
    void stateAt_whenNowIsAtClosingBoundary_shouldReturnClosed() {
        // Arrange
        WeeklyOpeningSchedule schedule = new WeeklyOpeningSchedule(
                false, TASHKENT_TIMEZONE, List.of(hours(DayOfWeek.MONDAY, 8, 0, 18, 0)));

        // Act
        WeeklyOpeningSchedule.OpeningState state = schedule.stateAt(instantAt(DayOfWeek.MONDAY, 18, 0));

        // Assert
        assertThat(state).isEqualTo(new WeeklyOpeningSchedule.OpeningState(false, null));
    }

    @Test
    void stateAt_whenClosedNow_shouldReturnClosedState() {
        // Arrange
        WeeklyOpeningSchedule schedule = new WeeklyOpeningSchedule(
                false, TASHKENT_TIMEZONE, List.of(hours(DayOfWeek.MONDAY, 8, 0, 18, 0)));

        // Act
        WeeklyOpeningSchedule.OpeningState state = schedule.stateAt(instantAt(DayOfWeek.MONDAY, 19, 0));

        // Assert
        assertThat(state).isEqualTo(new WeeklyOpeningSchedule.OpeningState(false, null));
    }

    @Test
    void stateAt_whenOvernightShiftStartedPreviousDay_shouldReturnOpenWithNextDayClosing() {
        // Arrange
        WeeklyOpeningSchedule schedule = new WeeklyOpeningSchedule(
                false, TASHKENT_TIMEZONE, List.of(hours(DayOfWeek.SUNDAY, 22, 0, 2, 0)));

        // Act
        WeeklyOpeningSchedule.OpeningState state = schedule.stateAt(instantAt(DayOfWeek.MONDAY, 1, 0));

        // Assert
        assertThat(state).isEqualTo(new WeeklyOpeningSchedule.OpeningState(
                true, OffsetDateTime.parse("2026-12-07T02:00:00+05:00")));
    }

    @Test
    void stateAt_whenNowIsAtOvernightClosingBoundary_shouldReturnClosed() {
        // Arrange
        WeeklyOpeningSchedule schedule = new WeeklyOpeningSchedule(
                false, TASHKENT_TIMEZONE, List.of(hours(DayOfWeek.SUNDAY, 22, 0, 2, 0)));

        // Act
        WeeklyOpeningSchedule.OpeningState state = schedule.stateAt(instantAt(DayOfWeek.MONDAY, 2, 0));

        // Assert
        assertThat(state).isEqualTo(new WeeklyOpeningSchedule.OpeningState(false, null));
    }

    @Test
    void stateAt_whenIntervalsAreAdjacent_shouldReturnClosingOfLastInterval() {
        // Arrange
        WeeklyOpeningSchedule schedule = new WeeklyOpeningSchedule(
                false, TASHKENT_TIMEZONE, List.of(
                        hours(DayOfWeek.MONDAY, 8, 0, 13, 0),
                        hours(DayOfWeek.MONDAY, 13, 0, 18, 0)));

        // Act
        WeeklyOpeningSchedule.OpeningState state = schedule.stateAt(instantAt(DayOfWeek.MONDAY, 12, 30));

        // Assert
        assertThat(state).isEqualTo(new WeeklyOpeningSchedule.OpeningState(
                true, OffsetDateTime.parse("2026-12-07T18:00:00+05:00")));
    }

    @Test
    void stateAt_whenIntervalsAreAdjacentAcrossWeekBoundary_shouldReturnClosingAfterNextInterval() {
        // Arrange
        WeeklyOpeningSchedule schedule = new WeeklyOpeningSchedule(
                false, TASHKENT_TIMEZONE, List.of(
                        hours(DayOfWeek.SUNDAY, 22, 0, 2, 0),
                        hours(DayOfWeek.MONDAY, 2, 0, 4, 0)));

        // Act
        WeeklyOpeningSchedule.OpeningState state =schedule.stateAt(instantAt(DayOfWeek.MONDAY, 1, 0));

        // Assert
        assertThat(state).isEqualTo(new WeeklyOpeningSchedule.OpeningState(
                true, OffsetDateTime.parse("2026-12-07T04:00:00+05:00")));
    }

    @Test
    void stateAt_whenShiftWrapsAcrossWeek_shouldReturnNextWeekClosing() {
        // Arrange
        WeeklyOpeningSchedule schedule = new WeeklyOpeningSchedule(
                false, TASHKENT_TIMEZONE, List.of(hours(DayOfWeek.SUNDAY, 22, 0, 2, 0)));

        // Act
        WeeklyOpeningSchedule.OpeningState state = schedule.stateAt(instantAt(DayOfWeek.SUNDAY, 23, 0));

        // Assert
        assertThat(state).isEqualTo(new WeeklyOpeningSchedule.OpeningState(
                true, OffsetDateTime.parse("2026-12-14T02:00:00+05:00")));
    }

    private static List<OpeningHours> fullWeekHours() {
        return List.of(
                hours(DayOfWeek.MONDAY, 0, 0, 0, 0),
                hours(DayOfWeek.TUESDAY, 0, 0, 0, 0),
                hours(DayOfWeek.WEDNESDAY, 0, 0, 0, 0),
                hours(DayOfWeek.THURSDAY, 0, 0, 0, 0),
                hours(DayOfWeek.FRIDAY, 0, 0, 0, 0),
                hours(DayOfWeek.SATURDAY, 0, 0, 0, 0),
                hours(DayOfWeek.SUNDAY, 0, 0, 0, 0));
    }

    private static OpeningHours hours(
            DayOfWeek dayOfWeek, int opensAtHour, int opensAtMinute, int closesAtHour, int closesAtMinute) {
        return new OpeningHours(
                dayOfWeek,
                LocalTime.of(opensAtHour, opensAtMinute),
                LocalTime.of(closesAtHour, closesAtMinute));
    }

    private static Instant instantAt(DayOfWeek dayOfWeek, int hour, int minute) {
        return OffsetDateTime.parse("2026-12-07T00:00:00+05:00")
                .toLocalDate()
                .plusDays(dayOfWeek.getValue() - DayOfWeek.MONDAY.getValue())
                .atTime(hour, minute)
                .atZone(ZoneId.of(TASHKENT_TIMEZONE))
                .toInstant();
    }
}
