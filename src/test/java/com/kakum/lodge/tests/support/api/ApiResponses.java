package com.kakum.lodge.tests.support.api;

import io.restassured.builder.ResponseSpecBuilder;
import io.restassured.http.ContentType;
import io.restassured.specification.ResponseSpecification;

import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.notNullValue;

/** Reusable checks on responses, so every test asserts the same contract the same way. */
public final class ApiResponses {

    private ApiResponses() {
    }

    /**
     * An error in the API's {@code ApiError} shape:
     * {@code {timestamp, status, error, message, fields}}, with {@code status} matching the
     * HTTP status. Tests add their own checks on {@code message} and {@code fields}.
     */
    public static ResponseSpecification apiError(int status) {
        return new ResponseSpecBuilder()
                .expectStatusCode(status)
                .expectContentType(ContentType.JSON)
                .expectBody("status", equalTo(status))
                .expectBody("timestamp", notNullValue())
                .expectBody("error", notNullValue())
                .expectBody("message", notNullValue())
                .expectBody("fields", notNullValue())
                .build();
    }

    /** A {@code 400} that names {@code field} as wrong, with the API's explanation of why. */
    public static ResponseSpecification fieldError(String field) {
        return new ResponseSpecBuilder()
                .addResponseSpecification(apiError(400))
                .expectBody("fields." + quoted(field), notNullValue())
                .build();
    }

    /** Quotes a field name for a JSON path, so names like "Idempotency-Key" work too. */
    private static String quoted(String field) {
        return "'" + field + "'";
    }
}
