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
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static com.kakum.lodge.tests.support.TestData.newIdempotencyKey;
import static com.kakum.lodge.tests.support.api.ApiPaths.*;
import static com.kakum.lodge.tests.support.api.ApiResponses.apiError;
import static com.kakum.lodge.tests.support.api.ApiResponses.created;
import static com.kakum.lodge.tests.support.api.ApiResponses.fieldError;
import static com.kakum.lodge.tests.support.api.ApiResponses.noContent;
import static com.kakum.lodge.tests.support.api.ApiResponses.ok;
import static com.kakum.lodge.tests.support.api.Schemas.bookingHistory;
import static com.kakum.lodge.tests.support.api.Schemas.frontDeskBooking;
import static com.kakum.lodge.tests.support.api.Schemas.guestBooking;
import static com.kakum.lodge.tests.support.request.BookingRequestBuilder.aFrontDeskBooking;
import static com.kakum.lodge.tests.support.request.BookingRequestBuilder.aGuestBooking;
import static io.restassured.RestAssured.given;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.*;

/**
 * Booking history: every change to a booking is kept, so a disputed stay can always be
 * reconstructed, even after the booking itself is cancelled.
 */
@Epic("Guest booking")
@Feature("Booking history")
@DisplayName("Booking history: every change is recorded and never lost")
class BookingHistoryTest extends BaseApiTest {

    private static final Stay STAY = Stay.startingIn(30, 3);

    private long cabinId;

    @BeforeEach
    void givenACabin() {
        cabinId = fixtures.givenCabin();
    }

    @Nested
    @DisplayName("a new guest booking")
    class NewGuestBooking {

        @Test
        @DisplayName("has one CREATED event from the guest API, holding the booking exactly as created")
        void startsWithCreatedEvent() {
            Response createResponse =
                    given()
                        .spec(LODGE_API)
                        .header(IDEMPOTENCY_KEY_HEADER, newIdempotencyKey())
                        .body(aGuestBooking().stay(STAY).build())
                    .when()
                        .post(CABIN_BOOKINGS, cabinId)
                    .then()
                        .spec(created(guestBooking()))
                        .extract().response();
            int bookingId = createResponse.path("id");

            Response history =
                    given()
                        .spec(LODGE_API)
                    .when()
                        .get(BOOKING_HISTORY, bookingId)
                    .then()
                        .spec(ok(bookingHistory()))
                        .body("type", contains("CREATED"))
                        .body("source", contains("GUEST_API"))
                        .extract().response();

            Map<String, Object> snapshot = history.jsonPath().getMap("[0].booking");
            assertThat(snapshot, equalTo(createResponse.jsonPath().getMap("$")));
        }

        @Test
        @DisplayName("a replayed retry adds no event")
        void replayAddsNoEvent() {
            String key = newIdempotencyKey();
            long bookingId = fixtures.givenGuestBooking(cabinId, aGuestBooking().stay(STAY), key);

            given()
                .spec(LODGE_API)
                .header(IDEMPOTENCY_KEY_HEADER, key)
                .body(aGuestBooking().stay(STAY).build())
            .when()
                .post(CABIN_BOOKINGS, cabinId)
            .then()
                .spec(created(guestBooking()))
                .header(REPLAYED_HEADER, equalTo("true"));

            given()
                .spec(LODGE_API)
            .when()
                .get(BOOKING_HISTORY, bookingId)
            .then()
                .spec(ok(bookingHistory()))
                .body("type", contains("CREATED"));
        }
    }

    @Nested
    @DisplayName("a booking that is changed and then cancelled")
    class Lifecycle {

        private static final int UPDATED_GUESTS = 3;

        private long bookingId;

        @BeforeEach
        void givenAGuestBookingChangedAndCancelledByTheFrontDesk() {
            bookingId = fixtures.givenGuestBooking(cabinId, aGuestBooking().stay(STAY).guests(2), newIdempotencyKey());

            given()
                .spec(LODGE_API)
                .body(aFrontDeskBooking(cabinId).stay(STAY).guests(UPDATED_GUESTS).build())
            .when()
                .put(BOOKING, bookingId)
            .then()
                .spec(ok(frontDeskBooking()));

            given()
                .spec(LODGE_API)
            .when()
                .delete(BOOKING, bookingId)
            .then()
                .spec(noContent());
        }

