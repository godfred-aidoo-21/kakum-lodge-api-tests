package com.kakum.lodge.tests.support.api;

import com.kakum.lodge.tests.config.RequestSpecs;
import com.kakum.lodge.tests.support.request.BookingRequestBuilder;
import com.kakum.lodge.tests.support.request.CabinRequestBuilder;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.function.LongFunction;

import static com.kakum.lodge.tests.support.api.ApiPaths.*;

/**
 * A thin client for the Kakum Lodge API, one method per endpoint.
 *
 * <p>Endpoint methods return the raw {@link Response}, so each test makes its own assertions.
 * The {@code given...} methods are for a test's setup: they create something, check that it was
 * created, and return its id.
 *
 * <p>Every cabin and booking created through this client is recorded, and {@link #cleanUp()}
 * removes them again. It is safe to use from several threads at once.
 */
public final class LodgeApi {

    private static final int CREATED = 201;
    private static final int NO_CONTENT = 204;
    private static final int NOT_FOUND = 404;

    private final Deque<Long> createdCabins = new ConcurrentLinkedDeque<>();
    private final Deque<Long> createdBookings = new ConcurrentLinkedDeque<>();

    // ---------------------------------------------------------------- cabins

    public Response listCabins() {
        return request().get(CABINS);
    }

    public Response getCabin(long cabinId) {
        return request().get(CABIN, cabinId);
    }

    public Response createCabin(Map<String, ?> body) {
        return recordCreated(request().body(body).post(CABINS), createdCabins);
    }

    public Response updateCabin(long cabinId, Map<String, ?> body) {
        return request().body(body).put(CABIN, cabinId);
    }

    public Response deleteCabin(long cabinId) {
        return request().delete(CABIN, cabinId);
    }

    // ---------------------------------------------------------------- guest booking

    /** {@code POST /api/cabins/{cabinId}/bookings} with the given {@code Idempotency-Key}. */
    public Response bookCabin(long cabinId, String idempotencyKey, Map<String, ?> body) {
        Objects.requireNonNull(idempotencyKey, "idempotencyKey: use bookCabinWithoutKey to leave it out");
        return recordCreated(
                request().header(IDEMPOTENCY_KEY_HEADER, idempotencyKey).body(body).post(CABIN_BOOKINGS, cabinId),
                createdBookings);
    }

    /** The same request with no {@code Idempotency-Key} header at all. */
    public Response bookCabinWithoutKey(long cabinId, Map<String, ?> body) {
        return recordCreated(request().body(body).post(CABIN_BOOKINGS, cabinId), createdBookings);
    }

    public Response availability(long cabinId, LocalDate from, LocalDate to) {
        return availability(cabinId, from.toString(), to.toString());
    }

    /** Takes the dates as text, so tests can also send badly formatted ones. */
    public Response availability(long cabinId, String from, String to) {
        return request().queryParam("from", from).queryParam("to", to).get(CABIN_AVAILABILITY, cabinId);
    }

    // ---------------------------------------------------------------- front-desk bookings

    public Response listBookings() {
        return request().get(BOOKINGS);
    }

    public Response listBookings(long cabinId) {
        return request().queryParam("cabinId", cabinId).get(BOOKINGS);
    }

    public Response getBooking(long bookingId) {
        return request().get(BOOKING, bookingId);
    }

    public Response createFrontDeskBooking(Map<String, ?> body) {
        return recordCreated(request().body(body).post(BOOKINGS), createdBookings);
    }

    public Response updateBooking(long bookingId, Map<String, ?> body) {
        return request().body(body).put(BOOKING, bookingId);
    }

    /** {@code DELETE /api/bookings/{id}}: cancels the booking; its history is kept. */
    public Response cancelBooking(long bookingId) {
        return request().delete(BOOKING, bookingId);
    }

    public Response history(long bookingId) {
        return request().get(BOOKING_HISTORY, bookingId);
    }

    // ---------------------------------------------------------------- setup helpers

    /** Creates a cabin with valid defaults and returns its id. */
    public long givenCabin() {
        return givenCabin(CabinRequestBuilder.aCabin());
    }

    public long givenCabin(CabinRequestBuilder cabin) {
        return idOf(createCabin(cabin.build()), "cabin");
    }

    /** Books the cabin through the guest endpoint with a new key and returns the booking id. */
    public long givenGuestBooking(long cabinId, BookingRequestBuilder booking, String idempotencyKey) {
        return idOf(bookCabin(cabinId, idempotencyKey, booking.build()), "guest booking");
    }

    /** Creates a booking through the front-desk endpoint and returns its id. */
    public long givenFrontDeskBooking(BookingRequestBuilder booking) {
        return idOf(createFrontDeskBooking(booking.build()), "front-desk booking");
    }

    // ---------------------------------------------------------------- cleanup

    /**
     * Cancels every booking and then deletes every cabin this client created, newest first.
     * Anything a test already removed itself (a {@code 404}) is skipped.
     *
     * @throws IllegalStateException if anything could not be removed, listing what
     */
    public void cleanUp() {
        List<String> problems = new ArrayList<>();
        removeAll(createdBookings, this::cancelBooking, "booking", problems);
        removeAll(createdCabins, this::deleteCabin, "cabin", problems);
        if (!problems.isEmpty()) {
            throw new IllegalStateException("Test cleanup failed: " + String.join("; ", problems));
        }
    }

    // ---------------------------------------------------------------- internals

    private static RequestSpecification request() {
        return RequestSpecs.jsonApi();
    }

    private static Response recordCreated(Response response, Deque<Long> created) {
        if (response.statusCode() == CREATED) {
            created.push(response.jsonPath().getLong("id"));
        }
        return response;
    }

    private static long idOf(Response response, String what) {
        response.then().statusCode(CREATED);
        Number id = response.path("id");
        if (id == null) {
            throw new IllegalStateException("Created " + what + " has no id: " + response.asString());
        }
        return id.longValue();
    }

    private static void removeAll(Deque<Long> ids, LongFunction<Response> remove,
                                  String what, List<String> problems) {
        for (Long id = ids.poll(); id != null; id = ids.poll()) {
            int status = remove.apply(id).statusCode();
            if (status != NO_CONTENT && status != NOT_FOUND) {
                problems.add(what + " " + id + " returned HTTP " + status);
            }
        }
    }
}
