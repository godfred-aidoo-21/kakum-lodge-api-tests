# The Kakum Lodge API test suite, in a container.
#
# Build:  docker build -t kakum-lodge-api-tests .
# Run:    docker run --rm -e API_BASE_URL=http://host.docker.internal:8080 \
#                    -v "$PWD/results:/results" kakum-lodge-api-tests
#
# The API must already be running and reachable from the container. Results and the Allure
# report are written to /results. Extra Maven arguments are passed through, for example:
#         docker run --rm ... kakum-lodge-api-tests -Dgroups=smoke

FROM maven:3.10.3-eclipse-temurin-21

# Run as an ordinary user, not root.
RUN useradd --create-home --uid 10001 tester \
    && mkdir -p /tests /results \
    && chown tester:tester /tests /results
USER tester
WORKDIR /tests

# Dependencies and plugins first, in their own layer: rebuilt only when pom.xml changes.
COPY --chown=tester:tester pom.xml .
RUN mvn -B -q dependency:go-offline

# The tests. Compiling here makes a broken test fail the image build, not the run.
COPY --chown=tester:tester src ./src
RUN mvn -B -q test-compile

# Download the Allure report tool now, so a run does not have to.
RUN mkdir -p target/allure-results \
    && mvn -B -q allure:report -Dallure.results.directory=/tests/target/allure-results \
    && rm -rf target/allure-results target/site

ENV API_BASE_URL=http://host.docker.internal:8080

# Runs the whole suite, writes results and the Allure report to /results, and exits non-zero
# if any test failed.
ENTRYPOINT ["sh", "-c", "exec mvn -B verify -Dapi.baseUrl=\"$API_BASE_URL\" -Dresults.directory=/results \"$@\"", "--"]