        @Test
        @DisplayName("records CREATED, UPDATED and CANCELLED, oldest first, with who made each change")
        @Smoke
        void recordsEveryChangeInOrder() {
            Response history =
                    given()
                        .spec(LODGE_API)
                    .when()
                        .get(BOOKING_HISTORY, bookingId)
                    .then()
                        .spec(ok(bookingHistory()))
                        .body("type", contains("CREATED", "UPDATED", "CANCELLED"))
                        .body("source", contains("GUEST_API", "FRONT_DESK", "FRONT_DESK"))
                        .body("booking.id", everyItem(equalTo((int) bookingId)))
                        .extract().response();

            List<Integer> eventIds = history.jsonPath().getList("eventId", Integer.class);
            assertThat("events are listed oldest first", eventIds, equalTo(eventIds.stream().sorted().toList()));

            // Compared as instants, not text: "12.5Z" and "12.45Z" would sort the wrong way round as strings.
            List<Instant> occurredAt = history.jsonPath().getList("occurredAt", String.class).stream()
                    .map(Instant::parse)
                    .toList();
            assertThat("event times never go backwards", occurredAt, equalTo(occurredAt.stream().sorted().toList()));
        }

        @Test
        @DisplayName("each event holds the booking as it was at that moment")
        void snapshotsShowEachVersion() {
            given()
                .spec(LODGE_API)
            .when()
                .get(BOOKING_HISTORY, bookingId)
            .then()
                .spec(ok(bookingHistory()))
                .body("booking.guests", contains(2, UPDATED_GUESTS, UPDATED_GUESTS));
        }

        @Test
        @DisplayName("changing only the guests keeps the price the guest agreed to")
        void updateKeepsAgreedPrice() {
            Response history =
                    given()
                        .spec(LODGE_API)
                    .when()
                        .get(BOOKING_HISTORY, bookingId)
                    .then()
                        .spec(ok(bookingHistory()))
                        .extract().response();

            Object agreedPrice = history.path("[0].booking.price");
            assertThat(agreedPrice, notNullValue());
            assertThat(history.path("[1].booking.price"), equalTo(agreedPrice));
        }

        @Test
        @DisplayName("is still readable after the booking itself is gone")
        void historySurvivesCancellation() {
            given()
                .spec(LODGE_API)
            .when()
                .get(BOOKING, bookingId)
            .then()
                .spec(apiError(404));

            given()
                .spec(LODGE_API)
            .when()
                .get(BOOKING_HISTORY, bookingId)
            .then()
                .spec(ok(bookingHistory()))
                .body("type", hasItem("CANCELLED"));
        }
    }

    @Nested
    @DisplayName("a booking made at the front desk")
    class FrontDeskBooking {

        @Test
        @DisplayName("is recorded too, as CREATED by the front desk")
        void frontDeskCreateIsRecorded() {
            long bookingId = fixtures.givenFrontDeskBooking(aFrontDeskBooking(cabinId).stay(STAY));

            given()
                .spec(LODGE_API)
            .when()
                .get(BOOKING_HISTORY, bookingId)
            .then()
                .spec(ok(bookingHistory()))
                .body("type", contains("CREATED"))
                .body("source", contains("FRONT_DESK"));
        }
    }

    @Nested
    @DisplayName("a booking that never existed")
    class UnknownBooking {

        @ParameterizedTest(name = "id {0} → 404")
        @ValueSource(longs = {0, -1, Long.MAX_VALUE})
        void isNotFound(long bookingId) {
            given()
                .spec(LODGE_API)
            .when()
                .get(BOOKING_HISTORY, bookingId)
            .then()
                .spec(apiError(404));
        }

        @Test
        @DisplayName("an id that is not a number → 400 naming bookingId")
        void notANumber() {
            given()
                .spec(LODGE_API)
            .when()
                .get(BOOKING_HISTORY, "abc")
            .then()
                .spec(fieldError("bookingId"));
        }
    }
}
