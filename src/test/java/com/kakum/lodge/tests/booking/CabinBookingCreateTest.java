package com.kakum.lodge.tests.booking;

import com.kakum.lodge.tests.config.BaseApiTest;
import com.kakum.lodge.tests.support.Stay;
import com.kakum.lodge.tests.support.api.Schemas;
import com.kakum.lodge.tests.support.tags.Smoke;
import io.restassured.response.Response;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static com.kakum.lodge.tests.support.TestData.newIdempotencyKey;
import static com.kakum.lodge.tests.support.api.ApiPaths.*;
import static com.kakum.lodge.tests.support.request.BookingRequestBuilder.aGuestBooking;
import static com.kakum.lodge.tests.support.request.CabinRequestBuilder.aCabin;
import static io.restassured.RestAssured.given;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.*;

@DisplayName("Book a cabin: successful bookings")
class CabinBookingCreateTest extends BaseApiTest {

    private static final BigDecimal NIGHTLY_RATE = new BigDecimal("650.00");
    private static final int NIGHTS = 3;

    @Test
    @DisplayName("returns 201 with the booking, and a Location header pointing to it")
    @Smoke
    void returnsCreatedWithLocation() {
        long cabinId = fixtures.givenCabin();
        Stay stay = Stay.startingIn(30, NIGHTS);

        Response response =
                given()
                    .spec(LODGE_API)
                    .header(IDEMPOTENCY_KEY_HEADER, newIdempotencyKey())
                    .body(aGuestBooking().stay(stay).guests(2).guestName("Kofi Boateng").phone("0207654321").build())
                .when()
                    .post(CABIN_BOOKINGS, cabinId)
                .then()
                    .statusCode(201)
                    .contentType(containsString("json"))
                    .header(REPLAYED_HEADER, nullValue())
                    .body(Schemas.guestBooking())
                    .body("cabinId", equalTo((int) cabinId))
                    .body("checkIn", equalTo(stay.checkIn().toString()))
                    .body("checkOut", equalTo(stay.checkOut().toString()))
                    .body("guests", equalTo(2))
                    .body("guestName", equalTo("Kofi Boateng"))
                    .body("phone", equalTo("0207654321"))
                    .extract().response();

        long bookingId = response.jsonPath().getLong("id");
        assertThat(response.header("Location"), endsWith(BOOKINGS + "/" + bookingId));
    }

    @Test
    @DisplayName("prices every night at the cabin's nightly rate, and the total is their sum")
    void pricesEachNight() {
        long cabinId = fixtures.givenCabin(aCabin().nightlyRate(NIGHTLY_RATE));
        Stay stay = Stay.startingIn(30, NIGHTS);

        Response response =
                given()
                    .spec(LODGE_API)
                    .header(IDEMPOTENCY_KEY_HEADER, newIdempotencyKey())
                    .body(aGuestBooking().stay(stay).build())
                .when()
                    .post(CABIN_BOOKINGS, cabinId)
                .then()
                    .statusCode(201)
                    .body("price.nights.date", equalTo(nightsOf(stay)))
                    .body("price.nights.rate", everyItem(comparesEqualTo(NIGHTLY_RATE)))
                    .body("price.total", comparesEqualTo(NIGHTLY_RATE.multiply(BigDecimal.valueOf(NIGHTS))))
                    .extract().response();

        // Business rule: the total the API reports is the sum of the nights it lists.
        List<BigDecimal> nightlyRates = response.jsonPath().getList("price.nights.rate", BigDecimal.class);
        BigDecimal sumOfNights = nightlyRates.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(response.jsonPath().getObject("price.total", BigDecimal.class), comparesEqualTo(sumOfNights));
    }

    @Test
    @DisplayName("the booking can be read at its Location, in the front desk's view")
    void locationResolvesToBooking() {
        long cabinId = fixtures.givenCabin();
        Stay stay = Stay.startingIn(30, NIGHTS);
        Response created =
                given()
                    .spec(LODGE_API)
                    .header(IDEMPOTENCY_KEY_HEADER, newIdempotencyKey())
                    .body(aGuestBooking().stay(stay).build())
                .when()
                    .post(CABIN_BOOKINGS, cabinId)
                .then()
                    .statusCode(201)
                    .extract().response();

        given()
            .spec(LODGE_API)
        .when()
            .get(created.header("Location"))
        .then()
            .statusCode(200)
            .body(Schemas.frontDeskBooking())
            .body("id", equalTo(created.path("id")))
            .body("cabinId", equalTo((int) cabinId))
            .body("checkIn", equalTo(stay.checkIn().toString()))
            .body("checkOut", equalTo(stay.checkOut().toString()));
    }

    @Test
    @DisplayName("the front desk sees the booking in the cabin's booking list")
    void frontDeskSeesBooking() {
        long cabinId = fixtures.givenCabin();
        long bookingId = fixtures.givenGuestBooking(cabinId, aGuestBooking(), newIdempotencyKey());

        given()
            .spec(LODGE_API)
            .queryParam("cabinId", cabinId)
        .when()
            .get(BOOKINGS)
        .then()
            .statusCode(200)
            .body("id", hasItem((int) bookingId));
    }

    @Test
    @DisplayName("a stay can check in on the day the previous stay checks out")
    void backToBackStaysAreAllowed() {
        long cabinId = fixtures.givenCabin();
        Stay first = Stay.startingIn(30, NIGHTS);
        fixtures.givenGuestBooking(cabinId, aGuestBooking().stay(first), newIdempotencyKey());

        given()
            .spec(LODGE_API)
            .header(IDEMPOTENCY_KEY_HEADER, newIdempotencyKey())
            .body(aGuestBooking().stay(first.followedBy(2)).build())
        .when()
            .post(CABIN_BOOKINGS, cabinId)
        .then()
            .statusCode(201)
            .body("checkIn", equalTo(first.checkOut().toString()));
    }

    /** The date of every night of the stay, as the API writes them: check-in up to the night before check-out. */
    private static List<String> nightsOf(Stay stay) {
        return stay.checkIn().datesUntil(stay.checkOut()).map(LocalDate::toString).toList();
    }
}
