package com.kakum.lodge.tests.booking;

import com.kakum.lodge.tests.config.BaseApiTest;
import com.kakum.lodge.tests.support.Stay;
import com.kakum.lodge.tests.support.tags.Smoke;
import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static com.kakum.lodge.tests.support.TestData.newIdempotencyKey;
import static com.kakum.lodge.tests.support.api.ApiPaths.*;
import static com.kakum.lodge.tests.support.api.ApiResponses.apiError;
import static com.kakum.lodge.tests.support.api.ApiResponses.ok;
import static com.kakum.lodge.tests.support.api.Schemas.frontDeskBookingList;
import static com.kakum.lodge.tests.support.request.BookingRequestBuilder.aGuestBooking;
import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.anEmptyMap;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;

@Epic("Guest booking")
@Feature("Unknown cabin")
@DisplayName("Book a cabin: an unknown cabin is reported with 404")
class CabinBookingNotFoundTest extends BaseApiTest {

    @Test
    @DisplayName("booking an unknown cabin → 404 naming the cabin")
    @Smoke
    void bookingUnknownCabin() {
        long unknownCabinId = fixtures.givenUnknownCabinId();

        given()
            .spec(LODGE_API)
            .header(IDEMPOTENCY_KEY_HEADER, newIdempotencyKey())
            .body(aGuestBooking().build())
        .when()
            .post(CABIN_BOOKINGS, unknownCabinId)
        .then()
            .spec(apiError(404))
            .body("message", containsString(String.valueOf(unknownCabinId)))
            .body("fields", anEmptyMap());
    }

    @Test
    @DisplayName("booking an unknown cabin creates no booking")
    void bookingUnknownCabinCreatesNothing() {
        long unknownCabinId = fixtures.givenUnknownCabinId();

        given()
            .spec(LODGE_API)
            .header(IDEMPOTENCY_KEY_HEADER, newIdempotencyKey())
            .body(aGuestBooking().build())
        .when()
            .post(CABIN_BOOKINGS, unknownCabinId)
        .then()
            .statusCode(404);

        given()
            .spec(LODGE_API)
            .queryParam("cabinId", unknownCabinId)
        .when()
            .get(BOOKINGS)
        .then()
            .spec(ok(frontDeskBookingList()))
            .body("$", empty());
    }

    @Test
    @DisplayName("checking availability of an unknown cabin → 404 naming the cabin")
    void availabilityOfUnknownCabin() {
        long unknownCabinId = fixtures.givenUnknownCabinId();
        Stay stay = Stay.startingIn(30, 3);

        given()
            .spec(LODGE_API)
            .queryParam("from", stay.checkIn().toString())
            .queryParam("to", stay.checkOut().toString())
        .when()
            .get(CABIN_AVAILABILITY, unknownCabinId)
        .then()
            .spec(apiError(404))
            .body("message", containsString(String.valueOf(unknownCabinId)))
            .body("fields", anEmptyMap());
    }
}
