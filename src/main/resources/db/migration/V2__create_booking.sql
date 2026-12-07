CREATE TABLE booking (
    id         BIGSERIAL    PRIMARY KEY,
    room_id    BIGINT       NOT NULL,
    organiser  VARCHAR(100) NOT NULL,
    title      VARCHAR(200) NOT NULL,
    start_time TIMESTAMP    NOT NULL,
    end_time   TIMESTAMP    NOT NULL,
    status     VARCHAR(20)  NOT NULL DEFAULT 'CONFIRMED',
    created_at TIMESTAMP,

    CONSTRAINT fk_booking_room           FOREIGN KEY (room_id) REFERENCES room (id),
    CONSTRAINT ck_booking_end_after_start CHECK (end_time > start_time)
);

CREATE INDEX ix_booking_room_start ON booking (room_id, start_time);
