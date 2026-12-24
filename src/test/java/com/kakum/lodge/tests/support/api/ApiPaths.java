package com.kakum.lodge.tests.support.api;

/** The API's URL templates and header names, in one place. */
public final class ApiPaths {

    public static final String CABINS = "/api/cabins";
    public static final String CABIN = CABINS + "/{cabinId}";
    public static final String CABIN_BOOKINGS = CABIN + "/bookings";
    public static final String CABIN_AVAILABILITY = CABIN + "/availability";

    public static final String BOOKINGS = "/api/bookings";
    public static final String BOOKING = BOOKINGS + "/{bookingId}";
    public static final String BOOKING_HISTORY = BOOKING + "/history";

    public static final String IDEMPOTENCY_KEY_HEADER = "Idempotency-Key";
    public static final String REPLAYED_HEADER = "Idempotent-Replayed";

    private ApiPaths() {
    }
}
