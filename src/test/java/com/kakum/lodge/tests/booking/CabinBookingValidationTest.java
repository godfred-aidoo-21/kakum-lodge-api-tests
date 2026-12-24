package com.kakum.lodge.tests.booking;

import com.kakum.lodge.tests.config.BaseApiTest;
import com.kakum.lodge.tests.support.Stay;
import com.kakum.lodge.tests.support.request.BookingRequestBuilder;
import com.kakum.lodge.tests.support.tags.Smoke;
import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static com.kakum.lodge.tests.support.TestData.newIdempotencyKey;
import static com.kakum.lodge.tests.support.api.ApiPaths.BOOKINGS;
import static com.kakum.lodge.tests.support.api.ApiPaths.CABIN_BOOKINGS;
import static com.kakum.lodge.tests.support.api.ApiPaths.IDEMPOTENCY_KEY_HEADER;
import static com.kakum.lodge.tests.support.api.ApiResponses.apiError;
import static com.kakum.lodge.tests.support.api.ApiResponses.created;
import static com.kakum.lodge.tests.support.api.ApiResponses.fieldError;
import static com.kakum.lodge.tests.support.api.ApiResponses.ok;
import static com.kakum.lodge.tests.support.api.Schemas.frontDeskBookingList;
import static com.kakum.lodge.tests.support.api.Schemas.guestBooking;
import static com.kakum.lodge.tests.support.request.BookingRequestBuilder.*;
import static com.kakum.lodge.tests.support.request.CabinRequestBuilder.DEFAULT_SLEEPS;
import static com.kakum.lodge.tests.support.request.CabinRequestBuilder.aCabin;
import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.aMapWithSize;
import static org.hamcrest.Matchers.anEmptyMap;
import static org.hamcrest.Matchers.empty;
import static org.junit.jupiter.params.provider.Arguments.arguments;

@Epic("Guest booking")
@Feature("Input validation")
@DisplayName("Book a cabin: invalid input is rejected with 400 and field-level detail")
class CabinBookingValidationTest extends BaseApiTest {

    /** The API's limits, from its validation rules. */
    private static final int MAX_NIGHTS = 90;
    private static final int MAX_GUEST_NAME_LENGTH = 100;
    private static final int MAX_PHONE_LENGTH = 20;

    @Nested
    @DisplayName("an invalid body field")
    class InvalidBodyField {

        static Stream<Arguments> invalidFields() {
            return Stream.of(
                    invalid("checkIn missing", b -> b.without(CHECK_IN), CHECK_IN),
                    invalid("checkOut missing", b -> b.without(CHECK_OUT), CHECK_OUT),
                    invalid("guests missing", b -> b.without(GUESTS), GUESTS),
                    invalid("guestName missing", b -> b.without(GUEST_NAME), GUEST_NAME),
                    invalid("phone missing", b -> b.without(PHONE), PHONE),
                    invalid("guestName blank", b -> b.guestName("   "), GUEST_NAME),
                    invalid("phone blank", b -> b.phone("   "), PHONE),
                    invalid("guests zero", b -> b.guests(0), GUESTS),
                    invalid("guests more than the cabin sleeps", b -> b.guests(DEFAULT_SLEEPS + 1), GUESTS),
                    invalid("guestName one character too long",
                            b -> b.guestName("a".repeat(MAX_GUEST_NAME_LENGTH + 1)), GUEST_NAME),
                    invalid("phone one character too long",
                            b -> b.phone("0".repeat(MAX_PHONE_LENGTH + 1)), PHONE),
                    invalid("checkIn yesterday", b -> b.stay(Stay.startingIn(-1, 3)), CHECK_IN),
                    invalid("checkOut on the checkIn day", b -> b.stay(Stay.startingIn(30, 0)), CHECK_OUT),
                    invalid("checkOut before checkIn", b -> b.stay(Stay.startingIn(30, -2)), CHECK_OUT),
                    invalid("stay one night longer than the maximum",
                            b -> b.stay(Stay.startingIn(30, MAX_NIGHTS + 1)), CHECK_OUT));
        }

        @ParameterizedTest(name = "{0} → 400 naming {2}")
        @MethodSource("invalidFields")
        void isRejectedNamingTheField(String description, UnaryOperator<BookingRequestBuilder> change,
                                      String expectedField) {
            long cabinId = fixtures.givenCabin(aCabin().sleeps(DEFAULT_SLEEPS));

            given()
                .spec(LODGE_API)
                .header(IDEMPOTENCY_KEY_HEADER, newIdempotencyKey())
                .body(change.apply(aGuestBooking()).build())
            .when()
                .post(CABIN_BOOKINGS, cabinId)
            .then()
                .spec(fieldError(expectedField))
                .body("fields", aMapWithSize(1));
        }

        private static Arguments invalid(String description, UnaryOperator<BookingRequestBuilder> change,
                                         String expectedField) {
            return arguments(description, change, expectedField);
        }
    }

    @Nested
    @DisplayName("the Idempotency-Key header")
    class IdempotencyKeyHeader {

        @Test
        @DisplayName("missing → 400 naming Idempotency-Key")
        @Smoke
        void missing() {
            long cabinId = fixtures.givenCabin();

            given()
                .spec(LODGE_API)
                .body(aGuestBooking().build())
            .when()
                .post(CABIN_BOOKINGS, cabinId)
            .then()
                .spec(fieldError(IDEMPOTENCY_KEY_HEADER))
                .body("fields", aMapWithSize(1));
        }

