package com.kakum.lodge.tests.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import io.restassured.builder.RequestSpecBuilder;
import io.restassured.config.JsonConfig;
import io.restassured.config.LogConfig;
import io.restassured.config.ObjectMapperConfig;
import io.restassured.config.RestAssuredConfig;
import io.restassured.http.ContentType;
import io.restassured.path.json.config.JsonPathConfig;
import io.restassured.specification.RequestSpecification;
import org.junit.jupiter.api.extension.ExtendWith;

import static io.restassured.RestAssured.given;

/**
 * Shared setup for every API test: where the API is, how bodies are written and read,
 * and when requests are logged.
 *
 * <p>The API under test runs separately (see {@link ApiConfig}). Before any test runs,
 * {@link ApiAvailableExtension} checks that it is reachable.
 *
 * <p>All configuration lives in one immutable request specification. RestAssured's global
 * static settings are never changed, so nothing leaks between tests, and the specification is
 * built once by class initialisation, which the JVM makes thread-safe.
 */
@ExtendWith(ApiAvailableExtension.class)
public abstract class BaseApiTest {

    private static final RequestSpecification REQUEST_SPEC = buildRequestSpec();

    /** Start of every request: JSON in and out, using the shared configuration. */
    protected static RequestSpecification api() {
        return given().spec(REQUEST_SPEC);
    }

    private static RequestSpecification buildRequestSpec() {
        return new RequestSpecBuilder()
                .setBaseUri(ApiConfig.baseUrl())
                .setConfig(restAssuredConfig())
                .setContentType(ContentType.JSON)
                .setAccept(ContentType.JSON)
                .build();
    }

    private static RestAssuredConfig restAssuredConfig() {
        return RestAssuredConfig.config()
                // Print the full request and response, but only for a test that fails.
                .logConfig(LogConfig.logConfig().enableLoggingOfRequestAndResponseIfValidationFails())
                // Read JSON numbers as BigDecimal, so prices like 2700.00 compare exactly.
                .jsonConfig(JsonConfig.jsonConfig()
                        .numberReturnType(JsonPathConfig.NumberReturnType.BIG_DECIMAL))
                // Write LocalDate as "2027-02-10", the format the API expects.
                .objectMapperConfig(ObjectMapperConfig.objectMapperConfig()
                        .jackson2ObjectMapperFactory((type, charset) -> objectMapper()));
    }

    private static ObjectMapper objectMapper() {
        return new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    }
}
