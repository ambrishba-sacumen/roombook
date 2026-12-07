-- Database-level guarantee that a room never has two overlapping CONFIRMED bookings.
-- Backstop for the service-level check + room row lock in BookingService.create.
--
-- tsrange(start, end, '[)') is half-open, so back-to-back bookings (10:00-11:00, 11:00-12:00) do not overlap.
-- Only CONFIRMED rows take part: cancelled bookings never block a slot.
-- btree_gist lets the GiST index compare room_id with "=" alongside the range "&&" (overlaps) operator.

CREATE EXTENSION IF NOT EXISTS btree_gist;

ALTER TABLE booking
    ADD CONSTRAINT booking_no_overlap
    EXCLUDE USING gist (
        room_id WITH =,
        tsrange(start_time, end_time, '[)') WITH &&
    )
    WHERE (status = 'CONFIRMED');
