package com.kakum.lodge.tests.support;

import com.kakum.lodge.tests.config.ApiConfig;

import java.time.LocalDate;

/**
 * Dates relative to "today" as the API sees it, that is, in the lodge's time zone.
 *
 * <p>Tests never hard-code dates: the API runs on the real clock, so a fixed date would start
 * failing on its own once it is in the past.
 */
public final class TestDates {

    private TestDates() {
    }

    /** Today in the lodge's time zone, the earliest date the API accepts for a check-in. */
    public static LocalDate today() {
        return LocalDate.now(ApiConfig.lodgeTimeZone());
    }

    /** The date {@code days} after today; a negative value gives a date in the past. */
    public static LocalDate daysFromToday(int days) {
        return today().plusDays(days);
    }
}
