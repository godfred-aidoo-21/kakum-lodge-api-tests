package com.kakum.lodge.tests.support.fixtures;

import com.kakum.lodge.tests.config.RequestSpecs;
import com.kakum.lodge.tests.support.request.BookingRequestBuilder;
import com.kakum.lodge.tests.support.request.CabinRequestBuilder;

import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedDeque;

import static com.kakum.lodge.tests.support.api.ApiPaths.*;
import static io.restassured.RestAssured.given;

/**
 * Test setup and teardown: the data a test needs before it starts, created through the API.
 *
 * <p>These are the "Given" of a test, not the thing being tested, so they are kept to one line
 * in the test. The request a test is about is always written out in the test itself as
 * {@code given() ... when() ... then()}.
 *
 * <p>Every cabin created here is recorded, and {@link #cleanUp()} cancels all of that cabin's
 * bookings and deletes it, however the test created them. Safe to use from several threads.
 */
public final class LodgeFixtures {

    private static final int OK = 200;
    private static final int CREATED = 201;
    private static final int NO_CONTENT = 204;
    private static final int NOT_FOUND = 404;

    private final Deque<Long> createdCabins = new ConcurrentLinkedDeque<>();

    /** A new cabin with valid defaults; returns its id. */
    public long givenCabin() {
        return givenCabin(CabinRequestBuilder.aCabin());
    }

    /** A new cabin built from {@code cabin}; returns its id. */
    public long givenCabin(CabinRequestBuilder cabin) {
        long cabinId =
                given()
                    .spec(RequestSpecs.lodgeApi())
                    .body(cabin.build())
                .when()
                    .post(CABINS)
                .then()
                    .statusCode(CREATED)
                    .extract().jsonPath().getLong("id");
        createdCabins.push(cabinId);
        return cabinId;
    }

    /**
     * Registers a cabin a test created with its own request, so that {@link #cleanUp()} also
     * removes it (and its bookings).
     */
    public void removeAfterTest(long cabinId) {
        createdCabins.push(cabinId);
    }

    /**
     * The id of a cabin that does not exist: one created and then deleted. Ids are never
     * reused, so unlike a made-up number this can never clash with a real cabin.
     */
    public long givenUnknownCabinId() {
        long cabinId = givenCabin();
        deleteCabin(cabinId);
        return cabinId;
    }

    /** A booking made through the guest endpoint; returns its id. */
    public long givenGuestBooking(long cabinId, BookingRequestBuilder booking, String idempotencyKey) {
        return given()
                    .spec(RequestSpecs.lodgeApi())
                    .header(IDEMPOTENCY_KEY_HEADER, idempotencyKey)
                    .body(booking.build())
                .when()
                    .post(CABIN_BOOKINGS, cabinId)
                .then()
                    .statusCode(CREATED)
                    .extract().jsonPath().getLong("id");
    }

    /** A booking made through the front desk's endpoint; returns its id. */
    public long givenFrontDeskBooking(BookingRequestBuilder booking) {
        return given()
                    .spec(RequestSpecs.lodgeApi())
                    .body(booking.build())
                .when()
                    .post(BOOKINGS)
                .then()
                    .statusCode(CREATED)
                    .extract().jsonPath().getLong("id");
    }

    /**
     * For every cabin created here, newest first: cancels its bookings, then deletes it.
     * Anything a test already removed itself is skipped.
     *
     * @throws IllegalStateException if anything could not be removed, listing what
     */
    public void cleanUp() {
        List<String> problems = new ArrayList<>();
        for (Long cabinId = createdCabins.poll(); cabinId != null; cabinId = createdCabins.poll()) {
            for (long bookingId : bookingIdsOf(cabinId)) {
                expectRemoved("booking " + bookingId, cancelBooking(bookingId), problems);
            }
            expectRemoved("cabin " + cabinId, deleteCabin(cabinId), problems);
        }
        if (!problems.isEmpty()) {
            throw new IllegalStateException("Test cleanup failed: " + String.join("; ", problems));
        }
    }

    private static List<Long> bookingIdsOf(long cabinId) {
        return given()
                    .spec(RequestSpecs.lodgeApi())
                    .queryParam("cabinId", cabinId)
                .when()
                    .get(BOOKINGS)
                .then()
                    .statusCode(OK)
                    .extract().jsonPath().getList("id", Long.class);
    }

    private static int cancelBooking(long bookingId) {
        return given().spec(RequestSpecs.lodgeApi()).when().delete(BOOKING, bookingId).statusCode();
    }

    private static int deleteCabin(long cabinId) {
        return given().spec(RequestSpecs.lodgeApi()).when().delete(CABIN, cabinId).statusCode();
    }

    private static void expectRemoved(String what, int status, List<String> problems) {
        if (status != NO_CONTENT && status != NOT_FOUND) {
            problems.add(what + " returned HTTP " + status);
        }
    }
}
