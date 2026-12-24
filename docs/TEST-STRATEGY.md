# API test strategy: Kakum Lodge booking API

What is tested, with which tools, and which tests prove the two guarantees the front desk depends
on: **a retried booking never creates a duplicate**, and **an overlapping booking is always
refused**.

## 1. Goal

Prove automatically, before every release, that the booking API behaves as its contract
(`docs/openapi.yaml` in the API repository) promises, and keeps doing so as it changes. The
suite must fail loudly the moment a booking can be duplicated, an overlap slips through, or an
existing endpoint stops honouring its contract.

The API is tested as a **black box**: over real HTTP, against a running instance, exactly as a
guest's app or the front desk uses it. Its source code is never changed to make a test pass.

## 2. Endpoints and methods in scope

All 13 operations in the API's OpenAPI spec, with every method (GET, POST, PUT, DELETE):

| Method | Endpoint | Purpose | Tested in |
| --- | --- | --- | --- |
| `POST` | `/api/cabins/{cabinId}/bookings` | Book a cabin (retry-safe, conflict-checked) | `CabinBookingCreateTest`, `CabinBookingValidationTest`, `CabinBookingNotFoundTest`, `CabinBookingConflictTest`, `IdempotencyTest`, `ConcurrencyOverHttpTest` |
| `GET` | `/api/cabins/{cabinId}/availability` | Booked dates and a price quote | `AvailabilityTest`, `CabinBookingNotFoundTest` |
| `GET` | `/api/bookings/{id}/history` | Every change to a booking | `BookingHistoryTest` |
| `GET` | `/api/cabins` | List cabins | `FrontDeskCabinRegressionTest` |
| `GET` | `/api/cabins/{id}` | Fetch a cabin | `FrontDeskCabinRegressionTest` |
| `POST` | `/api/cabins` | Add a cabin | `FrontDeskCabinRegressionTest` |
| `PUT` | `/api/cabins/{id}` | Change a cabin | `FrontDeskCabinRegressionTest` |
| `DELETE` | `/api/cabins/{id}` | Remove a cabin | `FrontDeskCabinRegressionTest` |
| `GET` | `/api/bookings` (optional `?cabinId=`) | List bookings | `FrontDeskBookingRegressionTest`; also used to prove "exactly one booking" |
| `GET` | `/api/bookings/{id}` | Fetch a booking | `FrontDeskBookingRegressionTest`, `CabinBookingCreateTest` |
| `POST` | `/api/bookings` | Front desk makes a booking | `FrontDeskBookingRegressionTest`, `CabinBookingConflictTest` |
| `PUT` | `/api/bookings/{id}` | Front desk changes a booking | `FrontDeskBookingRegressionTest`, `BookingHistoryTest` |
| `DELETE` | `/api/bookings/{id}` | Cancel a booking | `FrontDeskBookingRegressionTest`, `BookingHistoryTest`, `CabinBookingConflictTest` |

For every endpoint, the suite covers the happy path and each error path the contract defines:
invalid input (`400`, with the field named), an unknown cabin or booking (`404`), an overlapping
date range (`409`) and a reused idempotency key (`422`).

**Out of scope:** Swagger UI and `/v3/api-docs` (documentation, not behaviour); performance and
load; authentication (the API has none).

## 3. The two guarantees, and the tests that prove them

### Retry safety: a repeated create never makes a duplicate

The **primary proof** is
`IdempotencyTest › the same request sent again with the same key › returns the original booking, marked as a replay, and only one booking exists`
(`IdempotencyTest$SameRequestRepeated.replayReturnsOriginalBooking`).

It sends the same booking twice with the same `Idempotency-Key` and asserts that:

1. the first response is `201` with no `Idempotent-Replayed` header;
2. the retry is `201` with `Idempotent-Replayed: true`, the **same** `Location`, and a body
   **identical** to the first, not a `409` for the guest's own booking;
3. listing the cabin's bookings (`GET /api/bookings?cabinId=`) returns **exactly one** booking,
   the original. This is the black-box proof that nothing was duplicated.

Supporting tests:

| Test | What it adds |
| --- | --- |
| `ConcurrencyOverHttpTest.sameKeyAtOnceCreatesOneBooking` | 10 identical requests fired **at the same moment**: one booking, nine replays. Covers the real "slow request retried" race. |
| `IdempotencyTest$SameRequestRepeated.manyRetriesCreateOneBooking` | 5 retries in a row still leave one booking |
| `IdempotencyTest$FormattingDifferences.sameDataDifferentFormattingIsAReplay` | A retry with fields reordered or extra spaces is still recognised |
| `IdempotencyTest$SameKeyDifferentRequest.isRejectedAndCreatesNothing` | The same key with different content gets `422` and creates nothing |
| `IdempotencyTest$RetryAfterFailure` | A retry after a `409` or `400` is judged afresh, because failures are not remembered |

### Overlap rejection: a cabin is never double-booked

