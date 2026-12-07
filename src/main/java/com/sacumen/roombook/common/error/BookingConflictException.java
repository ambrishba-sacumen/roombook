package com.sacumen.roombook.common.error;

/** The request clashes with the current state (duplicate, overlap, inactive room...). Mapped to HTTP 409. */
public class BookingConflictException extends RuntimeException {

    public BookingConflictException(String message) {
        super(message);
    }
}
