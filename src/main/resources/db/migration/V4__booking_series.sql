-- Groups the occurrences of a recurring booking. NULL for one-off bookings.
-- Nullable, so existing rows need no backfill and the ALTER is a cheap metadata change.

ALTER TABLE booking ADD COLUMN series_id UUID;

-- Look up / cancel all occurrences of a series.
CREATE INDEX ix_booking_series_id ON booking (series_id);
