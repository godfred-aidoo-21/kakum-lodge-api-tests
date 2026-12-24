package com.kakum.lodge.tests.support;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Unit tests for the date arithmetic every API test relies on. No API needed. */
@Epic("Test suite helpers")
@Feature("Dates")
class StayTest {

    private static final LocalDate FEB_10 = LocalDate.of(2027, 2, 10);
    private static final LocalDate FEB_13 = LocalDate.of(2027, 2, 13);

    @Test
    @DisplayName("startingIn checks in the given number of days from today, for the given nights")
    void startingInIsRelativeToToday() {
        Stay stay = Stay.startingIn(30, 3);

        assertAll(
                () -> assertEquals(TestDates.daysFromToday(30), stay.checkIn()),
                () -> assertEquals(TestDates.daysFromToday(33), stay.checkOut()),
                () -> assertEquals(3, stay.nights()));
    }

    @Test
    @DisplayName("followedBy checks in on the previous stay's check-out day")
    void followedByStartsOnCheckOutDay() {
        Stay next = new Stay(FEB_10, FEB_13).followedBy(2);

        assertEquals(new Stay(FEB_13, LocalDate.of(2027, 2, 15)), next);
    }

    @Test
    @DisplayName("precededBy checks out on the next stay's check-in day")
    void precededByEndsOnCheckInDay() {
        Stay previous = new Stay(FEB_10, FEB_13).precededBy(2);

        assertEquals(new Stay(LocalDate.of(2027, 2, 8), FEB_10), previous);
    }

    @Test
    @DisplayName("shiftedBy moves both dates and keeps the length")
    void shiftedByKeepsLength() {
        Stay shifted = new Stay(FEB_10, FEB_13).shiftedBy(-1);

        assertAll(
                () -> assertEquals(new Stay(LocalDate.of(2027, 2, 9), LocalDate.of(2027, 2, 12)), shifted),
                () -> assertEquals(3, shifted.nights()));
    }

    @Test
    @DisplayName("an invalid stay can be built, so validation tests can send one")
    void allowsCheckOutNotAfterCheckIn() {
        assertEquals(-3, new Stay(FEB_13, FEB_10).nights());
    }

    @Test
    @DisplayName("null dates are rejected; missing fields are tested through the request builder")
    void rejectsNullDates() {
        assertThrows(NullPointerException.class, () -> new Stay(null, FEB_13));
    }
}
