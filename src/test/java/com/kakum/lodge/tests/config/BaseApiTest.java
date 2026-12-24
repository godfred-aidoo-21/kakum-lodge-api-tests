package com.kakum.lodge.tests.config;

import com.kakum.lodge.tests.support.fixtures.LodgeFixtures;
import io.restassured.specification.RequestSpecification;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.extension.ExtendWith;

/**
 * Base for every API test.
 *
 * <ul>
 *   <li>Before any test runs, {@link ApiAvailableExtension} checks that the API is reachable,
 *       and {@link AllureEnvironmentExtension} records which API is being tested.</li>
 *   <li>{@link #LODGE_API} is the request specification every request starts from:
 *       {@code given().spec(LODGE_API)}.</li>
 *   <li>Each test gets its own {@link #fixtures} for its setup. JUnit creates a new test
 *       instance for every test method, so no state is shared between tests.</li>
 *   <li>After each test, everything it created is removed, so the suite can run again and
 *       again against the same server.</li>
 * </ul>
 */
@ExtendWith({ApiAvailableExtension.class, AllureEnvironmentExtension.class})
public abstract class BaseApiTest {

    protected static final RequestSpecification LODGE_API = RequestSpecs.lodgeApi();

    protected final LodgeFixtures fixtures = new LodgeFixtures();

    @AfterEach
    void removeTestData() {
        fixtures.cleanUp();
    }
}
