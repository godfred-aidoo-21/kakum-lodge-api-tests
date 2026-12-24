package com.kakum.lodge.tests.support.api;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.not;

/**
 * Unit tests for the contract schemas themselves. No API needed.
 *
 * <p>They prove the schemas check what the contract promises, and nothing more: a field added
 * later (as seasonal pricing will) must not fail a test, but a missing or wrongly typed field must.
 */
@Epic("Test suite helpers")
@Feature("Contract schemas")
@DisplayName("Contract schemas: strict on what is promised, tolerant of new fields")
class SchemasTest {

    /** A guest booking exactly as the API returns it today. */
    private static final String GUEST_BOOKING = """
            {"id": 7, "cabinId": 2, "checkIn": "2027-02-10", "checkOut": "2027-02-12",
             "guests": 2, "guestName": "Ama Mensah", "phone": "0244000111",
             "price": {"currency": "GHS", "total": 1800.00,
                       "nights": [{"date": "2027-02-10", "rate": 900.00},
                                  {"date": "2027-02-11", "rate": 900.00}]}}
            """;

    @Test
    @DisplayName("today's response matches")
    void currentResponseMatches() {
        assertThat(GUEST_BOOKING, Schemas.guestBooking());
    }

    @Test
    @DisplayName("a response with new fields, at any level, still matches")
    void newFieldsAreAllowed() {
        String withSeasonalPricing = GUEST_BOOKING
                .replace("\"guests\": 2", "\"guests\": 2, \"loyaltyTier\": \"gold\"")
                .replace("\"currency\": \"GHS\"", "\"currency\": \"GHS\", \"season\": \"HIGH\"")
                .replace("\"rate\": 900.00}", "\"rate\": 900.00, \"seasonalUplift\": 0.00}");

        assertThat(withSeasonalPricing, Schemas.guestBooking());
    }

    @Test
    @DisplayName("a response missing a promised field does not match")
    void missingFieldIsCaught() {
        String withoutCheckOut = GUEST_BOOKING.replace("\"checkOut\": \"2027-02-12\",", "");

        assertThat(withoutCheckOut, not(Schemas.guestBooking()));
    }

    @Test
    @DisplayName("a response with a field of the wrong type or format does not match")
    void wrongTypeIsCaught() {
        assertThat(GUEST_BOOKING.replace("\"guests\": 2", "\"guests\": \"two\""), not(Schemas.guestBooking()));
        assertThat(GUEST_BOOKING.replace("\"2027-02-10\", \"checkOut\"", "\"10/02/2027\", \"checkOut\""),
                not(Schemas.guestBooking()));
    }
}
