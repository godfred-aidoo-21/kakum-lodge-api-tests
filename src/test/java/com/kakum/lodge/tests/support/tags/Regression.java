package com.kakum.lodge.tests.support.tags;

import org.junit.jupiter.api.Tag;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Tests that the front desk's existing endpoints still behave as before the booking feature.
 * Run only these with {@code mvn test -Dgroups=regression}.
 */
@Target({ElementType.TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
@Tag(Regression.TAG)
public @interface Regression {

    String TAG = "regression";
}
