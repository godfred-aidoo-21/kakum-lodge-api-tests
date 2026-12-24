package com.kakum.lodge.tests.booking;

import com.kakum.lodge.tests.config.BaseApiTest;
import com.kakum.lodge.tests.support.Concurrently;
import com.kakum.lodge.tests.support.Stay;
import com.kakum.lodge.tests.support.tags.Concurrency;
import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.restassured.response.Response;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import static com.kakum.lodge.tests.support.TestData.newIdempotencyKey;
import static com.kakum.lodge.tests.support.api.ApiPaths.*;
import static com.kakum.lodge.tests.support.api.ApiResponses.ok;
import static com.kakum.lodge.tests.support.api.Schemas.frontDeskBookingList;
import static com.kakum.lodge.tests.support.request.BookingRequestBuilder.aGuestBooking;
import static io.restassured.RestAssured.given;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.*;

/**
 * Simultaneous requests over real HTTP, against the running server.
 *
 * <p>The API's own concurrency tests call its service directly; these send real requests at the
 * same moment, so they also cover the web layer, the JSON handling and the server's threads.
 */
@Concurrency
@Epic("Guest booking")
@Feature("Retry safety")
@Severity(SeverityLevel.CRITICAL)
@DisplayName("Book a cabin: simultaneous requests over HTTP")
class ConcurrencyOverHttpTest extends BaseApiTest {

    private static final int SIMULTANEOUS_REQUESTS = 10;
    private static final Stay STAY = Stay.startingIn(30, 3);

    private long cabinId;

    @BeforeEach
    void givenACabin() {
        cabinId = fixtures.givenCabin();
    }

    @Test
    @DisplayName("the same request with the same key, sent 10 times at once, creates exactly one booking")
    void sameKeyAtOnceCreatesOneBooking() {
        String key = newIdempotencyKey();
        Map<String, Object> booking = aGuestBooking().stay(STAY).build();

        List<Attempt> attempts = Concurrently.run(SIMULTANEOUS_REQUESTS, () -> Attempt.of(
                given()
                    .spec(LODGE_API)
                    .header(IDEMPOTENCY_KEY_HEADER, key)
                    .body(booking)
                .when()
                    .post(CABIN_BOOKINGS, cabinId)));

        assertThat("every request succeeds", attempts.stream().map(Attempt::status).toList(), everyItem(equalTo(201)));
        assertThat("every request gets the same booking", bookingIdsOf(attempts), hasSize(1));
        assertThat("exactly one request created it; the rest were replays",
                attempts.stream().filter(attempt -> !attempt.replayed()).count(), equalTo(1L));

        given()
            .spec(LODGE_API)
            .queryParam("cabinId", cabinId)
        .when()
            .get(BOOKINGS)
        .then()
            .spec(ok(frontDeskBookingList()))
            .body("id", contains(bookingIdsOf(attempts).iterator().next()));
    }

    @Test
    @DisplayName("10 different guests booking the same dates at once: one 201, nine 409, one booking")
    void differentKeysAtOnceCreateOneBooking() {
        Map<String, Object> booking = aGuestBooking().stay(STAY).build();

        List<Attempt> attempts = Concurrently.run(SIMULTANEOUS_REQUESTS, () -> Attempt.of(
                given()
                    .spec(LODGE_API)
                    .header(IDEMPOTENCY_KEY_HEADER, newIdempotencyKey())
                    .body(booking)
                .when()
                    .post(CABIN_BOOKINGS, cabinId)));

        Map<Integer, Long> countByStatus = attempts.stream()
                .collect(Collectors.groupingBy(Attempt::status, Collectors.counting()));
        assertThat(countByStatus, equalTo(Map.of(201, 1L, 409, (long) SIMULTANEOUS_REQUESTS - 1)));

        given()
            .spec(LODGE_API)
            .queryParam("cabinId", cabinId)
        .when()
            .get(BOOKINGS)
        .then()
            .spec(ok(frontDeskBookingList()))
            .body("id", contains(bookingIdsOf(attempts).iterator().next()));
    }

    private static Set<Integer> bookingIdsOf(List<Attempt> attempts) {
        return attempts.stream()
                .map(Attempt::bookingId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
    }

    /** What one of the simultaneous requests got back. {@code bookingId} is null for an error. */
    private record Attempt(int status, Integer bookingId, boolean replayed) {

        static Attempt of(Response response) {
            boolean created = response.statusCode() == 201;
            return new Attempt(
                    response.statusCode(),
                    created ? response.path("id") : null,
                    "true".equals(response.header(REPLAYED_HEADER)));
        }
    }
}
