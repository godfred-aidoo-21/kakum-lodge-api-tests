package com.kakum.lodge.tests.support.tags;

import org.junit.jupiter.api.Tag;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Tests that send many simultaneous requests. Slower than the rest; leave them out with
 * {@code mvn test -DexcludedGroups=concurrency}.
 */
@Target({ElementType.TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
@Tag(Concurrency.TAG)
public @interface Concurrency {

    String TAG = "concurrency";
}
