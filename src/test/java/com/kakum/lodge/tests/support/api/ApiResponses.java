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
     * An error with the given HTTP status, whose body matches the {@code ApiError} schema
     * ({@code {timestamp, status, error, message, fields}}) and whose {@code status} field
     * matches the HTTP status. Tests add their own checks on {@code message} and {@code fields}.
     */
    public static ResponseSpecification apiError(int status) {
        return new ResponseSpecBuilder()
                .expectStatusCode(status)
                .expectContentType(ContentType.JSON)
                .expectBody(Schemas.apiError())
                .expectBody("status", equalTo(status))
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
