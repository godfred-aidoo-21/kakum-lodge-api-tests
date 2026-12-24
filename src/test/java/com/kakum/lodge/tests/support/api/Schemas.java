package com.kakum.lodge.tests.support.api;

import io.restassured.module.jsv.JsonSchemaValidator;

import static io.restassured.module.jsv.JsonSchemaValidator.matchesJsonSchemaInClasspath;

/**
 * Matchers that check a response body against the JSON schemas in {@code src/test/resources/schemas}.
 *
 * <p>The schemas follow the API's {@code docs/openapi.yaml}, with two deliberate differences:
 * every field the API always returns is required (the spec marks none), and unexpected fields
 * are rejected. So a missing, renamed, wrongly typed or extra field fails the test.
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

    /** {@code BookingResponse}, the front desk's booking, which has no price. */
    public static JsonSchemaValidator frontDeskBooking() {
        return schema("booking.json");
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
