package com.kakum.lodge.tests.booking;

import com.kakum.lodge.tests.config.BaseApiTest;
import com.kakum.lodge.tests.support.Stay;
import com.kakum.lodge.tests.support.tags.Smoke;
import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.function.UnaryOperator;
import java.util.stream.Stream;

import static com.kakum.lodge.tests.support.TestData.newIdempotencyKey;
import static com.kakum.lodge.tests.support.api.ApiPaths.*;
import static com.kakum.lodge.tests.support.api.ApiResponses.apiError;
import static com.kakum.lodge.tests.support.api.ApiResponses.created;
import static com.kakum.lodge.tests.support.api.ApiResponses.noContent;
import static com.kakum.lodge.tests.support.api.ApiResponses.ok;
import static com.kakum.lodge.tests.support.api.Schemas.frontDeskBookingList;
import static com.kakum.lodge.tests.support.api.Schemas.guestBooking;
import static com.kakum.lodge.tests.support.request.BookingRequestBuilder.aFrontDeskBooking;
import static com.kakum.lodge.tests.support.request.BookingRequestBuilder.aGuestBooking;
import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.anEmptyMap;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.params.provider.Arguments.arguments;

@Epic("Guest booking")
@Feature("Overlapping bookings")
@Severity(SeverityLevel.CRITICAL)
@DisplayName("Book a cabin: overlapping dates are refused with 409")
class CabinBookingConflictTest extends BaseApiTest {

    /** The stay already booked in every test: 4 nights, a month from now. */
    private static final Stay EXISTING = Stay.startingIn(30, 4);

    private long cabinId;

    @BeforeEach
    void givenACabin() {
        cabinId = fixtures.givenCabin();
    }

    @Nested
    @Severity(SeverityLevel.CRITICAL)
    @DisplayName("against another guest booking")
    class AgainstGuestBooking {

        private long existingBookingId;

        @BeforeEach
        void givenAnExistingGuestBooking() {
            existingBookingId = fixtures.givenGuestBooking(cabinId, aGuestBooking().stay(EXISTING), newIdempotencyKey());
        }

        static Stream<Arguments> overlappingStays() {
            return Stream.of(
                    overlap("the same dates", existing -> existing),
                    overlap("starting a day earlier, ending inside", existing -> existing.shiftedBy(-1)),
                    overlap("starting inside, ending a day later", existing -> existing.shiftedBy(1)),
                    overlap("covering it on both sides",
                            existing -> new Stay(existing.checkIn().minusDays(1), existing.checkOut().plusDays(1))),
                    overlap("inside it",
                            existing -> new Stay(existing.checkIn().plusDays(1), existing.checkOut().minusDays(1))),
                    overlap("sharing only its first night",
                            existing -> new Stay(existing.checkIn().minusDays(2), existing.checkIn().plusDays(1))),
                    overlap("sharing only its last night",
                            existing -> new Stay(existing.checkOut().minusDays(1), existing.checkOut().plusDays(2))));
        }

        @ParameterizedTest(name = "a stay {0} → 409")
        @MethodSource("overlappingStays")
        void overlappingStayIsRefused(String description, UnaryOperator<Stay> overlapping) {
            given()
                .spec(LODGE_API)
                .header(IDEMPOTENCY_KEY_HEADER, newIdempotencyKey())
                .body(aGuestBooking().stay(overlapping.apply(EXISTING)).build())
            .when()
                .post(CABIN_BOOKINGS, cabinId)
            .then()
                .spec(apiError(409))
                .body("message", containsString(EXISTING.checkIn() + " to " + EXISTING.checkOut()))
                .body("fields", anEmptyMap());
        }

        @Test
        @DisplayName("a refused booking is not created: only the existing booking remains")
        @Smoke
        void refusedBookingCreatesNothing() {
            given()
                .spec(LODGE_API)
                .header(IDEMPOTENCY_KEY_HEADER, newIdempotencyKey())
                .body(aGuestBooking().stay(EXISTING).build())
            .when()
                .post(CABIN_BOOKINGS, cabinId)
            .then()
                .statusCode(409);

            given()
                .spec(LODGE_API)
                .queryParam("cabinId", cabinId)
            .when()
                .get(BOOKINGS)
            .then()
                .spec(ok(frontDeskBookingList()))
                .body("id", contains((int) existingBookingId));
        }

        @Test
        @DisplayName("once the existing booking is cancelled, its dates can be booked → 201")
        void cancelledDatesCanBeBookedAgain() {
            given()
                .spec(LODGE_API)
            .when()
                .delete(BOOKING, existingBookingId)
            .then()
                .spec(noContent());

            given()
                .spec(LODGE_API)
                .header(IDEMPOTENCY_KEY_HEADER, newIdempotencyKey())
                .body(aGuestBooking().stay(EXISTING).build())
            .when()
                .post(CABIN_BOOKINGS, cabinId)
            .then()
                .spec(created(guestBooking()));
        }

        private static Arguments overlap(String description, UnaryOperator<Stay> fromExisting) {
            return arguments(description, fromExisting);
        }
    }

    @Nested
    @Severity(SeverityLevel.CRITICAL)
    @DisplayName("against a front-desk booking")
    class AgainstFrontDeskBooking {

        @Test
        @DisplayName("a guest booking that overlaps a front-desk booking → 409")
        void overlapWithFrontDeskBookingIsRefused() {
            fixtures.givenFrontDeskBooking(aFrontDeskBooking(cabinId).stay(EXISTING));

            given()
                .spec(LODGE_API)
                .header(IDEMPOTENCY_KEY_HEADER, newIdempotencyKey())
                .body(aGuestBooking().stay(EXISTING.shiftedBy(1)).build())
            .when()
                .post(CABIN_BOOKINGS, cabinId)
            .then()
                .spec(apiError(409))
                .body("message", containsString(EXISTING.checkIn() + " to " + EXISTING.checkOut()));
        }
    }

    @Nested
    @Severity(SeverityLevel.CRITICAL)
    @DisplayName("stays that do not overlap are accepted")
    class NoOverlap {

        @BeforeEach
        void givenAnExistingGuestBooking() {
            fixtures.givenGuestBooking(cabinId, aGuestBooking().stay(EXISTING), newIdempotencyKey());
        }

        static Stream<Arguments> touchingStays() {
            return Stream.of(
                    touching("checking out on its check-in day", existing -> existing.precededBy(2)),
                    touching("checking in on its check-out day", existing -> existing.followedBy(2)));
        }

        private static Arguments touching(String description, UnaryOperator<Stay> fromExisting) {
            return arguments(description, fromExisting);
        }

        @ParameterizedTest(name = "a stay {0} → 201")
        @MethodSource("touchingStays")
        void touchingStayIsAccepted(String description, UnaryOperator<Stay> touching) {
            given()
                .spec(LODGE_API)
                .header(IDEMPOTENCY_KEY_HEADER, newIdempotencyKey())
                .body(aGuestBooking().stay(touching.apply(EXISTING)).build())
            .when()
                .post(CABIN_BOOKINGS, cabinId)
            .then()
                .spec(created(guestBooking()));
        }

        @Test
        @DisplayName("the same dates in a different cabin → 201")
        void sameDatesInAnotherCabinAreAccepted() {
            long otherCabinId = fixtures.givenCabin();

            given()
                .spec(LODGE_API)
                .header(IDEMPOTENCY_KEY_HEADER, newIdempotencyKey())
                .body(aGuestBooking().stay(EXISTING).build())
            .when()
                .post(CABIN_BOOKINGS, otherCabinId)
            .then()
                .spec(created(guestBooking()));
        }
    }
}