        @ParameterizedTest(name = "\"{0}\" → 400 naming Idempotency-Key")
        @ValueSource(strings = {
                "short12",                                                            // 7 characters, minimum is 8
                "0123456789012345678901234567890123456789012345678901234567890123x", // 65 characters, maximum is 64
                "has spaces in it",
                "key_with_underscore"})
        void malformed(String key) {
            long cabinId = fixtures.givenCabin();

            given()
                .spec(LODGE_API)
                .header(IDEMPOTENCY_KEY_HEADER, key)
                .body(aGuestBooking().build())
            .when()
                .post(CABIN_BOOKINGS, cabinId)
            .then()
                .spec(fieldError(IDEMPOTENCY_KEY_HEADER))
                .body("fields", aMapWithSize(1));
        }
    }

    @Nested
    @DisplayName("a body the API cannot read")
    class UnreadableBody {

        @ParameterizedTest(name = "{0} → 400")
        @MethodSource("unreadableBodies")
        void isRejected(String description, String rawBody) {
            long cabinId = fixtures.givenCabin();

            given()
                .spec(LODGE_API)
                .header(IDEMPOTENCY_KEY_HEADER, newIdempotencyKey())
                .body(rawBody)
            .when()
                .post(CABIN_BOOKINGS, cabinId)
            .then()
                .spec(apiError(400))
                .body("fields", anEmptyMap());
        }

        static Stream<Arguments> unreadableBodies() {
            return Stream.of(
                    arguments("malformed JSON", "{\"checkIn\": "),
                    arguments("empty body", ""),
                    arguments("guests is text", validBodyWith(GUESTS, "\"two\"")),
                    arguments("checkIn is not a real date", validBodyWith(CHECK_IN, "\"2027-13-45\"")));
        }

        /**
         * A valid body written as raw JSON, with one field's value replaced by {@code rawJsonValue}.
         * Used for values the API cannot even parse, which a typed body could not hold.
         */
        private static String validBodyWith(String field, String rawJsonValue) {
            Stay stay = Stay.startingIn(DEFAULT_DAYS_AHEAD, DEFAULT_NIGHTS);
            Map<String, String> rawValues = new LinkedHashMap<>();
            rawValues.put(CHECK_IN, jsonString(stay.checkIn().toString()));
            rawValues.put(CHECK_OUT, jsonString(stay.checkOut().toString()));
            rawValues.put(GUESTS, String.valueOf(DEFAULT_GUESTS));
            rawValues.put(GUEST_NAME, jsonString(DEFAULT_GUEST_NAME));
            rawValues.put(PHONE, jsonString(DEFAULT_PHONE));
            rawValues.put(field, rawJsonValue);

            return rawValues.entrySet().stream()
                    .map(entry -> jsonString(entry.getKey()) + ": " + entry.getValue())
                    .collect(Collectors.joining(", ", "{", "}"));
        }

        private static String jsonString(String value) {
            return "\"" + value + "\"";
        }
    }

    @Nested
    @DisplayName("the cabin id in the URL")
    class CabinIdInPath {

        @Test
        @DisplayName("not a number → 400 naming cabinId")
        void notANumber() {
            given()
                .spec(LODGE_API)
                .header(IDEMPOTENCY_KEY_HEADER, newIdempotencyKey())
                .body(aGuestBooking().build())
            .when()
                .post(CABIN_BOOKINGS, "abc")
            .then()
                .spec(fieldError("cabinId"));
        }
    }

    @Nested
    @DisplayName("a rejected request")
    class NoSideEffects {

        @Test
        @DisplayName("creates no booking")
        void createsNothing() {
            long cabinId = fixtures.givenCabin();

            given()
                .spec(LODGE_API)
                .header(IDEMPOTENCY_KEY_HEADER, newIdempotencyKey())
                .body(aGuestBooking().without(PHONE).build())
            .when()
                .post(CABIN_BOOKINGS, cabinId)
            .then()
                .statusCode(400);

            given()
                .spec(LODGE_API)
                .queryParam("cabinId", cabinId)
            .when()
                .get(BOOKINGS)
            .then()
                .spec(ok(frontDeskBookingList()))
                .body("$", empty());
        }
    }

    @Nested
    @DisplayName("values exactly at a limit are accepted")
    class AcceptedBoundaries {

        static Stream<Arguments> boundaries() {
            return Stream.of(
                    accepted("checkIn today", b -> b.stay(Stay.startingIn(0, 2))),
                    accepted("a stay of exactly the maximum nights", b -> b.stay(Stay.startingIn(30, MAX_NIGHTS))),
                    accepted("a stay of one night", b -> b.stay(Stay.startingIn(30, 1))),
                    accepted("guests equal to what the cabin sleeps", b -> b.guests(DEFAULT_SLEEPS)),
                    accepted("one guest", b -> b.guests(1)),
                    accepted("guestName at the maximum length", b -> b.guestName("a".repeat(MAX_GUEST_NAME_LENGTH))),
                    accepted("phone at the maximum length", b -> b.phone("0".repeat(MAX_PHONE_LENGTH))));
        }

        private static Arguments accepted(String description, UnaryOperator<BookingRequestBuilder> change) {
            return arguments(description, change);
        }

        @ParameterizedTest(name = "{0} → 201")
        @MethodSource("boundaries")
        void isAccepted(String description, UnaryOperator<BookingRequestBuilder> change) {
            long cabinId = fixtures.givenCabin(aCabin().sleeps(DEFAULT_SLEEPS));

            given()
                .spec(LODGE_API)
                .header(IDEMPOTENCY_KEY_HEADER, newIdempotencyKey())
                .body(change.apply(aGuestBooking()).build())
            .when()
                .post(CABIN_BOOKINGS, cabinId)
            .then()
                .spec(created(guestBooking()));
        }
    }
}
