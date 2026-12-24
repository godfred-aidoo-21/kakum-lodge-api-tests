package com.kakum.lodge.tests.regression;

import com.kakum.lodge.tests.config.BaseApiTest;
import com.kakum.lodge.tests.support.request.CabinRequestBuilder;
import com.kakum.lodge.tests.support.tags.Regression;
import com.kakum.lodge.tests.support.tags.Smoke;
import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.restassured.http.Method;
import io.restassured.response.Response;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import java.math.BigDecimal;
import java.util.List;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;

import static com.kakum.lodge.tests.support.api.ApiPaths.CABIN;
import static com.kakum.lodge.tests.support.api.ApiPaths.CABINS;
import static com.kakum.lodge.tests.support.api.ApiResponses.apiError;
import static com.kakum.lodge.tests.support.api.ApiResponses.created;
import static com.kakum.lodge.tests.support.api.ApiResponses.fieldError;
import static com.kakum.lodge.tests.support.api.ApiResponses.noContent;
import static com.kakum.lodge.tests.support.api.ApiResponses.ok;
import static com.kakum.lodge.tests.support.api.Schemas.cabin;
import static com.kakum.lodge.tests.support.api.Schemas.cabinList;
import static com.kakum.lodge.tests.support.request.CabinRequestBuilder.*;
import static io.restassured.RestAssured.given;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.params.provider.Arguments.arguments;

/**
 * The front desk's existing cabin endpoints must behave exactly as before the booking feature
 * was added. Mirrors the API's own {@code CabinApiTest} contract over real HTTP.
 *
 * <p>The lodge's own cabins are never changed: every cabin these tests read, update or delete
 * is one they created.
 */
@Regression
@Epic("Front desk (unchanged)")
@Feature("Cabins")
@DisplayName("Front desk (unchanged): cabins")
class FrontDeskCabinRegressionTest extends BaseApiTest {

    private static final String CABIN_NAME = "Treetop";
    private static final int CABIN_SLEEPS = 2;
    private static final BigDecimal CABIN_RATE = new BigDecimal("800.00");

    @Nested
    @DisplayName("reading cabins")
    class Reading {

        @Test
        @DisplayName("GET /api/cabins → 200, every cabin in id order, including a new one")
        void listsCabins() {
            long cabinId = fixtures.givenCabin();

            Response response =
                    given()
                        .spec(LODGE_API)
                    .when()
                        .get(CABINS)
                    .then()
                        .spec(ok(cabinList()))
                        .body("id", hasItem((int) cabinId))
                        .extract().response();

            List<Integer> ids = response.jsonPath().getList("id", Integer.class);
            assertThat("cabins are listed in id order", ids, equalTo(ids.stream().sorted().toList()));
        }

        @Test
        @DisplayName("GET /api/cabins/{id} → 200 with the cabin")
        void getsOneCabin() {
            long cabinId = fixtures.givenCabin(aCabin().name(CABIN_NAME).sleeps(CABIN_SLEEPS).nightlyRate(CABIN_RATE));

            given()
                .spec(LODGE_API)
            .when()
                .get(CABIN, cabinId)
            .then()
                .spec(ok(cabin()))
                .body("id", equalTo((int) cabinId))
                .body("name", equalTo(CABIN_NAME))
                .body("sleeps", equalTo(CABIN_SLEEPS))
                .body("nightlyRate", comparesEqualTo(CABIN_RATE));
        }
    }

    @Nested
    @DisplayName("changing cabins")
    class Changing {

        @Test
        @DisplayName("POST /api/cabins → 201 with the cabin and a Location that resolves to it")
        @Smoke
        void createsCabin() {
            Response createResponse =
                    given()
                        .spec(LODGE_API)
                        .body(aCabin().name(CABIN_NAME).sleeps(CABIN_SLEEPS).nightlyRate(CABIN_RATE).build())
                    .when()
                        .post(CABINS)
                    .then()
                        .spec(created(cabin()))
                        .body("name", equalTo(CABIN_NAME))
                        .body("sleeps", equalTo(CABIN_SLEEPS))
                        .body("nightlyRate", comparesEqualTo(CABIN_RATE))
                        .extract().response();
            long cabinId = createResponse.jsonPath().getLong("id");
            fixtures.removeAfterTest(cabinId);

            assertThat(createResponse.header("Location"), endsWith(CABINS + "/" + cabinId));
            given()
                .spec(LODGE_API)
            .when()
                .get(createResponse.header("Location"))
            .then()
                .spec(ok(cabin()))
                .body("id", equalTo((int) cabinId));
        }

