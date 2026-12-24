package com.kakum.lodge.tests.support.api;

import io.restassured.builder.ResponseSpecBuilder;
import io.restassured.http.ContentType;
import io.restassured.module.jsv.JsonSchemaValidator;
import io.restassured.specification.ResponseSpecification;

import static org.hamcrest.Matchers.emptyString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.notNullValue;

/**
 * Reusable checks on responses, so every test asserts the same contract the same way:
 * the status code, the {@code Content-Type} header and the body against its schema.
 *
 * <pre>{@code
 * .then().spec(created(Schemas.guestBooking()))
 * .then().spec(ok(Schemas.frontDeskBookingList()))
 * .then().spec(noContent())
 * .then().spec(apiError(409))
 * }</pre>
 */
public final class ApiResponses {

    private ApiResponses() {
    }

    /** {@code 200 OK}, a JSON body, and the body matches {@code schema}. */
    public static ResponseSpecification ok(JsonSchemaValidator schema) {
        return json(200, schema);
    }

    /** {@code 201 Created}, a JSON body, and the body matches {@code schema}. */
    public static ResponseSpecification created(JsonSchemaValidator schema) {
        return json(201, schema);
    }

    /** {@code 204 No Content}, with an empty body. */
    public static ResponseSpecification noContent() {
        return new ResponseSpecBuilder()
                .expectStatusCode(204)
                .expectBody(emptyString())
                .build();
    }

    /**
     * An error with the given HTTP status, whose body matches the {@code ApiError} schema
     * ({@code {timestamp, status, error, message, fields}}) and whose {@code status} field
     * matches the HTTP status. Tests add their own checks on {@code message} and {@code fields}.
     */
    public static ResponseSpecification apiError(int status) {
        return new ResponseSpecBuilder()
                .addResponseSpecification(json(status, Schemas.apiError()))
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

    private static ResponseSpecification json(int status, JsonSchemaValidator schema) {
        return new ResponseSpecBuilder()
                .expectStatusCode(status)
                .expectContentType(ContentType.JSON)
                .expectBody(schema)
                .build();
    }

    /** Quotes a field name for a JSON path, so names like "Idempotency-Key" work too. */
    private static String quoted(String field) {
        return "'" + field + "'";
    }
}
