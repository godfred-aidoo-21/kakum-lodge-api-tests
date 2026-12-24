package com.kakum.lodge.tests.support.request;

import com.kakum.lodge.tests.support.Stay;

/**
 * Builds booking request bodies, valid by default, so each test only states what it is about.
 *
 * <pre>{@code
 * aGuestBooking().stay(Stay.startingIn(30, 3)).guests(2).build();
 * aGuestBooking().without(BookingRequestBuilder.PHONE).build();       // a missing field
 * aFrontDeskBooking(cabinId).with(BookingRequestBuilder.GUESTS, "two").build(); // a wrong type
 * }</pre>
 */
public final class BookingRequestBuilder extends RequestBody<BookingRequestBuilder> {

    public static final String CABIN_ID = "cabinId";
    public static final String CHECK_IN = "checkIn";
    public static final String CHECK_OUT = "checkOut";
    public static final String GUESTS = "guests";
    public static final String GUEST_NAME = "guestName";
    public static final String PHONE = "phone";

    /** Far enough ahead that "today" changing during a run cannot make the stay invalid. */
    public static final int DEFAULT_DAYS_AHEAD = 30;
    public static final int DEFAULT_NIGHTS = 3;
    public static final int DEFAULT_GUESTS = 2;
    public static final String DEFAULT_GUEST_NAME = "Ama Mensah";
    public static final String DEFAULT_PHONE = "0244000111";

    private BookingRequestBuilder() {
        stay(Stay.startingIn(DEFAULT_DAYS_AHEAD, DEFAULT_NIGHTS));
        guests(DEFAULT_GUESTS);
        guestName(DEFAULT_GUEST_NAME);
        phone(DEFAULT_PHONE);
    }

    /** A body for {@code POST /api/cabins/{cabinId}/bookings}; the cabin comes from the URL. */
    public static BookingRequestBuilder aGuestBooking() {
        return new BookingRequestBuilder();
    }

    /** A body for the front desk's {@code POST /api/bookings}, which takes the cabin in the body. */
    public static BookingRequestBuilder aFrontDeskBooking(long cabinId) {
        return new BookingRequestBuilder().with(CABIN_ID, cabinId);
    }

    public BookingRequestBuilder stay(Stay stay) {
        return with(CHECK_IN, stay.checkIn()).with(CHECK_OUT, stay.checkOut());
    }

    public BookingRequestBuilder guests(int guests) {
        return with(GUESTS, guests);
    }

    public BookingRequestBuilder guestName(String guestName) {
        return with(GUEST_NAME, guestName);
    }

    public BookingRequestBuilder phone(String phone) {
        return with(PHONE, phone);
    }

    @Override
    protected BookingRequestBuilder self() {
        return this;
    }
}
