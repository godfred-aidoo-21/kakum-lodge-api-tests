package com.kakum.lodge.tests.regression;

import com.kakum.lodge.tests.config.BaseApiTest;
import com.kakum.lodge.tests.support.Stay;
import com.kakum.lodge.tests.support.request.BookingRequestBuilder;
import com.kakum.lodge.tests.support.tags.Regression;
import com.kakum.lodge.tests.support.tags.Smoke;
import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.restassured.http.Method;
import io.restassured.response.Response;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.List;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;

import static com.kakum.lodge.tests.support.TestData.newIdempotencyKey;
import static com.kakum.lodge.tests.support.api.ApiPaths.BOOKING;
import static com.kakum.lodge.tests.support.api.ApiPaths.BOOKINGS;
import static com.kakum.lodge.tests.support.api.ApiResponses.apiError;
import static com.kakum.lodge.tests.support.api.ApiResponses.created;
import static com.kakum.lodge.tests.support.api.ApiResponses.fieldError;
import static com.kakum.lodge.tests.support.api.ApiResponses.noContent;
import static com.kakum.lodge.tests.support.api.ApiResponses.ok;
import static com.kakum.lodge.tests.support.api.Schemas.frontDeskBooking;
import static com.kakum.lodge.tests.support.api.Schemas.frontDeskBookingList;
import static com.kakum.lodge.tests.support.request.BookingRequestBuilder.*;
import static io.restassured.RestAssured.given;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.params.provider.Arguments.arguments;

/**
 * The front desk's existing booking endpoints must behave exactly as before the guest booking
 * feature was added. Mirrors the API's own {@code BookingApiTest} contract over real HTTP.
 *
 * <p>The lodge's own bookings are never changed: every booking these tests read, update or
 * cancel is one they created, in a cabin they created.
 */
@Regression
@Epic("Front desk (unchanged)")
@Feature("Bookings")
@DisplayName("Front desk (unchanged): bookings")
class FrontDeskBookingRegressionTest extends BaseApiTest {

    private static final Stay STAY = Stay.startingIn(30, 3);

    private long cabinId;

    @BeforeEach
    void givenACabin() {
        cabinId = fixtures.givenCabin();
    }

    @Nested
    @DisplayName("reading bookings")
    class Reading {

        @Test
        @DisplayName("GET /api/bookings → 200, every booking in id order, including a new one")
        void listsAllBookings() {
            long bookingId = fixtures.givenFrontDeskBooking(aFrontDeskBooking(cabinId).stay(STAY));

            Response response =
                    given()
                        .spec(LODGE_API)
                    .when()
                        .get(BOOKINGS)
                    .then()
                        .spec(ok(frontDeskBookingList()))
                        .body("id", hasItem((int) bookingId))
                        .extract().response();

            List<Integer> ids = response.jsonPath().getList("id", Integer.class);
            assertThat("bookings are listed in id order", ids, equalTo(ids.stream().sorted().toList()));
        }

        @Test
        @DisplayName("GET /api/bookings?cabinId= → 200 with only that cabin's bookings")
        void listsOneCabinsBookings() {
            long otherCabinId = fixtures.givenCabin();
            long bookingId = fixtures.givenFrontDeskBooking(aFrontDeskBooking(cabinId).stay(STAY));
            fixtures.givenFrontDeskBooking(aFrontDeskBooking(otherCabinId).stay(STAY));

            given()
                .spec(LODGE_API)
                .queryParam("cabinId", cabinId)
            .when()
                .get(BOOKINGS)
            .then()
                .spec(ok(frontDeskBookingList()))
                .body("id", contains((int) bookingId))
                .body("cabinId", everyItem(equalTo((int) cabinId)));
        }

