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
the tools, and exactly which tests prove that a retried booking is never duplicated and that an
overlapping booking is refused.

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
- [Test notes](#test-notes)
  - [Approach](#approach)
  - [What is covered](#what-is-covered)
  - [Boundaries tested from both sides](#boundaries-tested-from-both-sides)
  - [Evidence that the tests can fail](#evidence-that-the-tests-can-fail)
  - [Evidence that reruns are safe](#evidence-that-reruns-are-safe)
  - [What is not covered](#what-is-not-covered)
  - [Observations about the API](#observations-about-the-api)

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
| `repository_dispatch` of type `api-changed` | The API repository can start a run after each of its own pushes |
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
├── README.md                                 This file: how to run the suite, and the test notes
├── docs/TEST-STRATEGY.md                     The API test strategy note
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

## Test notes

What this suite checks, how, and what it does not.

### Approach

This is a **black-box** suite. It sees only what a real client sees: URLs, status codes, headers
and JSON. It complements the API's own tests rather than repeating them:

| | API repo's tests | This suite |
| --- | --- | --- |
| How requests are sent | MockMvc, inside the application | REST Assured, over real HTTP to the running server |
| Dependencies | Mocked (Mockito) in unit tests | Real |
| "Today" | Fixed at 2027-01-01 | The real date, in the lodge's time zone |
| Can see | Code, services and stored data | Only the HTTP contract |

**Practices the suite follows**

- **Every request under test is written out in the test** as `given() ... when() ... then()`.
  Only setup (creating the cabin a test needs) goes through the `LodgeFixtures` helper.
- **Every test creates its own data** in a new cabin and removes it afterwards. No test relies on
  the lodge's seed data, on another test, or on running in a particular order. The lodge's own
  cabins and bookings are never changed.
- **Dates are relative to today** in the lodge's time zone (`api.lodgeTimeZone`), never hard-coded,
  so the suite does not start failing as the calendar moves on.
- **Every idempotency key is a new UUID**, so a rerun never replays an earlier run's booking.
- **Every response is checked against its contract, not just its status code.** One line,
  such as `.spec(created(guestBooking()))`, `.spec(ok(frontDeskBookingList()))` or
  `.spec(apiError(409))`, checks the status code, the JSON `Content-Type` header and the body
  against its schema. `noContent()` checks a `204` has an empty body. Tests then add their own
  checks on the values and on headers such as `Location`, `Idempotent-Replayed` and
  `Cache-Control`.
- **Side effects are checked, not only responses.** For example, "no duplicate" is proven by
  listing the cabin's bookings and finding exactly one.
- **Contracts are checked with JSON schemas** derived from the API's `docs/openapi.yaml`. They
  check what the contract promises: every field the API always sends must be there (the spec
  itself marks none as required), with the right type and format. **Fields the API adds later are
  allowed**, so a new field (for example from seasonal pricing) does not fail a test that has
  nothing to do with it. `SchemasTest` proves both halves of this rule.
- **Money is compared exactly** as `BigDecimal`, never as `double`.
- **Expected values are worked out from the inputs** (for example `rate × nights`) rather than
  typed in.

### What is covered

| Class | Tests | Behaviour | Status codes |
| --- | ---: | --- | --- |
| `booking/CabinBookingCreateTest` | 5 | Booking a cabin: `Location`, body, per-night price and that the total is the sum of the nights; the booking is readable at `Location` and listed for the front desk; back-to-back stays | 201, 200 |
| `booking/CabinBookingValidationTest` | 33 | Every invalid field named in `fields` (exactly one per mistake); `Idempotency-Key` missing or malformed; bodies the API cannot read; non-numeric cabin id; a rejected request creates nothing; values at each limit accepted | 400, 201 |
| `booking/CabinBookingNotFoundTest` | 3 | Unknown cabin, for booking and availability; nothing created | 404 |
| `booking/CabinBookingConflictTest` | 13 | Seven ways two stays can overlap; clash with a front-desk booking; refused booking creates nothing; cancelled dates bookable again; touching stays and another cabin accepted | 409, 201 |
| `booking/IdempotencyTest` | 11 | Same request with the same key replays the original (same id, `Location` and body, `Idempotent-Replayed: true`), leaving exactly one booking; field order and spacing do not matter; same key with different content; retry after a 409 or 400 is judged fresh; same body with a new key is a new attempt | 201, 422, 409, 400 |
| `booking/ConcurrencyOverHttpTest` | 2 | 10 simultaneous identical requests create one booking; 10 simultaneous guests for the same dates get one 201 and nine 409s | 201, 409 |
| `booking/BookingHistoryTest` | 11 | CREATED, UPDATED and CANCELLED, oldest first, with source; snapshot per version; agreed price kept on a guests-only change; history survives cancellation; replays add no event; front-desk creates recorded; unknown and non-numeric ids | 200, 404, 400 |
| `booking/AvailabilityTest` | 17 | Free cabin with quote; quote equals the price a booking then gets; booked ranges sorted, partial overlap, touching window, cancelled booking; no guest names or phone numbers exposed; `Cache-Control: no-store`; every invalid window; a non-numeric cabin id | 200, 400 |
| `regression/FrontDeskCabinRegressionTest` | 18 | Cabin list, read, create, update, delete as before; unknown cabin; invalid cabins, including several fields at once; a rejected update changes nothing; a non-numeric id on GET, PUT and DELETE | 200, 201, 204, 400, 404 |
| `regression/FrontDeskBookingRegressionTest` | 31 | Booking list (all and per cabin), read, create, update, cancel as before; still no key needed, no overlap check, past dates allowed; unknown cabin or cancelled booking; invalid bookings on POST and PUT, a rejected update changing nothing; a non-numeric id on GET, PUT and DELETE and in `?cabinId=` | 200, 201, 204, 400, 404 |
| `support/StayTest` | 6 | The suite's own date arithmetic (unit tests, no API) | |
| `support/api/SchemasTest` | 4 | The contract schemas accept new fields at any level, but reject a missing field or a wrong type or format (unit tests, no API) | |

Tags: `smoke` (9 tests, one per feature), `regression` (49), `concurrency` (2). See
[Running part of the suite](#running-part-of-the-suite).

### Boundaries tested from both sides

| Rule | Accepted | Rejected |
| --- | --- | --- |
| Check-in date | today | yesterday |
| Length of stay | 1 night; exactly 90 nights | 0 nights; check-out before check-in; 91 nights |
| Guests | 1; exactly what the cabin sleeps | 0; one more than the cabin sleeps |
| `guestName` | 100 characters | 101 characters; blank |
| `phone` | 20 characters | 21 characters; blank |
| `Idempotency-Key` | a UUID | 7 characters; 65 characters; spaces; underscore |
| Overlap | checking out on another stay's check-in day; checking in on its check-out day | sharing just one night at either end |
| Availability window | exactly 90 nights | 91 nights; `to` on or before `from` |

### Evidence that the tests can fail

A test that cannot fail proves nothing. For every test class, an expectation was broken on
purpose, the run was checked to fail on exactly the expected tests, and the change was reverted.

| Class | Deliberate change | Result |
| --- | --- | --- |
| `CabinBookingCreateTest` | Expected one night too many; expected the wrong id in `Location` | Those 2 tests failed |
| `CabinBookingValidationTest` | Expected the wrong field; sent 91 nights at the 90-night boundary | Those 2 tests failed |
| `CabinBookingNotFoundTest` | Used a real cabin instead of an unknown one | Failed: 201 instead of 404 |
| `CabinBookingConflictTest` | Made an overlapping stay only touch; skipped the cancellation | Those 2 tests failed |
| `IdempotencyTest` | Sent the retry with a **new** key, as a client without retry safety would | Failed: `Expected status code <201> but was <409>` |
| `ConcurrencyOverHttpTest` | Gave each of the 10 "retries" its own key | Failed: `Expected every item <201> but an item was <409>` |
| `BookingHistoryTest` | Expected the wrong source for the cancellation; expected 2 events after a replay | Those 2 tests failed |
| `AvailabilityTest` | Expected the ranges in the wrong order; used an overlapping window where a touching one belongs | Those 2 tests failed |
| `FrontDeskCabinRegressionTest` | Skipped the delete; expected `sleeps` not to be named | Those 2 tests failed |
| `FrontDeskBookingRegressionTest` | Expected 2 bookings in a per-cabin list; expected `phone` not to be named | Those 2 tests failed |
| `SchemasTest` | Put back the earlier schema that rejected unknown fields | `newFieldsAreAllowed` failed |

### Evidence that reruns are safe

The whole suite (`mvn verify`, including the Allure report) was run twice in a row against the
same running server, with no restart:

| | Run 1 | Run 2 |
| --- | --- | --- |
| Result | 139 passed | 139 passed |
| Time | 52 s | 50 s |
| Server afterwards | 3 cabins, 2 bookings (as before) | 3 cabins, 2 bookings (as before) |

It also passes against a freshly restarted API: in the pipeline, every run starts a new API built
from the API repository, and the suite passes there too, in Docker. The concurrency tests passed
on three local runs in a row.

### What is not covered

- **Idempotency-key expiry.** The API forgets keys after 24 hours (`lodge.idempotency-key-ttl`).
  A black-box suite cannot move the server's clock, and waiting a day is not practical. The API's
  own `IdempotencyRepositoryTest` covers expiry.
- **Restarts and several servers.** The API keeps data and locks in memory, so a booking does not
  survive a restart and the locks protect only one instance. The suite runs against a single
  instance.
- **Why the concurrency tests pass.** They prove the API behaves correctly under simultaneous
  requests. Proving that its locks are the reason would mean removing them, which means changing
  the API's code. The API's own README records that check for its service-level tests.
- **Load and speed.** 10 simultaneous requests are enough to expose a race, but this is not a load
  test, and response times are not asserted.
- **Exact currency.** The currency is configurable (`lodge.currency`), so the suite checks it is a
  three-letter code rather than a particular currency.
- **A changed stay at the front desk.** The tests show the agreed price is kept when only the
  guests change. What happens to the price when the front desk changes a booking's dates or cabin
  is not tested.
- **Security.** The API has no authentication, so there is nothing to test there.
- **Parallel test execution.** Tests are written to be independent and the helpers are
  thread-safe, but the suite runs one test at a time.

### Observations about the API

Things the suite pins down that the team may want to know about. None of them is a test failure.

- **The front desk can still double-book.** `POST` and `PUT /api/bookings` were deliberately left
  unchanged, so they have no overlap check. The guest endpoint does refuse to clash with front-desk
  bookings, but not the other way round. `FrontDeskBookingRegressionTest` pins the current
  behaviour, so changing it later will need that test updated on purpose.
- **Cleanup leaves history behind, by design.** Cancelling a test booking records a `CANCELLED`
  event, and history is append-only, so the events of test bookings stay on the server until it
  restarts.
- **"Check-in today" could fail at midnight.** If a run happens exactly as the date changes in
  Africa/Accra, "today" can differ between building the request and the server checking it. This is
  very unlikely.
