package com.kakum.lodge.tests.config;

import org.junit.jupiter.api.extension.BeforeAllCallback;
import org.junit.jupiter.api.extension.ExtensionContext;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Writes {@code environment.properties} into the Allure results, so the report's overview shows
 * which API was tested and with which settings.
 *
 * <p>Written once per run, like {@link ApiAvailableExtension}'s check.
 */
public final class AllureEnvironmentExtension implements BeforeAllCallback {

    private static final String RESULTS_DIRECTORY_PROPERTY = "allure.results.directory";
    private static final ExtensionContext.Namespace NAMESPACE =
            ExtensionContext.Namespace.create(AllureEnvironmentExtension.class);

    @Override
    public void beforeAll(ExtensionContext context) {
        context.getRoot().getStore(NAMESPACE)
                .getOrComputeIfAbsent(Path.class, key -> writeEnvironment(), Path.class);
    }

    private static Path writeEnvironment() {
        Path directory = Path.of(System.getProperty(RESULTS_DIRECTORY_PROPERTY, "target/allure-results"));
        Path file = directory.resolve("environment.properties");

        Properties environment = new Properties();
        environment.setProperty("API base URL", ApiConfig.baseUrl());
        environment.setProperty("Lodge time zone", ApiConfig.lodgeTimeZone().getId());
        environment.setProperty("Java", System.getProperty("java.version"));

        try {
            Files.createDirectories(directory);
            try (Writer writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
                environment.store(writer, "Shown on the Allure report's overview");
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Could not write " + file, e);
        }
        return file;
    }
}
