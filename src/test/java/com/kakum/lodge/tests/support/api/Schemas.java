package com.kakum.lodge.tests.support.api;

import io.restassured.module.jsv.JsonSchemaValidator;

import static io.restassured.module.jsv.JsonSchemaValidator.matchesJsonSchemaInClasspath;

/**
 * Matchers that check a response body against the JSON schemas in {@code src/test/resources/schemas}.
 *
 * <p>The schemas check what the API's {@code docs/openapi.yaml} promises: every field the API
 * always returns must be present (the spec itself marks none as required), with the right type
 * and format. So a missing, renamed or wrongly typed field fails the test.
 *
 * <p>Fields the API adds later are deliberately allowed. New fields are expected (for example
 * when seasonal pricing arrives), and a test about bookings should not fail because of one.
 *
 * <pre>{@code
 * given().spec(LODGE_API).when().get(CABIN, id).then().body(Schemas.cabin());
 * }</pre>
 */
public final class Schemas {

    private static final String DIRECTORY = "schemas/";

    private Schemas() {
    }

    /** {@code ApiError}, the body of every 4xx response. */
    public static JsonSchemaValidator apiError() {
        return schema("api-error.json");
    }

    /** {@code CabinResponse}. */
    public static JsonSchemaValidator cabin() {
        return schema("cabin.json");
    }

    /** A list of {@code CabinResponse}, from {@code GET /api/cabins}. */
    public static JsonSchemaValidator cabinList() {
        return schema("cabin-list.json");
    }

    /** {@code BookingResponse}, the front desk's view of a booking. */
    public static JsonSchemaValidator frontDeskBooking() {
        return schema("booking.json");
    }

    /** A list of {@code BookingResponse}, from {@code GET /api/bookings}. */
    public static JsonSchemaValidator frontDeskBookingList() {
        return schema("booking-list.json");
    }

    /** {@code CabinBookingResponse}, a guest booking with its price. */
    public static JsonSchemaValidator guestBooking() {
        return schema("cabin-booking.json");
    }

    /** {@code AvailabilityResponse}. */
    public static JsonSchemaValidator availability() {
        return schema("availability.json");
    }

    /** A list of {@code BookingEventResponse}, oldest first. */
    public static JsonSchemaValidator bookingHistory() {
        return schema("booking-history.json");
    }

    private static JsonSchemaValidator schema(String file) {
        return matchesJsonSchemaInClasspath(DIRECTORY + file);
    }
}
