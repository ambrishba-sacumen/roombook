package com.sacumen.roombook.common.error;

/** A booking breaks a business rule (duration, business hours, in the past...). Mapped to HTTP 400. */
public class BookingRuleViolationException extends RuntimeException {

    public BookingRuleViolationException(String message) {
        super(message);
    }
}
