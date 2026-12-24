package com.kakum.lodge.tests.config;

/**
 * Where the API under test is running.
 *
 * <p>Read from the {@code api.baseUrl} system property, which Surefire sets from the pom
 * (default {@code http://localhost:8080}). Override with {@code mvn test -Dapi.baseUrl=...}.
 */
public final class ApiConfig {

    public static final String BASE_URL_PROPERTY = "api.baseUrl";
    public static final String DEFAULT_BASE_URL = "http://localhost:8080";

    private ApiConfig() {
    }

    /** The API's base URL, without a trailing slash. */
    public static String baseUrl() {
        String url = System.getProperty(BASE_URL_PROPERTY, DEFAULT_BASE_URL).strip();
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }
}
