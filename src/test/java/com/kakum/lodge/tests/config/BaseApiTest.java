package com.kakum.lodge.tests.config;

import com.kakum.lodge.tests.support.api.LodgeApi;
import io.restassured.specification.RequestSpecification;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.extension.ExtendWith;

/**
 * Base for every API test.
 *
 * <ul>
 *   <li>Before any test runs, {@link ApiAvailableExtension} checks that the API is reachable.</li>
 *   <li>Each test gets its own {@link LodgeApi} client in {@link #lodge}. JUnit creates a new
 *       test instance for every test method, so no state is shared between tests.</li>
 *   <li>After each test, everything that test created through {@link #lodge} is removed, so
 *       the suite can run again and again against the same server.</li>
 * </ul>
 */
@ExtendWith(ApiAvailableExtension.class)
public abstract class BaseApiTest {

    protected final LodgeApi lodge = new LodgeApi();

    @AfterEach
    void removeTestData() {
        lodge.cleanUp();
    }

    /**
     * A request with the shared configuration, for the rare test that needs something the
     * client does not offer, such as a body that is not valid JSON.
     */
    protected static RequestSpecification api() {
        return RequestSpecs.jsonApi();
    }
}
