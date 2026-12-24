package com.kakum.lodge.tests.support.request;

import com.kakum.lodge.tests.support.TestData;

import java.math.BigDecimal;

/**
 * Builds {@code POST/PUT /api/cabins} bodies, valid by default.
 *
 * <p>Each cabin gets a unique name, so cabins created on different runs against the same
 * server are easy to tell apart.
 */
public final class CabinRequestBuilder extends RequestBody<CabinRequestBuilder> {

    public static final String NAME = "name";
    public static final String SLEEPS = "sleeps";
    public static final String NIGHTLY_RATE = "nightlyRate";

    public static final String NAME_PREFIX = "Test cabin";
    public static final int DEFAULT_SLEEPS = 4;
    public static final BigDecimal DEFAULT_NIGHTLY_RATE = new BigDecimal("500.00");

    private CabinRequestBuilder() {
        name(TestData.uniqueName(NAME_PREFIX));
        sleeps(DEFAULT_SLEEPS);
        nightlyRate(DEFAULT_NIGHTLY_RATE);
    }

    public static CabinRequestBuilder aCabin() {
        return new CabinRequestBuilder();
    }

    public CabinRequestBuilder name(String name) {
        return with(NAME, name);
    }

    public CabinRequestBuilder sleeps(int sleeps) {
        return with(SLEEPS, sleeps);
    }

    public CabinRequestBuilder nightlyRate(BigDecimal nightlyRate) {
        return with(NIGHTLY_RATE, nightlyRate);
    }

    @Override
    protected CabinRequestBuilder self() {
        return this;
    }
}