The **primary proof** is
`CabinBookingConflictTest › against another guest booking › a stay {overlap} → 409`
(`CabinBookingConflictTest$AgainstGuestBooking.overlappingStayIsRefused`), run for **seven** ways
two stays can overlap: the same dates, a day earlier, a day later, covering it, inside it, and
sharing only its first or its last night.

Each asserts `409` with the `ApiError` shape and a message naming the clashing dates.

Supporting tests:

| Test | What it adds |
| --- | --- |
| `CabinBookingConflictTest$AgainstGuestBooking.refusedBookingCreatesNothing` | After the `409`, the cabin still has only its original booking |
| `CabinBookingConflictTest$AgainstFrontDeskBooking.overlapWithFrontDeskBookingIsRefused` | A guest booking that clashes with a **front-desk** booking is refused too |
| `ConcurrencyOverHttpTest.differentKeysAtOnceCreateOneBooking` | 10 guests booking the same dates **at the same moment**: exactly one `201`, nine `409`s, one booking |
| `CabinBookingConflictTest$NoOverlap` | The edges that must be **accepted**: checking in on another stay's check-out day and vice versa, and another cabin |

All of these are tagged `@Severity(CRITICAL)` in the Allure report, so a failure stands out.

## 4. How responses are checked

Every assertion goes beyond the status code:

- **Status code** and **`Content-Type: application/json`** on every response.
- **The body against the contract:** each response is validated against a JSON schema derived
  from the OpenAPI spec (`src/test/resources/schemas`). Every field the contract promises must be
  present with the right type and format.
- **New fields are allowed.** Seasonal pricing will add fields to responses, and a test about
  bookings must not fail because of one. The schemas therefore never reject unknown fields, and
  no test compares a whole raw payload to a fixed text. `SchemasTest` proves both halves: a
  response with extra fields passes, one missing a promised field fails.
- **Relevant headers:** `Location` on every `201`, `Idempotent-Replayed` on replays,
  `Cache-Control: no-store` on availability.
- **Values and side effects:** expected values are worked out from the inputs (for example
  `rate × nights`), money is compared exactly as `BigDecimal`, and changes are confirmed by reading
  the data back.

## 5. Tools

| Tool | Version | Used for | Why |
| --- | --- | --- | --- |
| Java + Maven | 21, 3.9+ | Build and run | The same stack as the API, so the team already knows it |
| REST Assured | 6.3.0 | HTTP requests and assertions | Readable `given / when / then` tests in Java; the suite the pipeline runs |
| JUnit 5 | 5.13.4 | Test runner | Nested and parameterised tests, tags, extensions |
| JSON Schema Validator | 6.3.0 | Contract checks | Validates bodies against schemas derived from the OpenAPI spec |
| Allure | 3.2.0 (report 2.46.2) | Report | Pass/fail per test with every request and response attached |
| Postman + Newman | collection v2.1, Newman 6 | Exploration and sanity checks | Quick manual look at each endpoint; not the pipeline suite |
| Docker | `maven:3.10.3-eclipse-temurin-21` | Packaging | The suite runs identically on any machine and in CI |
| GitHub Actions | | Pipeline | Runs on every push, nightly and on demand; fails the build on any failure |

All dependency and plugin versions are pinned in `pom.xml`; all actions are pinned to exact
versions in the workflow.

## 6. Test design principles

- **Every test creates its own data** (a new cabin) and removes it afterwards, so tests are
  independent, can run in any order, and can be rerun against the same server.
- **No hard-coded dates or keys:** dates are relative to today in the lodge's time zone, and every
  booking attempt uses a new UUID key unless a test repeats one on purpose.
- **Boundaries tested from both sides,** for example 90 nights accepted and 91 refused.
- **Each test was made to fail on purpose once,** to show it can catch the problem it is about.

## 7. Where and when it runs

| Where | Command | Report |
| --- | --- | --- |
| Locally | `mvn verify` (API running) | `target/allure-report/index.html` |
| Docker | `docker run ... kakum-lodge-api-tests` | `results/allure-report/index.html` |
| Pipeline | Every push and pull request, nightly at 02:00 UTC, on demand, and when the API repository signals a change | `allure-report` artifact, plus a pass/fail summary on the run page |

In the pipeline, a fresh API is built from the API repository's `main` branch and started for each
run, so the suite always tests the latest API code.

## 8. Risks and limits

| Risk | How it is handled |
| --- | --- |
| Maven Central rate-limits CI downloads | Dependencies and image layers are cached; download steps are retried |
| A run at exactly midnight in Africa/Accra | "Check-in today" could see two different days; very unlikely, noted rather than worked around |
| Idempotency keys expire after 24 hours | Cannot be tested from outside without waiting a day; covered by the API's own unit tests |
| Data is in memory and locks protect one instance | The suite tests a single instance, as deployed today |
| The front desk can still double-book | `POST`/`PUT /api/bookings` were deliberately left unchanged without an overlap check; the regression tests pin this so any change is deliberate |

The full list of what is and is not covered is in the README's
[test notes](../README.md#test-notes).
