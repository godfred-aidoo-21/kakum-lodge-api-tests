package com.kakum.lodge.tests.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import io.qameta.allure.restassured.AllureRestAssured;
import io.restassured.builder.RequestSpecBuilder;
import io.restassured.config.JsonConfig;
import io.restassured.config.LogConfig;
import io.restassured.config.ObjectMapperConfig;
import io.restassured.config.RestAssuredConfig;
import io.restassured.http.ContentType;
import io.restassured.path.json.config.JsonPathConfig;
import io.restassured.specification.RequestSpecification;

/**
 * The one place requests to the API are configured: where the API is, how bodies are written
 * and read, and when requests are logged.
 *
 * <p>Used as {@code given().spec(RequestSpecs.lodgeApi())}. It replaces a
 * {@code .baseUri(...)} in every test, and RestAssured's global static settings are never
 * changed, so nothing leaks between tests. The specification is built once by class
 * initialisation, which the JVM makes thread-safe.
 */
public final class RequestSpecs {

    private static final RequestSpecification LODGE_API = buildLodgeApiSpec();

    private RequestSpecs() {
    }

    /** Base URL, JSON in and out, exact numbers and ISO dates, logging only on failure. */
    public static RequestSpecification lodgeApi() {
        return LODGE_API;
    }

    private static RequestSpecification buildLodgeApiSpec() {
        return new RequestSpecBuilder()
                .setBaseUri(ApiConfig.baseUrl())
                .setConfig(restAssuredConfig())
                .setContentType(ContentType.JSON)
                .setAccept(ContentType.JSON)
                // Attaches every request and response to its test in the Allure report.
                .addFilter(new AllureRestAssured())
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