        @Test
        @DisplayName("GET /api/bookings/{id} → 200 with the booking")
        void getsOneBooking() {
            long bookingId = fixtures.givenFrontDeskBooking(
                    aFrontDeskBooking(cabinId).stay(STAY).guests(3).guestName("Nana Asante").phone("0277001122"));

            given()
                .spec(LODGE_API)
            .when()
                .get(BOOKING, bookingId)
            .then()
                .spec(ok(frontDeskBooking()))
                .body("id", equalTo((int) bookingId))
                .body("cabinId", equalTo((int) cabinId))
                .body("checkIn", equalTo(STAY.checkIn().toString()))
                .body("checkOut", equalTo(STAY.checkOut().toString()))
                .body("guests", equalTo(3))
                .body("guestName", equalTo("Nana Asante"))
                .body("phone", equalTo("0277001122"));
        }
    }

    @Nested
    @DisplayName("changing bookings")
    class Changing {

        @Test
        @DisplayName("POST /api/bookings → 201 with the booking, and a Location that resolves to it")
        @Smoke
        void createsBooking() {
            Response createResponse =
                    given()
                        .spec(LODGE_API)
                        .body(aFrontDeskBooking(cabinId).stay(STAY).build())
                    .when()
                        .post(BOOKINGS)
                    .then()
                        .spec(created(frontDeskBooking()))
                        .body("cabinId", equalTo((int) cabinId))
                        .body("checkIn", equalTo(STAY.checkIn().toString()))
                        .body("checkOut", equalTo(STAY.checkOut().toString()))
                        .extract().response();
            long bookingId = createResponse.jsonPath().getLong("id");

            assertThat(createResponse.header("Location"), endsWith(BOOKINGS + "/" + bookingId));
            given()
                .spec(LODGE_API)
            .when()
                .get(createResponse.header("Location"))
            .then()
                .spec(ok(frontDeskBooking()))
                .body("id", equalTo((int) bookingId));
        }

        @Test
        @DisplayName("PUT /api/bookings/{id} → 200 with the changes, which are kept")
        void updatesBooking() {
            long bookingId = fixtures.givenFrontDeskBooking(aFrontDeskBooking(cabinId).stay(STAY).guests(2));
            Stay newStay = STAY.shiftedBy(7);

            given()
                .spec(LODGE_API)
                .body(aFrontDeskBooking(cabinId).stay(newStay).guests(4).build())
            .when()
                .put(BOOKING, bookingId)
            .then()
                .spec(ok(frontDeskBooking()))
                .body("id", equalTo((int) bookingId))
                .body("guests", equalTo(4));

            given()
                .spec(LODGE_API)
            .when()
                .get(BOOKING, bookingId)
            .then()
                .spec(ok(frontDeskBooking()))
                .body("checkIn", equalTo(newStay.checkIn().toString()))
                .body("guests", equalTo(4));
        }

        @Test
        @DisplayName("DELETE /api/bookings/{id} → 204, after which it is not found")
        void cancelsBooking() {
            long bookingId = fixtures.givenFrontDeskBooking(aFrontDeskBooking(cabinId).stay(STAY));

            given()
                .spec(LODGE_API)
            .when()
                .delete(BOOKING, bookingId)
            .then()
                .spec(noContent());

            given()
                .spec(LODGE_API)
            .when()
                .get(BOOKING, bookingId)
            .then()
                .spec(apiError(404));
        }
    }

    @Nested
    @DisplayName("what the front desk is still allowed to do, as before")
    class UnchangedLeniency {

        @Test
        @DisplayName("book without an Idempotency-Key → 201")
        void noIdempotencyKeyNeeded() {
            given()
                .spec(LODGE_API)
                .body(aFrontDeskBooking(cabinId).stay(STAY).build())
            .when()
                .post(BOOKINGS)
            .then()
                .spec(created(frontDeskBooking()));
        }

