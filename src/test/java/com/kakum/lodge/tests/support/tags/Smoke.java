package com.kakum.lodge.tests.support.tags;

import org.junit.jupiter.api.Tag;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * One representative test per feature: a quick check that the API basically works.
 * Run only these with {@code mvn test -Dgroups=smoke}.
 */
@Target({ElementType.TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
@Tag(Smoke.TAG)
public @interface Smoke {

    String TAG = "smoke";
}
