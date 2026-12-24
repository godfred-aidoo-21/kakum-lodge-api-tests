# API test strategy: Kakum Lodge booking API

What is tested, with which tools, and which tests prove the two guarantees the front desk depends
on: **a retried booking never creates a duplicate**, and **an overlapping booking is always
refused**. Also what is covered in detail, the evidence that the tests work, and what is not
covered.

For how to run the suite, see the [README](../README.md).

- [1. Goal](#1-goal)
- [2. Endpoints and methods in scope](#2-endpoints-and-methods-in-scope)
- [3. The two guarantees, and the tests that prove them](#3-the-two-guarantees-and-the-tests-that-prove-them)
- [4. How responses are checked](#4-how-responses-are-checked)
- [5. Tools](#5-tools)
- [6. Test design](#6-test-design)
- [7. What is covered](#7-what-is-covered)
- [8. Boundaries tested from both sides](#8-boundaries-tested-from-both-sides)
- [9. Evidence that the tests work](#9-evidence-that-the-tests-work)
- [10. Where and when it runs](#10-where-and-when-it-runs)
- [11. What is not covered, and risks](#11-what-is-not-covered-and-risks)
- [12. Observations about the API](#12-observations-about-the-api)

## 1. Goal

Prove automatically, before every release, that the booking API behaves as its contract
(`docs/openapi.yaml` in the API repository) promises, and keeps doing so as it changes. The
suite must fail loudly the moment a booking can be duplicated, an overlap slips through, or an
existing endpoint stops honouring its contract.

The API is tested as a **black box**: over real HTTP, against a running instance, exactly as a
guest's app or the front desk uses it. Its source code is never changed to make a test pass. This
complements the API's own tests rather than repeating them:

| | API repository's tests | This suite |
| --- | --- | --- |
| How requests are sent | MockMvc, inside the application | REST Assured, over real HTTP to the running server |
| Dependencies | Mocked (Mockito) in unit tests | Real |
| "Today" | Fixed at 2027-01-01 | The real date, in the lodge's time zone |
| Can see | Code, services and stored data | Only the HTTP contract |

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
invalid input (`400`, with the field or parameter named, including a non-numeric id), an unknown
cabin or booking (`404`), an overlapping date range (`409`) and a reused idempotency key (`422`).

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

- **Status code, `Content-Type` and schema in one line.** `.spec(created(guestBooking()))`,
  `.spec(ok(frontDeskBookingList()))` or `.spec(apiError(409))` checks the status code, the JSON
  `Content-Type` header and the body against its schema. `noContent()` checks a `204` has an
  empty body.
- **The body against the contract:** each schema (`src/test/resources/schemas`) is derived from
  the OpenAPI spec. Every field the contract promises must be present with the right type and
  format. The spec itself marks no response field as required, so the schemas add that.
- **New fields are allowed.** Seasonal pricing will add fields to responses, and a test about
  bookings must not fail because of one. The schemas therefore never reject unknown fields, and
  no test compares a whole raw payload to a fixed text. `SchemasTest` proves both halves: a
  response with extra fields passes, one missing a promised field fails.
- **Relevant headers:** `Location` on every `201`, `Idempotent-Replayed` on replays,
  `Cache-Control: no-store` on availability.
- **Values and side effects:** expected values are worked out from the inputs (for example
  `rate × nights`), money is compared exactly as `BigDecimal`, never `double`, and changes are
  confirmed by reading the data back. "No duplicate", for example, is proven by listing the
  cabin's bookings and finding exactly one.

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

## 6. Test design

- **Every request under test is written out in the test** as `given() ... when() ... then()`.
  Only setup (creating the cabin a test needs) goes through the `LodgeFixtures` helper.
- **Every test creates its own data** in a new cabin and removes it afterwards. No test relies on
  the lodge's seed data, on another test, or on running in a particular order, and the lodge's own
  cabins and bookings are never changed. The suite can be rerun against the same server.
- **No hard-coded dates or keys.** Dates are relative to today in the lodge's time zone
  (`api.lodgeTimeZone`), so the suite does not start failing as the calendar moves on. Every
  booking attempt uses a new UUID key unless a test repeats one on purpose.
- **Boundaries are tested from both sides**, for example 90 nights accepted and 91 refused.
- **Each test class was made to fail on purpose,** to show it catches the problem it is about.

## 7. What is covered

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

**154 tests in all:** 144 against the API, 10 unit tests of the suite's own helpers. Tags for
running part of the suite: `smoke` (9 tests, one per feature), `regression` (49) and
`concurrency` (2).

## 8. Boundaries tested from both sides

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

## 9. Evidence that the tests work

### They can fail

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
| `FrontDeskBookingRegressionTest` | Expected 2 bookings in a per-cabin list; expected `phone` not to be named; expected a rejected `PUT` to have changed the guests | Those tests failed |
| `SchemasTest` | Put back an earlier schema that rejected unknown fields | `newFieldsAreAllowed` failed |

The pipeline was also shown to fail correctly: with one retry-safety expectation broken,
`mvn verify` ended in `BUILD FAILURE`, and the Allure report was still generated, showing
138 passed and 1 failed with its message.

### Reruns are safe

The whole suite (`mvn verify`, including the Allure report) was run twice in a row against the
same running server, with no restart:

| | Run 1 | Run 2 |
| --- | --- | --- |
| Result | 154 passed | 154 passed |
| Time | 40 s | 43 s |
| Server afterwards | 3 cabins, 2 bookings (as before) | 3 cabins, 2 bookings (as before) |

It also passes against a freshly started API: every pipeline run builds and starts a new API from
the API repository and runs the suite in Docker. The concurrency tests passed on three local runs
in a row.

## 10. Where and when it runs

| Where | Command | Report |
| --- | --- | --- |
| Locally | `mvn verify` (API running) | `target/allure-report/index.html` |
| Docker | `docker run ... kakum-lodge-api-tests` | `results/allure-report/index.html` |
| Pipeline | Every push and pull request, nightly at 02:00 UTC, and on demand | `allure-report` artifact, plus a pass/fail summary on the run page |

In the pipeline, a fresh API is built from the API repository's `main` branch and started for each
run, so the suite always tests the latest API code.

## 11. What is not covered, and risks

| Not covered or at risk | Why, and how it is handled |
| --- | --- |
| Idempotency-key expiry | The API forgets keys after 24 hours (`lodge.idempotency-key-ttl`). A black-box suite cannot move the server's clock, and waiting a day is not practical. The API's own `IdempotencyRepositoryTest` covers it. |
| Restarts and several servers | The API keeps data and locks in memory, so a booking does not survive a restart and the locks protect only one instance. The suite tests a single instance, as deployed today. |
| Why the concurrency tests pass | They prove the API behaves correctly under simultaneous requests. Proving its locks are the reason would mean removing them, which means changing the API's code. The API's own README records that check. |
| Load and speed | 10 simultaneous requests are enough to expose a race, but this is not a load test, and response times are not asserted. |
| Exact currency | The currency is configurable (`lodge.currency`), so the suite checks for a three-letter code rather than a particular currency. |
| A changed stay at the front desk | The agreed price is shown to be kept when only the guests change; what happens to it when the dates or cabin change is not tested. |
| Security | The API has no authentication, so there is nothing to test. |
| Parallel test execution | Tests are independent and the helpers are thread-safe, but the suite runs one test at a time. |
| Maven Central rate limits in CI | Dependencies and image layers are cached, and download steps are retried. |

## 12. Observations about the API

Things the suite pins down that the team may want to know about. None of them is a test failure.

- **The front desk can still double-book.** `POST` and `PUT /api/bookings` were deliberately left
  unchanged, so they have no overlap check. The guest endpoint refuses to clash with front-desk
  bookings, but not the other way round. `FrontDeskBookingRegressionTest` pins the current
  behaviour, so changing it later will need that test updated on purpose.
- **Cleanup leaves history behind, by design.** Cancelling a test booking records a `CANCELLED`
  event, and history is append-only, so the events of test bookings stay on the server until it
  restarts.
- **"Check-in today" could fail at midnight.** If a run happens exactly as the date changes in
  Africa/Accra, "today" can differ between building the request and the server checking it. This
  is very unlikely, so it is noted rather than worked around.