        @Test
        @DisplayName("book dates that overlap an existing booking → 201 (no overlap check on this endpoint)")
        void noOverlapCheck() {
            fixtures.givenGuestBooking(cabinId, aGuestBooking().stay(STAY), newIdempotencyKey());

            given()
                .spec(LODGE_API)
                .body(aFrontDeskBooking(cabinId).stay(STAY).build())
            .when()
                .post(BOOKINGS)
            .then()
                .spec(created(frontDeskBooking()));
        }

        @Test
        @DisplayName("record a stay in the past → 201")
        void pastDatesAllowed() {
            given()
                .spec(LODGE_API)
                .body(aFrontDeskBooking(cabinId).stay(Stay.startingIn(-10, 2)).build())
            .when()
                .post(BOOKINGS)
            .then()
                .spec(created(frontDeskBooking()));
        }
    }

    @Nested
    @DisplayName("something that does not exist → 404")
    class NotFound {

        @Test
        @DisplayName("POST for an unknown cabin")
        void createForUnknownCabin() {
            given()
                .spec(LODGE_API)
                .body(aFrontDeskBooking(fixtures.givenUnknownCabinId()).stay(STAY).build())
            .when()
                .post(BOOKINGS)
            .then()
                .spec(apiError(404));
        }

        @Test
        @DisplayName("PUT moving a booking to an unknown cabin, which leaves the booking unchanged")
        void updateToUnknownCabin() {
            long bookingId = fixtures.givenFrontDeskBooking(aFrontDeskBooking(cabinId).stay(STAY));

            given()
                .spec(LODGE_API)
                .body(aFrontDeskBooking(fixtures.givenUnknownCabinId()).stay(STAY).build())
            .when()
                .put(BOOKING, bookingId)
            .then()
                .spec(apiError(404));

            given()
                .spec(LODGE_API)
            .when()
                .get(BOOKING, bookingId)
            .then()
                .spec(ok(frontDeskBooking()))
                .body("cabinId", equalTo((int) cabinId));
        }

        @Test
        @DisplayName("GET, PUT and DELETE for a cancelled booking")
        void cancelledBooking() {
            long bookingId = fixtures.givenFrontDeskBooking(aFrontDeskBooking(cabinId).stay(STAY));
            given()
                .spec(LODGE_API)
            .when()
                .delete(BOOKING, bookingId)
            .then()
                .spec(noContent());

            given()
                .spec(LODGE_API)
            .when()
                .get(BOOKING, bookingId)
            .then()
                .spec(apiError(404));

            given()
                .spec(LODGE_API)
                .body(aFrontDeskBooking(cabinId).stay(STAY).build())
            .when()
                .put(BOOKING, bookingId)
            .then()
                .spec(apiError(404));

            given()
                .spec(LODGE_API)
            .when()
                .delete(BOOKING, bookingId)
            .then()
                .spec(apiError(404));
        }
    }

    @Nested
    @DisplayName("an invalid booking → 400")
    class InvalidBooking {

        static Stream<Arguments> invalidFields() {
            return Stream.of(
                    invalid("cabinId missing", b -> b.without(CABIN_ID), CABIN_ID),
                    invalid("checkIn missing", b -> b.without(CHECK_IN), CHECK_IN),
                    invalid("checkOut missing", b -> b.without(CHECK_OUT), CHECK_OUT),
                    invalid("guests zero", b -> b.guests(0), GUESTS),
                    invalid("guestName blank", b -> b.guestName(" "), GUEST_NAME),
                    invalid("phone missing", b -> b.without(PHONE), PHONE));
        }

        @ParameterizedTest(name = "POST with {0} → 400 naming {2}")
        @MethodSource("invalidFields")
        void isRejectedNamingTheField(String description, UnaryOperator<BookingRequestBuilder> change,
                                      String field) {
            given()
                .spec(LODGE_API)
                .body(change.apply(aFrontDeskBooking(cabinId).stay(STAY)).build())
            .when()
                .post(BOOKINGS)
            .then()
                .spec(fieldError(field));
        }

