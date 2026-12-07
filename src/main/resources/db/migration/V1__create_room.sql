CREATE TABLE room (
    id       BIGSERIAL    PRIMARY KEY,
    name     VARCHAR(100) NOT NULL,
    capacity INTEGER      NOT NULL,
    floor    INTEGER,
    active   BOOLEAN      NOT NULL DEFAULT TRUE,

    CONSTRAINT uq_room_name        UNIQUE (name),
    CONSTRAINT ck_room_capacity_gt0 CHECK (capacity > 0)
);

CREATE TABLE room_equipment (
    room_id   BIGINT       NOT NULL,
    equipment VARCHAR(100) NOT NULL,

    CONSTRAINT pk_room_equipment      PRIMARY KEY (room_id, equipment),
    CONSTRAINT fk_room_equipment_room FOREIGN KEY (room_id) REFERENCES room (id) ON DELETE CASCADE
);
