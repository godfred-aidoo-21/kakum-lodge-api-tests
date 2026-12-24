package com.kakum.lodge.tests.booking;

import com.kakum.lodge.tests.config.BaseApiTest;
import com.kakum.lodge.tests.support.Stay;
import com.kakum.lodge.tests.support.request.BookingRequestBuilder;
import com.kakum.lodge.tests.support.tags.Smoke;
import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.restassured.response.Response;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
import static com.kakum.lodge.tests.support.request.BookingRequestBuilder.aGuestBooking;
import static io.restassured.RestAssured.given;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.params.provider.Arguments.arguments;

/**
 * Retry safety: a guest's app that sends the same booking again, with the same
 * {@code Idempotency-Key}, must never create a second booking.
 */
@Epic("Guest booking")
@Feature("Retry safety")
@Severity(SeverityLevel.CRITICAL)
@DisplayName("Book a cabin: retrying a request never creates a duplicate booking")
class IdempotencyTest extends BaseApiTest {

    private static final Stay STAY = Stay.startingIn(30, 3);

    private long cabinId;
    private String key;

    @BeforeEach
    void givenACabinAndAKey() {
        cabinId = fixtures.givenCabin();
        key = newIdempotencyKey();
    }

    @Nested
    @Severity(SeverityLevel.CRITICAL)
    @DisplayName("the same request sent again with the same key")
    class SameRequestRepeated {

        @Test
        @DisplayName("returns the original booking, marked as a replay, and only one booking exists")
        @Smoke
        void replayReturnsOriginalBooking() {
            Map<String, Object> booking = aGuestBooking().stay(STAY).build();

            Response first =
                    given()
                        .spec(LODGE_API)
                        .header(IDEMPOTENCY_KEY_HEADER, key)
                        .body(booking)
                    .when()
                        .post(CABIN_BOOKINGS, cabinId)
                    .then()
                        .spec(created(guestBooking()))
                        .header(REPLAYED_HEADER, nullValue())
                        .extract().response();

            Response retry =
                    given()
                        .spec(LODGE_API)
                        .header(IDEMPOTENCY_KEY_HEADER, key)
                        .body(booking)
                    .when()
                        .post(CABIN_BOOKINGS, cabinId)
                    .then()
                        .spec(created(guestBooking()))
                        .header(REPLAYED_HEADER, equalTo("true"))
                        .header("Location", equalTo(first.header("Location")))
                        .extract().response();

            // The retry gets exactly what the first request got, not a 409 for its own booking.
            assertThat(retry.jsonPath().getMap("$"), equalTo(first.jsonPath().getMap("$")));

            int bookingId = first.path("id");
            given()
                .spec(LODGE_API)
                .queryParam("cabinId", cabinId)
            .when()
                .get(BOOKINGS)
            .then()
                .spec(ok(frontDeskBookingList()))
                .body("id", contains(bookingId));
        }

        @Test
        @DisplayName("many retries still leave exactly one booking")
        void manyRetriesCreateOneBooking() {
            Map<String, Object> booking = aGuestBooking().stay(STAY).build();
            int attempts = 5;
            List<Integer> bookingIds = new ArrayList<>();

            for (int attempt = 1; attempt <= attempts; attempt++) {
                bookingIds.add(
                        given()
                            .spec(LODGE_API)
                            .header(IDEMPOTENCY_KEY_HEADER, key)
                            .body(booking)
                        .when()
                            .post(CABIN_BOOKINGS, cabinId)
                        .then()
                            .spec(created(guestBooking()))
                            .extract().path("id"));
            }

            assertThat("every attempt returns the same booking", Set.copyOf(bookingIds), hasSize(1));

            given()
                .spec(LODGE_API)
                .queryParam("cabinId", cabinId)
            .when()
                .get(BOOKINGS)
            .then()
                .spec(ok(frontDeskBookingList()))
                .body("$", hasSize(1));
        }
    }

    @Nested
    @Severity(SeverityLevel.CRITICAL)
    @DisplayName("a retry that differs only in formatting")
    class FormattingDifferences {

        @Test
        @DisplayName("fields in a different order and extra spaces are still the same request → replay")
        void sameDataDifferentFormattingIsAReplay() {
            String guestName = "Ama Mensah";
            String phone = "0244000111";
            long originalId = fixtures.givenGuestBooking(cabinId,
                    aGuestBooking().stay(STAY).guestName(guestName).phone(phone), key);

            Map<String, Object> reformatted = reversedFieldOrder(aGuestBooking().stay(STAY)
                    .guestName("  " + guestName + "  ")
                    .phone("024-400 0111")
                    .build());

            given()
                .spec(LODGE_API)
                .header(IDEMPOTENCY_KEY_HEADER, key)
                .body(reformatted)
            .when()
                .post(CABIN_BOOKINGS, cabinId)
            .then()
                .spec(created(guestBooking()))
                .header(REPLAYED_HEADER, equalTo("true"))
                .body("id", equalTo((int) originalId))
                .body("guestName", equalTo(guestName))
                .body("phone", equalTo(phone));
        }