        @Test
        @DisplayName("PUT /api/cabins/{id} → 200 with the changes, which are kept")
        void updatesCabin() {
            long cabinId = fixtures.givenCabin();

            given()
                .spec(LODGE_API)
                .body(aCabin().name(CABIN_NAME).sleeps(CABIN_SLEEPS).nightlyRate(CABIN_RATE).build())
            .when()
                .put(CABIN, cabinId)
            .then()
                .spec(ok(cabin()))
                .body("id", equalTo((int) cabinId))
                .body("name", equalTo(CABIN_NAME));

            given()
                .spec(LODGE_API)
            .when()
                .get(CABIN, cabinId)
            .then()
                .spec(ok(cabin()))
                .body("name", equalTo(CABIN_NAME))
                .body("sleeps", equalTo(CABIN_SLEEPS))
                .body("nightlyRate", comparesEqualTo(CABIN_RATE));
        }

        @Test
        @DisplayName("DELETE /api/cabins/{id} → 204, after which it is not found")
        void deletesCabin() {
            long cabinId = fixtures.givenCabin();

            given()
                .spec(LODGE_API)
            .when()
                .delete(CABIN, cabinId)
            .then()
                .spec(noContent());

            given()
                .spec(LODGE_API)
            .when()
                .get(CABIN, cabinId)
            .then()
                .spec(apiError(404));
        }
    }

    @Nested
    @DisplayName("an unknown cabin → 404")
    class UnknownCabin {

        @Test
        @DisplayName("GET")
        void get() {
            given()
                .spec(LODGE_API)
            .when()
                .get(CABIN, fixtures.givenUnknownCabinId())
            .then()
                .spec(apiError(404));
        }

        @Test
        @DisplayName("PUT")
        void put() {
            given()
                .spec(LODGE_API)
                .body(aCabin().build())
            .when()
                .put(CABIN, fixtures.givenUnknownCabinId())
            .then()
                .spec(apiError(404));
        }

        @Test
        @DisplayName("DELETE")
        void delete() {
            given()
                .spec(LODGE_API)
            .when()
                .delete(CABIN, fixtures.givenUnknownCabinId())
            .then()
                .spec(apiError(404));
        }
    }

    @Nested
    @DisplayName("an invalid cabin → 400 naming the field")
    class InvalidCabin {

        static Stream<Arguments> invalidCabins() {
            return Stream.of(
                    invalid("name missing", c -> c.without(NAME), NAME),
                    invalid("name blank", c -> c.name("  "), NAME),
                    invalid("sleeps zero", c -> c.sleeps(0), SLEEPS),
                    invalid("nightlyRate missing", c -> c.without(NIGHTLY_RATE), NIGHTLY_RATE),
                    invalid("nightlyRate negative", c -> c.nightlyRate(new BigDecimal("-0.01")), NIGHTLY_RATE));
        }

        @ParameterizedTest(name = "POST with {0} → 400 naming {2}")
        @MethodSource("invalidCabins")
        void createIsRejected(String description, UnaryOperator<CabinRequestBuilder> change, String field) {
            given()
                .spec(LODGE_API)
                .body(change.apply(aCabin()).build())
            .when()
                .post(CABINS)
            .then()
                .spec(fieldError(field));
        }

        @Test
        @DisplayName("POST with several invalid fields → 400 naming each of them")
        void everyInvalidFieldIsNamed() {
            given()
                .spec(LODGE_API)
                .body("{\"name\": \"\", \"sleeps\": 0}")
            .when()
                .post(CABINS)
            .then()
                .spec(apiError(400))
                .body("fields", hasKey(NAME))
                .body("fields", hasKey(SLEEPS))
                .body("fields", hasKey(NIGHTLY_RATE));
        }

        @Test
        @DisplayName("PUT with an invalid cabin → 400, and the cabin is unchanged")
        void updateIsRejected() {
            long cabinId = fixtures.givenCabin(aCabin().name(CABIN_NAME));

            given()
                .spec(LODGE_API)
                .body(aCabin().name("").build())
            .when()
                .put(CABIN, cabinId)
            .then()
                .spec(fieldError(NAME));

            given()
                .spec(LODGE_API)
            .when()
                .get(CABIN, cabinId)
            .then()
                .spec(ok(cabin()))
                .body("name", equalTo(CABIN_NAME));
        }

        private static Arguments invalid(String description, UnaryOperator<CabinRequestBuilder> change,
                                         String field) {
            return arguments(description, change, field);
        }
    }

    @Nested
    @DisplayName("a cabin id that is not a number → 400 naming id")
    class NonNumericId {

        @ParameterizedTest(name = "{0} /api/cabins/abc")
        @EnumSource(value = Method.class, names = {"GET", "PUT", "DELETE"})
        void isRejected(Method method) {
            given()
                .spec(LODGE_API)
                .body(aCabin().build())
            .when()
                .request(method, CABIN, "abc")
            .then()
                .spec(fieldError("id"));
        }
    }
}
