# Kakum Lodge API: Black-Box Tests

[![API tests](https://github.com/godfred-aidoo-21/kakum-lodge-api-tests/actions/workflows/api-tests.yml/badge.svg)](https://github.com/godfred-aidoo-21/kakum-lodge-api-tests/actions/workflows/api-tests.yml)

A REST Assured test suite that checks the Kakum Lodge cabins API from the outside, over real
HTTP, the way a guest's app or the front desk would use it.

It tests the API in
[spring-web-c-kakum-lodge](https://github.com/godfred-aidoo-21/-spring-web-c-kakum-lodge): the
existing front-desk endpoints, and the guest booking feature (retry-safe booking with an
`Idempotency-Key`, `409` on overlapping dates, booking history and availability).

This suite only talks to the API through its public endpoints. It has no access to the API's
code or data store, so every check is made through HTTP requests and responses.

**Test strategy:** [docs/TEST-STRATEGY.md](docs/TEST-STRATEGY.md) covers the endpoints in scope,
the tools, exactly which tests prove that a retried booking is never duplicated and that an
overlapping booking is refused, what each test covers, and what is not covered.

**154 tests, all passing** against the running API: 144 API tests over real HTTP, plus 10 unit
tests for the suite's own helpers (dates and contract schemas).

## Contents

- [Prerequisites](#prerequisites)
- [Running the tests](#running-the-tests)
- [Running in Docker](#running-in-docker)
- [The pipeline](#the-pipeline)
- [The Allure report](#the-allure-report)
- [Postman collection](#postman-collection)
- [Project structure](#project-structure)
- [What is tested](#what-is-tested)

## Prerequisites

- JDK 21
- Maven 3.9 or later
- The API running and reachable (by default on `http://localhost:8080`)
- Optional: Docker, to [run the suite in a container](#running-in-docker)
- Optional: Node.js, to run the [Postman collection](#postman-collection) with Newman

## Running the tests

The API and the tests live in **two separate repositories**, so use two terminals.

1. **Terminal 1: start the API** in the API repository, and leave it running:

   ```bash
   cd spring-web-c-kakum-lodge
   mvn spring-boot:run
   ```

   Wait for `Started LodgeApiApplication`. Running `mvn spring-boot:run` in *this* repository
   fails with "No plugin found for prefix 'spring-boot'": this project contains only tests.

2. **Terminal 2: run the tests** in this repository:

   ```bash
   cd kakum-lodge-api-tests
   mvn verify
   ```

   This runs every test, generates the [Allure report](#the-allure-report), and then fails the
   build if any test failed. The report is generated either way.

| Command | What it does |
| --- | --- |
| `mvn verify` | The whole suite, plus the Allure report. **Use this.** |
| `mvn test` | Only the 10 unit tests of the suite's own helpers. No API needed, a few seconds |

If the API is not running, the suite stops at once with one clear message instead of a
connection error per test:

```
The Kakum Lodge API is not available (GET http://localhost:8080/api/cabins failed: java.net.ConnectException).
Start it in the API repository with 'mvn spring-boot:run', or point the tests at it with -Dapi.baseUrl=<url>.
```

### Settings

| Property | Default | What it is |
| --- | --- | --- |
| `api.baseUrl` | `http://localhost:8080` | Where the API under test is running |
| `api.lodgeTimeZone` | `Africa/Accra` | The time zone the API uses for "today". Must match the API's `lodge.time-zone` |

Override either on the command line, for example:

```bash
mvn verify -Dapi.baseUrl=http://localhost:9090
```

### Running part of the suite

| Command | Runs |
| --- | --- |
| `mvn verify -Dgroups=smoke` | One key test per feature: a quick check that the API basically works |
| `mvn verify -Dgroups=regression` | Only the front desk's existing cabin and booking endpoints |
| `mvn verify -Dgroups=concurrency` | Only the simultaneous-request tests |
| `mvn verify -DexcludedGroups=concurrency` | Everything except the slower simultaneous-request tests |
| `mvn verify -Dit.test=IdempotencyTest` | One API test class |

The API keeps its data in memory. The tests create their own cabins and bookings with dates
relative to today, so they can be run repeatedly against the same running server without a
restart.

### How a run works

The API tests run as Maven *integration tests*, so the report can be written before the build
is allowed to fail:

| Maven phase | Plugin | What happens |
| --- | --- | --- |
| `test` | Surefire | Unit tests of the suite's own helpers (`support/**`) |
| `integration-test` | Failsafe | API tests (`booking/**`, `regression/**`) against the running API. Failures are recorded, not yet fatal |
| `post-integration-test` | Allure | The Allure report is generated, **whether the tests passed or failed** |
| `verify` | Failsafe | The build **fails** if any API test failed |

## Running in Docker

The `Dockerfile` packages the suite with its own JDK 21 and Maven, so it runs the same way on any
machine and in the pipeline. The API still runs separately and must be reachable from the
container.

```bash
docker build -t kakum-lodge-api-tests .

docker run --rm \
  -e API_BASE_URL=http://host.docker.internal:8080 \
  -v "$PWD/results:/results" \
  kakum-lodge-api-tests
```

- **`API_BASE_URL`** is where the container finds the API. `host.docker.internal` is your own
  machine as seen from inside the container (Docker Desktop on Windows and macOS). On Linux, add
  `--network host` and use `http://localhost:8080`.
- **`/results`** receives everything the run produces. With the mount above, it appears in
  `./results` on your machine:

  | Folder | Contents |
  | --- | --- |
  | `results/allure-report/index.html` | The Allure report |
  | `results/allure-results/` | Raw Allure results |
  | `results/failsafe-reports/`, `results/surefire-reports/` | JUnit XML results |

- **The exit code is the result:** `0` if every test passed, non-zero if any failed.
- **Extra Maven arguments are passed through**, for example
  `docker run --rm ... kakum-lodge-api-tests -Dgroups=smoke`.

How the image is built:

- Based on the pinned `maven:3.10.3-eclipse-temurin-21` image.
- Dependencies are downloaded in their own layer, which is rebuilt only when `pom.xml` changes.
- The tests are compiled during the build, so a broken test fails the build rather than the run.
- The Allure report tool is downloaded during the build, so a run doesn't have to.
- The suite runs as an ordinary user, not root.

## The pipeline

`.github/workflows/api-tests.yml` runs the suite automatically, so nobody has to remember to.

**When it runs**

| Trigger | Why |
| --- | --- |
| Every push and pull request to this repository | A change to the tests is checked straight away |
| Nightly at 02:00 UTC | A change to the API is caught even when this repository does not change |
| **Run workflow** button on the Actions tab | On demand, for example before a release |

**What a run does**

1. Checks out this repository and the API repository's `main` branch. The API's code is only
   read, never changed.
2. Builds the API, starts it, and waits until it answers (up to 2 minutes).
3. Builds the test image from the `Dockerfile` and runs the whole suite in it against the API.
4. **Fails the build if any test fails.**
5. Whatever the result, publishes:

   | Artifact | Contents |
   | --- | --- |
   | `allure-report` | The Allure report: download it and open `index.html` |
   | `test-results` | Raw Allure results and JUnit XML |
   | `api-log` | The API's log, only when the run failed |

6. Writes a short summary on the run's page (passed, failed, broken, skipped, total), so the
   result can be seen at a glance without reading a log.

**Resilient to download hiccups.** Maven Central sometimes answers GitHub's shared runners with
`429 Too Many Requests`, which would fail a run for reasons that have nothing to do with the
API. So:

- Maven dependencies (for both the API and this suite) and the test image's layers are cached
  between runs, so most runs download very little.
- The two steps that download from Maven Central, building the API and building the test image,
  are retried with a growing pause (`.github/scripts/retry.sh`), with a warning in the log. A
  real build error fails every attempt, so it still fails the run.

Actions are pinned to exact versions (`actions/checkout@v7.0.1`, `actions/setup-java@v6.3.0`,
`actions/upload-artifact@v7.0.2`, `docker/setup-buildx-action@v4.4.1`,
`docker/build-push-action@v7.4.0`), the job has read-only permissions, and a newer push to the
same branch cancels a run still in progress.

## The Allure report

Every `mvn verify` writes a report to **`target/allure-report/index.html`**. It is a single,
self-contained file: open it straight from disk in a browser, or download it from the pipeline
run. No web server is needed.

What it shows:

- **Overview:** how many tests passed and failed, the run time, and which API was tested
  (base URL, lodge time zone, Java version).
- **Behaviors:** tests grouped the way the business thinks about them. Epics are *Guest booking*,
  *Front desk (unchanged)* and *Test suite helpers*. Features include *Retry safety*,
  *Overlapping bookings*, *Booking history* and *Availability*.
- **Severity:** the retry-safety and overlap tests are marked **critical**, so those failures
  stand out.
- **Every test's detail:** its steps, and **every HTTP request and response it sent**,
  including headers and body, attached automatically. A failed test shows the assertion that
  failed next to the exact response that caused it.

The raw results are in `target/allure-results`. To browse them on a local server instead, run
`mvn allure:serve`.

## Postman collection

`postman/` holds the collection used to explore the API and sanity-check the same endpoints by
hand. The REST Assured suite is what runs in the pipeline; the collection is for a quick look,
or for trying a request before writing a test for it.

| File | What it is |
| --- | --- |
| `kakum-lodge-api.postman_collection.json` | 30 requests covering every endpoint and method, each with checks on status, headers and body |
| `kakum-lodge-local.postman_environment.json` | `baseUrl` for an API running locally on port 8080 |

It runs top to bottom as one flow, so it works with **Run collection** in Postman or from the
command line:

| Folder | What it does |
| --- | --- |
| 1. Cabins | Creates its own cabin, then lists, reads and updates it; unknown cabin (404); invalid cabin (400) |
| 2. Book a cabin | Books the cabin (201); sends the same request again and gets the same booking, then checks there is only one; same key with different content (422); overlapping dates (409); missing key and past check-in (400); unknown cabin (404) |
| 3. Availability | Booked window (not available, `Cache-Control: no-store`); free window (with a quote); invalid window (400) |
| 4. Front desk bookings | Creates, lists, reads and updates bookings; unknown booking (404); check-out not after check-in (400) |
| 5. History and clean-up | Cancels the booking (204) and shows it is gone (404) but its history is kept; then removes everything the run created |

Dates are worked out from today, and every booking attempt uses a new `Idempotency-Key` except
the requests that repeat one on purpose, so the collection can be run again and again.

**In Postman:** import both files, select the *Kakum Lodge - local* environment, start the API,
and run the collection.

**From the command line,** with Node.js installed:

```bash
npx newman run postman/kakum-lodge-api.postman_collection.json \
  -e postman/kakum-lodge-local.postman_environment.json
```

Result against the running API: 30 requests, 98 checks, all passing, and the server left as it
was found.

## Project structure

```
kakum-lodge-api-tests/
├── pom.xml                                   Pinned dependencies; Surefire, Failsafe and Allure; the test settings
├── .github/
│   ├── workflows/api-tests.yml               The pipeline: runs the suite on every push and publishes the report
│   └── scripts/retry.sh                      Retries a pipeline step that downloads from Maven Central
├── Dockerfile                                Runs the suite in a container
├── .dockerignore                             Keeps the image to pom.xml and src/
├── .gitattributes                            Keeps shell scripts on Linux line endings
├── README.md                                 This file: how to run the suite
├── docs/TEST-STRATEGY.md                     The test strategy: scope, tools, coverage, evidence, limits
├── postman/                                  Collection for exploring and sanity-checking the API
│   ├── kakum-lodge-api.postman_collection.json
│   └── kakum-lodge-local.postman_environment.json
└── src/test/
    ├── resources/schemas/                    JSON schemas, derived from the API's docs/openapi.yaml
    │   ├── definitions.json                  Shared parts: date, price
    │   ├── api-error.json                    Every 4xx response
    │   ├── cabin.json                        A cabin
    │   ├── cabin-list.json                   The list of cabins
    │   ├── booking.json                      A front-desk booking
    │   ├── booking-list.json                 The list of front-desk bookings
    │   ├── cabin-booking.json                A guest booking, with its price
    │   ├── availability.json                 An availability answer
    │   └── booking-history.json              A booking's history
    └── java/com/kakum/lodge/tests/
        ├── booking/                          The book-a-cabin feature
        │   ├── CabinBookingCreateTest.java       Successful bookings (201)
        │   ├── CabinBookingValidationTest.java   Invalid input and boundaries (400)
        │   ├── CabinBookingNotFoundTest.java     Unknown cabin (404)
        │   ├── CabinBookingConflictTest.java     Overlapping dates (409)
        │   ├── IdempotencyTest.java              Retry safety (201 replay, 422)
        │   ├── ConcurrencyOverHttpTest.java      Simultaneous requests
        │   ├── BookingHistoryTest.java           Booking history
        │   └── AvailabilityTest.java             Availability and price quote
        ├── regression/                       The front desk's existing endpoints, unchanged
        │   ├── FrontDeskCabinRegressionTest.java
        │   └── FrontDeskBookingRegressionTest.java
        ├── config/                           How the suite reaches the API
        │   ├── ApiConfig.java                    Settings: base URL, lodge time zone
        │   ├── RequestSpecs.java                 The shared REST Assured request specification
        │   ├── ApiAvailableExtension.java        Stops the run with a clear message if the API is down
        │   ├── AllureEnvironmentExtension.java   Records which API was tested, for the report's overview
        │   └── BaseApiTest.java                  Base class: LODGE_API, fixtures, cleanup after each test
        └── support/                          Helpers the tests share
            ├── api/
            │   ├── ApiPaths.java                 URL templates and header names
            │   ├── ApiResponses.java             Reusable checks: ok, created, noContent, apiError, fieldError
            │   ├── Schemas.java                  Matchers for the JSON schemas
            │   └── SchemasTest.java              Unit tests: schemas allow new fields, catch missing ones
            ├── fixtures/LodgeFixtures.java       Test setup (givenCabin, ...) and cleanup
            ├── request/                          Request bodies, valid by default
            │   ├── RequestBody.java                  with(field, value), without(field)
            │   ├── BookingRequestBuilder.java        aGuestBooking(), aFrontDeskBooking(cabinId)
            │   └── CabinRequestBuilder.java          aCabin()
            ├── tags/                             Annotations for running part of the suite
            │   ├── Smoke.java                        @Smoke: one key test per feature
            │   ├── Regression.java                   @Regression: the front desk's endpoints
            │   └── Concurrency.java                  @Concurrency: simultaneous requests
            ├── Stay.java                         A check-in and check-out pair
            ├── StayTest.java                     Unit tests for Stay
            ├── TestDates.java                    Dates relative to today in the lodge's time zone
            ├── TestData.java                     New idempotency keys and unique names
            └── Concurrently.java                 Runs requests on several threads at the same moment
```

### How a test is written

Setup goes through the fixtures in one line. The request being tested is always written out in
full with REST Assured:

```java
@Test
@DisplayName("booking an unknown cabin → 404 naming the cabin")
void bookingUnknownCabin() {
    long unknownCabinId = fixtures.givenUnknownCabinId();

    given()
        .spec(LODGE_API)
        .header(IDEMPOTENCY_KEY_HEADER, newIdempotencyKey())
        .body(aGuestBooking().build())
    .when()
        .post(CABIN_BOOKINGS, unknownCabinId)
    .then()
        .spec(apiError(404))
        .body("message", containsString(String.valueOf(unknownCabinId)))
        .body("fields", anEmptyMap());
}
```

`LODGE_API` carries the base URL, JSON headers, exact number handling and date format, so no
test repeats them. Anything a test creates through `fixtures` is removed after it.

## What is tested

Everything about *what* the suite checks is in the
[test strategy](docs/TEST-STRATEGY.md):

- the endpoints and methods in scope, and the tests that prove retry safety and overlap rejection
  ([section 3](docs/TEST-STRATEGY.md#3-the-two-guarantees-and-the-tests-that-prove-them));
- what each test class covers ([section 7](docs/TEST-STRATEGY.md#7-what-is-covered)) and the
  boundaries tested from both sides ([section 8](docs/TEST-STRATEGY.md#8-boundaries-tested-from-both-sides));
- evidence that the tests can fail and that reruns are safe
  ([section 9](docs/TEST-STRATEGY.md#9-evidence-that-the-tests-work));
- what is not covered, and observations about the API
  ([sections 11 and 12](docs/TEST-STRATEGY.md#11-what-is-not-covered-and-risks)).