        private static Map<String, Object> reversedFieldOrder(Map<String, Object> body) {
            List<String> fields = new ArrayList<>(body.keySet());
            Collections.reverse(fields);
            Map<String, Object> reversed = new LinkedHashMap<>();
            fields.forEach(field -> reversed.put(field, body.get(field)));
            return reversed;
        }
    }

    @Nested
    @Severity(SeverityLevel.CRITICAL)
    @DisplayName("the same key sent with a different request")
    class SameKeyDifferentRequest {

        private long originalId;

        @BeforeEach
        void givenABookingMadeWithTheKey() {
            originalId = fixtures.givenGuestBooking(cabinId, aGuestBooking().stay(STAY), key);
        }

        static Stream<Arguments> changedRequests() {
            return Stream.of(
                    changed("other dates", b -> b.stay(STAY.shiftedBy(10))),
                    changed("a different number of guests", b -> b.guests(BookingRequestBuilder.DEFAULT_GUESTS + 1)),
                    changed("a different guest name", b -> b.guestName("Yaw Darko")),
                    changed("a different phone number", b -> b.phone("0209998877")));
        }

        @ParameterizedTest(name = "{0} → 422, and no new booking")
        @MethodSource("changedRequests")
        void isRejectedAndCreatesNothing(String description, UnaryOperator<BookingRequestBuilder> change) {
            given()
                .spec(LODGE_API)
                .header(IDEMPOTENCY_KEY_HEADER, key)
                .body(change.apply(aGuestBooking().stay(STAY)).build())
            .when()
                .post(CABIN_BOOKINGS, cabinId)
            .then()
                .spec(apiError(422))
                .body("message", containsString(IDEMPOTENCY_KEY_HEADER));

            given()
                .spec(LODGE_API)
                .queryParam("cabinId", cabinId)
            .when()
                .get(BOOKINGS)
            .then()
                .spec(ok(frontDeskBookingList()))
                .body("id", contains((int) originalId));
        }

        @Test
        @DisplayName("the same body for a different cabin → 422")
        void sameKeyForAnotherCabinIsRejected() {
            long otherCabinId = fixtures.givenCabin();

            given()
                .spec(LODGE_API)
                .header(IDEMPOTENCY_KEY_HEADER, key)
                .body(aGuestBooking().stay(STAY).build())
            .when()
                .post(CABIN_BOOKINGS, otherCabinId)
            .then()
                .spec(apiError(422));
        }

        private static Arguments changed(String description, UnaryOperator<BookingRequestBuilder> change) {
            return arguments(description, change);
        }
    }

    @Nested
    @Severity(SeverityLevel.CRITICAL)
    @DisplayName("a retry after the first attempt failed")
    class RetryAfterFailure {

        @Test
        @DisplayName("after a 409, once the clash is cancelled, the same request and key → 201 (a new booking, not a replay)")
        void retryAfterConflictSucceedsOnceDatesAreFree() {
            long clashingId = fixtures.givenGuestBooking(cabinId, aGuestBooking().stay(STAY), newIdempotencyKey());
            Map<String, Object> booking = aGuestBooking().stay(STAY).guestName("Yaw Darko").build();

            given()
                .spec(LODGE_API)
                .header(IDEMPOTENCY_KEY_HEADER, key)
                .body(booking)
            .when()
                .post(CABIN_BOOKINGS, cabinId)
            .then()
                .statusCode(409);

            given()
                .spec(LODGE_API)
            .when()
                .delete(BOOKING, clashingId)
            .then()
                .spec(noContent());

            given()
                .spec(LODGE_API)
                .header(IDEMPOTENCY_KEY_HEADER, key)
                .body(booking)
            .when()
                .post(CABIN_BOOKINGS, cabinId)
            .then()
                .spec(created(guestBooking()))
                .header(REPLAYED_HEADER, nullValue())
                .body("id", not(equalTo((int) clashingId)));
        }

        @Test
        @DisplayName("after a 400, a corrected request with the same key → 201")
        void correctedRequestAfterValidationErrorSucceeds() {
            given()
                .spec(LODGE_API)
                .header(IDEMPOTENCY_KEY_HEADER, key)
                .body(aGuestBooking().stay(STAY).guests(0).build())
            .when()
                .post(CABIN_BOOKINGS, cabinId)
            .then()
                .statusCode(400);

            given()
                .spec(LODGE_API)
                .header(IDEMPOTENCY_KEY_HEADER, key)
                .body(aGuestBooking().stay(STAY).guests(2).build())
            .when()
                .post(CABIN_BOOKINGS, cabinId)
            .then()
                .spec(created(guestBooking()))
                .header(REPLAYED_HEADER, nullValue());
        }
    }

    @Nested
    @Severity(SeverityLevel.CRITICAL)
    @DisplayName("the same request sent with a new key")
    class NewKey {

        @Test
        @DisplayName("is a new booking attempt, so the taken dates → 409")
        void newKeyIsCheckedFresh() {
            Map<String, Object> booking = aGuestBooking().stay(STAY).build();
            fixtures.givenGuestBooking(cabinId, aGuestBooking().stay(STAY), key);

            given()
                .spec(LODGE_API)
                .header(IDEMPOTENCY_KEY_HEADER, newIdempotencyKey())
                .body(booking)
            .when()
                .post(CABIN_BOOKINGS, cabinId)
            .then()
                .spec(apiError(409));
        }
    }
}
