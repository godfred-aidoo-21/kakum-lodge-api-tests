package com.kakum.lodge.tests.booking;

import com.kakum.lodge.tests.config.BaseApiTest;
import com.kakum.lodge.tests.support.Stay;
import com.kakum.lodge.tests.support.tags.Smoke;
import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.restassured.response.Response;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.math.BigDecimal;
import java.util.Map;
import java.util.stream.Stream;

import static com.kakum.lodge.tests.support.TestData.newIdempotencyKey;
import static com.kakum.lodge.tests.support.api.ApiPaths.*;
import static com.kakum.lodge.tests.support.api.ApiResponses.created;
import static com.kakum.lodge.tests.support.api.ApiResponses.fieldError;
import static com.kakum.lodge.tests.support.api.ApiResponses.noContent;
import static com.kakum.lodge.tests.support.api.ApiResponses.ok;
import static com.kakum.lodge.tests.support.api.Schemas.availability;
import static com.kakum.lodge.tests.support.api.Schemas.guestBooking;
import static com.kakum.lodge.tests.support.request.BookingRequestBuilder.aGuestBooking;
import static com.kakum.lodge.tests.support.request.CabinRequestBuilder.aCabin;
import static io.restassured.RestAssured.given;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.params.provider.Arguments.arguments;

/**
 * Availability: the booked dates in a window and, when the cabin is free, a price quote, so a
 * guest's app can show what is taken and what a stay costs before the guest commits.
 */
@Epic("Guest booking")
@Feature("Availability")
@DisplayName("Availability: booked dates and a price quote before booking")
class AvailabilityTest extends BaseApiTest {

    private static final BigDecimal NIGHTLY_RATE = new BigDecimal("750.00");
    private static final int MAX_NIGHTS = 90;

    private long cabinId;

    @BeforeEach
    void givenACabin() {
        cabinId = fixtures.givenCabin(aCabin().nightlyRate(NIGHTLY_RATE));
    }

    @Nested
    @DisplayName("a cabin that is free for the window")
    class FreeCabin {

        @Test
        @DisplayName("is available, lists no bookings, and quotes every night at the cabin's rate")
        @Smoke
        void isAvailableWithQuote() {
            Stay window = Stay.startingIn(30, 4);

            given()
                .spec(LODGE_API)
                .queryParam("from", window.checkIn().toString())
                .queryParam("to", window.checkOut().toString())
            .when()
                .get(CABIN_AVAILABILITY, cabinId)
            .then()
                .spec(ok(availability()))
                .header("Cache-Control", containsString("no-store"))
                .body("cabinId", equalTo((int) cabinId))
                .body("from", equalTo(window.checkIn().toString()))
                .body("to", equalTo(window.checkOut().toString()))
                .body("available", equalTo(true))
                .body("bookedRanges", empty())
                .body("quote.nights", hasSize(4))
                .body("quote.nights.rate", everyItem(comparesEqualTo(NIGHTLY_RATE)))
                .body("quote.total", comparesEqualTo(NIGHTLY_RATE.multiply(BigDecimal.valueOf(4))));
        }

        @Test
        @DisplayName("the quote is exactly the price a booking for those dates then gets")
        void quoteMatchesBookingPrice() {
            Stay stay = Stay.startingIn(30, 3);

            Map<String, Object> quote =
                    given()
                        .spec(LODGE_API)
                        .queryParam("from", stay.checkIn().toString())
                        .queryParam("to", stay.checkOut().toString())
                    .when()
                        .get(CABIN_AVAILABILITY, cabinId)
                    .then()
                        .spec(ok(availability()))
                        .extract().jsonPath().getMap("quote");

            Map<String, Object> bookedPrice =
                    given()
                        .spec(LODGE_API)
                        .header(IDEMPOTENCY_KEY_HEADER, newIdempotencyKey())
                        .body(aGuestBooking().stay(stay).build())
                    .when()
                        .post(CABIN_BOOKINGS, cabinId)
                    .then()
                        .spec(created(guestBooking()))
                        .extract().jsonPath().getMap("price");

            assertThat(bookedPrice, equalTo(quote));
        }
    }

    @Nested
    @DisplayName("a cabin with bookings")
    class BookedCabin {

        /** Two separate stays with free nights between them. */
        private static final Stay FIRST = Stay.startingIn(30, 3);
        private static final Stay SECOND = Stay.startingIn(36, 2);
        private static final String GUEST_NAME = "Abena Owusu";
        private static final String PHONE = "0551234567";

        private long firstBookingId;

        @BeforeEach
        void givenTwoBookings() {
            // Booked in reverse order, to show the API sorts the ranges itself.
            fixtures.givenGuestBooking(cabinId, aGuestBooking().stay(SECOND), newIdempotencyKey());
            firstBookingId = fixtures.givenGuestBooking(cabinId,
                    aGuestBooking().stay(FIRST).guestName(GUEST_NAME).phone(PHONE), newIdempotencyKey());
        }

        @Test
        @DisplayName("is not available, lists every booked range in date order, and gives no quote")
        void isUnavailableWithRanges() {
            Stay window = new Stay(FIRST.checkIn(), SECOND.checkOut());

            given()
                .spec(LODGE_API)
                .queryParam("from", window.checkIn().toString())
                .queryParam("to", window.checkOut().toString())
            .when()
                .get(CABIN_AVAILABILITY, cabinId)
            .then()
                .spec(ok(availability()))
                .body("available", equalTo(false))
                .body("bookedRanges.checkIn", contains(FIRST.checkIn().toString(), SECOND.checkIn().toString()))
                .body("bookedRanges.checkOut", contains(FIRST.checkOut().toString(), SECOND.checkOut().toString()))
                .body("quote", nullValue());
        }

