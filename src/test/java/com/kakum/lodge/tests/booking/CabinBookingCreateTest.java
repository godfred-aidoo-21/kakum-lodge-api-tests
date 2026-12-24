package com.kakum.lodge.tests.booking;

import com.kakum.lodge.tests.config.BaseApiTest;
import com.kakum.lodge.tests.support.Stay;
import com.kakum.lodge.tests.support.api.Schemas;
import io.restassured.response.Response;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static com.kakum.lodge.tests.support.TestData.newIdempotencyKey;
import static com.kakum.lodge.tests.support.api.ApiPaths.BOOKINGS;
import static com.kakum.lodge.tests.support.api.ApiPaths.REPLAYED_HEADER;
import static com.kakum.lodge.tests.support.request.BookingRequestBuilder.aGuestBooking;
import static com.kakum.lodge.tests.support.request.CabinRequestBuilder.aCabin;
import static org.hamcrest.Matchers.comparesEqualTo;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.nullValue;

@DisplayName("Book a cabin: successful bookings")
class CabinBookingCreateTest extends BaseApiTest {

    private static final BigDecimal NIGHTLY_RATE = new BigDecimal("650.00");
    private static final int NIGHTS = 3;

    @Test
    @DisplayName("returns 201 with the booking, and a Location header pointing to it")
    void returnsCreatedWithLocation() {
        long cabinId = lodge.givenCabin();
        Stay stay = Stay.startingIn(30, NIGHTS);

        Response response = lodge.bookCabin(cabinId, newIdempotencyKey(),
                aGuestBooking().stay(stay).guests(2).guestName("Kofi Boateng").phone("0207654321").build());
        long bookingId = response.jsonPath().getLong("id");

        response.then()
                .statusCode(201)
                .header("Location", endsWith(BOOKINGS + "/" + bookingId))
                .header(REPLAYED_HEADER, nullValue())
                .body(Schemas.guestBooking())
                .body("cabinId", equalTo((int) cabinId))
                .body("checkIn", equalTo(stay.checkIn().toString()))
                .body("checkOut", equalTo(stay.checkOut().toString()))
                .body("guests", equalTo(2))
                .body("guestName", equalTo("Kofi Boateng"))
                .body("phone", equalTo("0207654321"));
    }

    @Test
    @DisplayName("prices every night at the cabin's nightly rate, and the total is their sum")
    void pricesEachNight() {
        long cabinId = lodge.givenCabin(aCabin().nightlyRate(NIGHTLY_RATE));
        Stay stay = Stay.startingIn(30, NIGHTS);

        lodge.bookCabin(cabinId, newIdempotencyKey(), aGuestBooking().stay(stay).build())
                .then()
                .statusCode(201)
                .body("price.nights.date", equalTo(nightsOf(stay)))
                .body("price.nights.rate", everyItem(comparesEqualTo(NIGHTLY_RATE)))
                .body("price.total", comparesEqualTo(NIGHTLY_RATE.multiply(BigDecimal.valueOf(NIGHTS))));
    }

    @Test
    @DisplayName("the booking can be read at its Location, in the front desk's view")
    void locationResolvesToBooking() {
        long cabinId = lodge.givenCabin();
        Stay stay = Stay.startingIn(30, NIGHTS);

        Response created = lodge.bookCabin(cabinId, newIdempotencyKey(), aGuestBooking().stay(stay).build());
        created.then().statusCode(201);

        api().get(created.header("Location"))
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
        long cabinId = lodge.givenCabin();

        long bookingId = lodge.givenGuestBooking(cabinId, aGuestBooking(), newIdempotencyKey());

        lodge.listBookings(cabinId)
                .then()
                .statusCode(200)
                .body("id", hasItem((int) bookingId));
    }

    @Test
    @DisplayName("a stay can check in on the day the previous stay checks out")
    void backToBackStaysAreAllowed() {
        long cabinId = lodge.givenCabin();
        Stay first = Stay.startingIn(30, NIGHTS);
        lodge.givenGuestBooking(cabinId, aGuestBooking().stay(first), newIdempotencyKey());

        lodge.bookCabin(cabinId, newIdempotencyKey(), aGuestBooking().stay(first.followedBy(2)).build())
                .then()
                .statusCode(201)
                .body("checkIn", equalTo(first.checkOut().toString()));
    }

    /** The date of every night of the stay, as the API writes them: check-in up to the night before check-out. */
    private static List<String> nightsOf(Stay stay) {
        return stay.checkIn().datesUntil(stay.checkOut()).map(LocalDate::toString).toList();
    }
}
