package com.kakum.lodge.tests.support;

import java.util.UUID;

/** Values that must be unique on every run, so reruns against the same server never collide. */
public final class TestData {

    private static final int NAME_SUFFIX_LENGTH = 8;

    private TestData() {
    }

    /**
     * A new {@code Idempotency-Key}. A UUID matches the API's key format (8 to 64 letters,
     * digits or '-') and is never reused, because the API remembers keys for 24 hours.
     */
    public static String newIdempotencyKey() {
        return UUID.randomUUID().toString();
    }

    /** {@code prefix} followed by a short random suffix, e.g. "Test cabin 3f9a1c2e". */
    public static String uniqueName(String prefix) {
        return prefix + " " + UUID.randomUUID().toString().substring(0, NAME_SUFFIX_LENGTH);
    }
}
