package com.sacumen.roombook.booking.entity;

/** Stored as its name (VARCHAR) in booking.status. Only CONFIRMED bookings block a slot. */
public enum BookingStatus {
    CONFIRMED,
    CANCELLED
}
