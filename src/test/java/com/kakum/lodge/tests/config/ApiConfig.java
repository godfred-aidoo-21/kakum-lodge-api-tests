package com.kakum.lodge.tests.config;

import java.time.ZoneId;

/**
 * Settings that describe the API under test, read from system properties that Surefire sets
 * from the pom.
 *
 * <ul>
 *   <li>{@code api.baseUrl}: where the API is running (default {@code http://localhost:8080}).</li>
 *   <li>{@code api.lodgeTimeZone}: the time zone the API uses to decide what "today" is. It must
 *       match the API's {@code lodge.time-zone} setting (default {@code Africa/Accra}).</li>
 * </ul>
 *
 * <p>Override either with, for example, {@code mvn test -Dapi.baseUrl=http://localhost:9090}.
 */
public final class ApiConfig {

    public static final String BASE_URL_PROPERTY = "api.baseUrl";
    public static final String DEFAULT_BASE_URL = "http://localhost:8080";

    public static final String LODGE_TIME_ZONE_PROPERTY = "api.lodgeTimeZone";
    public static final String DEFAULT_LODGE_TIME_ZONE = "Africa/Accra";

    private ApiConfig() {
    }

    /** The API's base URL, without a trailing slash. */
    public static String baseUrl() {
        String url = System.getProperty(BASE_URL_PROPERTY, DEFAULT_BASE_URL).strip();
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }

    /** The lodge's time zone, which decides which dates the API treats as past. */
    public static ZoneId lodgeTimeZone() {
        return ZoneId.of(System.getProperty(LODGE_TIME_ZONE_PROPERTY, DEFAULT_LODGE_TIME_ZONE).strip());
    }
}
