package com.kakum.lodge.tests.config;

import org.junit.jupiter.api.extension.BeforeAllCallback;
import org.junit.jupiter.api.extension.ExtensionContext;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/**
 * Stops the run with one clear message when the API under test is not running, instead of
 * letting every test fail with its own connection error.
 *
 * <p>The API is checked once per test run. The result is kept in JUnit's root store, so every
 * later test class reuses it instead of calling the API (and possibly waiting for a timeout)
 * again.
 */
public final class ApiAvailableExtension implements BeforeAllCallback {

    static final String HEALTH_PATH = "/api/cabins";
    private static final Duration TIMEOUT = Duration.ofSeconds(5);
    private static final ExtensionContext.Namespace NAMESPACE =
            ExtensionContext.Namespace.create(ApiAvailableExtension.class);

    @Override
    public void beforeAll(ExtensionContext context) {
        ApiStatus status = context.getRoot().getStore(NAMESPACE)
                .getOrComputeIfAbsent(ApiStatus.class, key -> check(ApiConfig.baseUrl()), ApiStatus.class);

        if (!status.reachable()) {
            throw new IllegalStateException(status.problem());
        }
    }

    static ApiStatus check(String baseUrl) {
        String target = "GET " + baseUrl + HEALTH_PATH;
        try (HttpClient client = HttpClient.newBuilder().connectTimeout(TIMEOUT).build()) {
            HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + HEALTH_PATH))
                    .timeout(TIMEOUT)
                    .GET()
                    .build();
            int status = client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
            return status == 200
                    ? ApiStatus.up()
                    : ApiStatus.down(target + " returned HTTP " + status + " instead of 200");
        } catch (IOException | IllegalArgumentException e) {
            return ApiStatus.down(target + " failed: " + e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return ApiStatus.down(target + " was interrupted");
        }
    }

    /** The outcome of the check; {@code problem} explains what is wrong when it is not reachable. */
    record ApiStatus(boolean reachable, String problem) {

        static ApiStatus up() {
            return new ApiStatus(true, null);
        }

        static ApiStatus down(String detail) {
            return new ApiStatus(false, "The Kakum Lodge API is not available (" + detail + "). "
                    + "Start it in the API repository with 'mvn spring-boot:run', "
                    + "or point the tests at it with -D" + ApiConfig.BASE_URL_PROPERTY + "=<url>.");
        }
    }
}
