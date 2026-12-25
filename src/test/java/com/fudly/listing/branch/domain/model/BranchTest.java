package com.fudly.listing.branch.domain.model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class BranchTest {
    private static final String TASHKENT_TIMEZONE = "Asia/Tashkent";

    @Test
    void openingStateAt_whenStatusIsOpen_shouldReturnStateFromSchedule() {
        // Arrange
        Branch branch = branch(BranchStatus.OPEN, false,
                List.of(hours(DayOfWeek.MONDAY, 8, 0, 18, 0)));

        // Act
        WeeklyOpeningSchedule.OpeningState state = branch.openingStateAt(instantAt(DayOfWeek.MONDAY, 12, 0));

        // Assert
        assertThat(state).isEqualTo(new WeeklyOpeningSchedule.OpeningState(
                true, OffsetDateTime.parse("2026-12-07T18:00:00+05:00")));
    }

    @ParameterizedTest
    @EnumSource(value = BranchStatus.class, names = {"TEMPORARILY_CLOSED", "CLOSED"})
    void openingStateAt_whenStatusIsNotOpen_shouldReturnClosedStateRegardlessOfSchedule(BranchStatus status) {
        // Arrange
        Branch branch = new Branch();
        branch.setStatus(status);
        branch.setOpen24x7(true);
        branch.setTimezone(null);
        branch.setOpeningHours(null);

        // Act
        WeeklyOpeningSchedule.OpeningState state = branch.openingStateAt(instantAt(DayOfWeek.MONDAY, 12, 0));

        // Assert
        assertThat(state).isEqualTo(new WeeklyOpeningSchedule.OpeningState(false, null));
    }

    @Test
    void openAt_whenStatusIsOpenAndScheduleCoversNow_shouldReturnTrue() {
        // Arrange
        Branch branch = branch(BranchStatus.OPEN, true, List.of());

        // Act
        Boolean open = branch.openAt(instantAt(DayOfWeek.MONDAY, 12, 0));

        // Assert
        assertThat(open).isTrue();
    }

    @Test
    void openAt_whenStatusIsOpenAndScheduleIsClosedNow_shouldReturnFalse() {
        // Arrange
        Branch branch = branch(BranchStatus.OPEN, false,
                List.of(hours(DayOfWeek.MONDAY, 8, 0, 18, 0)));

        // Act
        Boolean open = branch.openAt(instantAt(DayOfWeek.MONDAY, 19, 0));

        // Assert
        assertThat(open).isFalse();
    }

    @ParameterizedTest
    @EnumSource(value = BranchStatus.class, names = {"TEMPORARILY_CLOSED", "CLOSED"})
    void openAt_whenStatusIsNotOpen_shouldReturnFalse(BranchStatus status) {
        // Arrange
        Branch branch = branch(status, true, List.of());

        // Act
        Boolean open = branch.openAt(instantAt(DayOfWeek.MONDAY, 12, 0));

        // Assert
        assertThat(open).isFalse();
    }

    @Test
    void closesAt_whenStatusIsOpen_shouldReturnClosingTime() {
        // Arrange
        Branch branch = branch(BranchStatus.OPEN, false,
                List.of(hours(DayOfWeek.MONDAY, 8, 0, 18, 0)));

        // Act
        OffsetDateTime closesAt = branch.closesAt(instantAt(DayOfWeek.MONDAY, 12, 0));

        // Assert
        assertThat(closesAt).isEqualTo(OffsetDateTime.parse("2026-12-07T18:00:00+05:00"));
    }

    @Test
    void closesAt_whenStatusIsOpenAndScheduleIsClosedNow_shouldReturnNull() {
        // Arrange
        Branch branch = branch(BranchStatus.OPEN, false,
                List.of(hours(DayOfWeek.MONDAY, 8, 0, 18, 0)));

        // Act
        OffsetDateTime closesAt = branch.closesAt(instantAt(DayOfWeek.MONDAY, 19, 0));

        // Assert
        assertThat(closesAt).isNull();
    }

    @ParameterizedTest
    @EnumSource(value = BranchStatus.class, names = {"TEMPORARILY_CLOSED", "CLOSED"})
    void closesAt_whenStatusIsNotOpen_shouldReturnNull(BranchStatus status) {
        // Arrange
        Branch branch = branch(status, true, List.of());

        // Act
        OffsetDateTime closesAt = branch.closesAt(instantAt(DayOfWeek.MONDAY, 12, 0));

        // Assert
        assertThat(closesAt).isNull();
    }

    private static Branch branch(BranchStatus status, boolean open24x7, List<OpeningHours> openingHours) {
        Branch branch = new Branch();
        branch.setStatus(status);
        branch.setOpen24x7(open24x7);
        branch.setOpeningHours(openingHours);
        branch.setTimezone(TASHKENT_TIMEZONE);
        return branch;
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
