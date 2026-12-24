package com.kakum.lodge.tests.support;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

/**
 * A check-in and check-out date pair.
 *
 * <p>It deliberately does not check that check-out is after check-in: validation tests need
 * to send invalid stays to prove the API rejects them.
 */
public record Stay(LocalDate checkIn, LocalDate checkOut) {

    public Stay {
        Objects.requireNonNull(checkIn, "checkIn");
        Objects.requireNonNull(checkOut, "checkOut");
    }

    /** A stay of {@code nights} nights that checks in {@code daysFromToday} days from today. */
    public static Stay startingIn(int daysFromToday, int nights) {
        LocalDate checkIn = TestDates.daysFromToday(daysFromToday);
        return new Stay(checkIn, checkIn.plusDays(nights));
    }

    /** The number of nights; zero or negative for an invalid stay. */
    public long nights() {
        return ChronoUnit.DAYS.between(checkIn, checkOut);
    }

    /** The stay of {@code nights} nights that checks in on this stay's check-out day. */
    public Stay followedBy(int nights) {
        return new Stay(checkOut, checkOut.plusDays(nights));
    }

    /** The stay of {@code nights} nights that checks out on this stay's check-in day. */
    public Stay precededBy(int nights) {
        return new Stay(checkIn.minusDays(nights), checkIn);
    }

    /** The same length of stay, moved {@code days} later (or earlier, if negative). */
    public Stay shiftedBy(int days) {
        return new Stay(checkIn.plusDays(days), checkOut.plusDays(days));
    }
}