        @Test
        @DisplayName("lists a booking that only partly overlaps the window")
        void listsPartialOverlap() {
            Stay window = FIRST.shiftedBy(2);

            given()
                .spec(LODGE_API)
                .queryParam("from", window.checkIn().toString())
                .queryParam("to", window.checkOut().toString())
            .when()
                .get(CABIN_AVAILABILITY, cabinId)
            .then()
                .spec(ok(availability()))
                .body("available", equalTo(false))
                .body("bookedRanges.checkIn", hasItem(FIRST.checkIn().toString()));
        }

        @Test
        @DisplayName("is available for a window that ends on a booking's check-in day")
        void touchingWindowIsAvailable() {
            Stay window = FIRST.precededBy(2);

            given()
                .spec(LODGE_API)
                .queryParam("from", window.checkIn().toString())
                .queryParam("to", window.checkOut().toString())
            .when()
                .get(CABIN_AVAILABILITY, cabinId)
            .then()
                .spec(ok(availability()))
                .body("available", equalTo(true))
                .body("bookedRanges", empty())
                .body("quote", notNullValue());
        }

        @Test
        @DisplayName("no longer lists a booking once it is cancelled")
        void cancelledBookingIsNotListed() {
            given()
                .spec(LODGE_API)
            .when()
                .delete(BOOKING, firstBookingId)
            .then()
                .spec(noContent());

            given()
                .spec(LODGE_API)
                .queryParam("from", FIRST.checkIn().toString())
                .queryParam("to", FIRST.checkOut().toString())
            .when()
                .get(CABIN_AVAILABILITY, cabinId)
            .then()
                .spec(ok(availability()))
                .body("available", equalTo(true));
        }

        @Test
        @DisplayName("never reveals who booked: no guest names or phone numbers")
        void revealsNoGuestDetails() {
            String body =
                    given()
                        .spec(LODGE_API)
                        .queryParam("from", FIRST.checkIn().toString())
                        .queryParam("to", SECOND.checkOut().toString())
                    .when()
                        .get(CABIN_AVAILABILITY, cabinId)
                    .then()
                        .spec(ok(availability()))
                        .extract().asString();

            assertThat(body, not(containsString(GUEST_NAME)));
            assertThat(body, not(containsString(PHONE)));
        }
    }

    @Nested
    @DisplayName("an invalid window → 400 naming the parameter")
    class InvalidWindow {

        static Stream<Arguments> invalidWindows() {
            Stay valid = Stay.startingIn(30, 3);
            return Stream.of(
                    arguments("to before from", valid.checkOut().toString(), valid.checkIn().toString(), "to"),
                    arguments("to on the same day as from", valid.checkIn().toString(), valid.checkIn().toString(), "to"),
                    arguments("from in the past", Stay.startingIn(-1, 3).checkIn().toString(),
                            Stay.startingIn(-1, 3).checkOut().toString(), "from"),
                    arguments("a window one night longer than the maximum", valid.checkIn().toString(),
                            valid.checkIn().plusDays(MAX_NIGHTS + 1).toString(), "to"),
                    arguments("from badly formatted", "10/02/2027", valid.checkOut().toString(), "from"),
                    arguments("to badly formatted", valid.checkIn().toString(), "not-a-date", "to"));
        }

        @ParameterizedTest(name = "{0} → 400 naming {3}")
        @MethodSource("invalidWindows")
        void isRejected(String description, String from, String to, String expectedParameter) {
            given()
                .spec(LODGE_API)
                .queryParam("from", from)
                .queryParam("to", to)
            .when()
                .get(CABIN_AVAILABILITY, cabinId)
            .then()
                .spec(fieldError(expectedParameter))
                .body("fields", aMapWithSize(1));
        }

        @Test
        @DisplayName("from missing → 400 naming from")
        void fromMissing() {
            given()
                .spec(LODGE_API)
                .queryParam("to", Stay.startingIn(30, 3).checkOut().toString())
            .when()
                .get(CABIN_AVAILABILITY, cabinId)
            .then()
                .spec(fieldError("from"));
        }

        @Test
        @DisplayName("to missing → 400 naming to")
        void toMissing() {
            given()
                .spec(LODGE_API)
                .queryParam("from", Stay.startingIn(30, 3).checkIn().toString())
            .when()
                .get(CABIN_AVAILABILITY, cabinId)
            .then()
                .spec(fieldError("to"));
        }

        @Test
        @DisplayName("a cabin id that is not a number → 400 naming cabinId")
        void cabinIdNotANumber() {
            Stay window = Stay.startingIn(30, 3);

            given()
                .spec(LODGE_API)
                .queryParam("from", window.checkIn().toString())
                .queryParam("to", window.checkOut().toString())
            .when()
                .get(CABIN_AVAILABILITY, "abc")
            .then()
                .spec(fieldError("cabinId"));
        }

        @Test
        @DisplayName("a window of exactly the maximum nights is accepted → 200")
        void maximumWindowIsAccepted() {
            Stay window = Stay.startingIn(30, MAX_NIGHTS);

            given()
                .spec(LODGE_API)
                .queryParam("from", window.checkIn().toString())
                .queryParam("to", window.checkOut().toString())
            .when()
                .get(CABIN_AVAILABILITY, cabinId)
            .then()
                .spec(ok(availability()));
        }
    }
}