        @Test
        @DisplayName("POST with several invalid fields → 400 naming each of them")
        void everyInvalidFieldIsNamed() {
            given()
                .spec(LODGE_API)
                .body("{\"cabinId\": " + cabinId + ", \"guests\": 0, \"guestName\": \"\"}")
            .when()
                .post(BOOKINGS)
            .then()
                .spec(apiError(400))
                .body("fields", hasKey(CHECK_IN))
                .body("fields", hasKey(CHECK_OUT))
                .body("fields", hasKey(GUESTS))
                .body("fields", hasKey(GUEST_NAME))
                .body("fields", hasKey(PHONE));
        }

        @Test
        @DisplayName("POST with check-out not after check-in → 400")
        void checkOutNotAfterCheckIn() {
            given()
                .spec(LODGE_API)
                .body(aFrontDeskBooking(cabinId).stay(Stay.startingIn(30, 0)).build())
            .when()
                .post(BOOKINGS)
            .then()
                .spec(apiError(400))
                .body("message", containsStringIgnoringCase("check-out"));
        }

        @ParameterizedTest(name = "PUT with {0} → 400 naming {2}, and the booking is unchanged")
        @MethodSource("invalidFields")
        void updateIsRejectedNamingTheField(String description, UnaryOperator<BookingRequestBuilder> change,
                                            String field) {
            long bookingId = fixtures.givenFrontDeskBooking(aFrontDeskBooking(cabinId).stay(STAY).guests(2));

            given()
                .spec(LODGE_API)
                .body(change.apply(aFrontDeskBooking(cabinId).stay(STAY)).build())
            .when()
                .put(BOOKING, bookingId)
            .then()
                .spec(fieldError(field));

            assertBookingUnchanged(bookingId);
        }

        @Test
        @DisplayName("PUT with check-out not after check-in → 400, and the booking is unchanged")
        void updateWithCheckOutNotAfterCheckIn() {
            long bookingId = fixtures.givenFrontDeskBooking(aFrontDeskBooking(cabinId).stay(STAY).guests(2));

            given()
                .spec(LODGE_API)
                .body(aFrontDeskBooking(cabinId).stay(Stay.startingIn(30, 0)).build())
            .when()
                .put(BOOKING, bookingId)
            .then()
                .spec(apiError(400))
                .body("message", containsStringIgnoringCase("check-out"));

            assertBookingUnchanged(bookingId);
        }

        /** The booking still has the stay and guests it was created with. */
        private void assertBookingUnchanged(long bookingId) {
            given()
                .spec(LODGE_API)
            .when()
                .get(BOOKING, bookingId)
            .then()
                .spec(ok(frontDeskBooking()))
                .body("checkIn", equalTo(STAY.checkIn().toString()))
                .body("checkOut", equalTo(STAY.checkOut().toString()))
                .body("guests", equalTo(2));
        }

        private static Arguments invalid(String description, UnaryOperator<BookingRequestBuilder> change,
                                         String field) {
            return arguments(description, change, field);
        }
    }

    @Nested
    @DisplayName("an id that is not a number → 400 naming it")
    class NonNumericId {

        @ParameterizedTest(name = "{0} /api/bookings/abc → 400 naming id")
        @EnumSource(value = Method.class, names = {"GET", "PUT", "DELETE"})
        void bookingIdIsRejected(Method method) {
            given()
                .spec(LODGE_API)
                .body(aFrontDeskBooking(cabinId).stay(STAY).build())
            .when()
                .request(method, BOOKING, "abc")
            .then()
                .spec(fieldError("id"));
        }

        @Test
        @DisplayName("GET /api/bookings?cabinId=abc → 400 naming cabinId")
        void cabinIdFilterIsRejected() {
            given()
                .spec(LODGE_API)
                .queryParam("cabinId", "abc")
            .when()
                .get(BOOKINGS)
            .then()
                .spec(fieldError("cabinId"));
        }
    }
}
