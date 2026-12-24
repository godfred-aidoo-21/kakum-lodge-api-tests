# Kakum Lodge API: Black-Box Tests

A REST Assured test suite that checks the Kakum Lodge cabins API from the outside, over real
HTTP, the way a guest's app or the front desk would use it.

It tests the API in
[spring-web-c-kakum-lodge](https://github.com/godfred-aidoo-21/-spring-web-c-kakum-lodge): the
existing front-desk endpoints, and the guest booking feature (retry-safe booking with an
`Idempotency-Key`, `409` on overlapping dates, booking history and availability).

This suite only talks to the API through its public endpoints. It has no access to the API's
code or data store, so every check is made through HTTP requests and responses.

## Prerequisites

- JDK 21
- Maven 3.9 or later
- The API running and reachable (by default on `http://localhost:8080`)

## Running the tests

1. Start the API, in the API repository:

   ```bash
   mvn spring-boot:run
   ```

2. Run the suite, in this repository:

   ```bash
   mvn test
   ```

To test an API running somewhere else, pass its base URL:

```bash
mvn test -Dapi.baseUrl=http://localhost:9090
```

### Running part of the suite

| Command | Runs |
| --- | --- |
| `mvn test -Dgroups=smoke` | One key test per feature: a quick check that the API basically works |
| `mvn test -Dgroups=regression` | Only the front desk's existing cabin and booking endpoints |
| `mvn test -Dgroups=concurrency` | Only the simultaneous-request tests |
| `mvn test -DexcludedGroups=concurrency` | Everything except the slower simultaneous-request tests |
| `mvn test -Dtest=IdempotencyTest` | One test class |

The API keeps its data in memory. The tests create their own cabins and bookings with dates
relative to today, so they can be run repeatedly against the same running server without a
restart.

## Test notes

See [TESTING.md](TESTING.md) for what is covered, how, and what is not.
