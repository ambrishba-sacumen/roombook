package com.sacumen.roombook.room.dto;

import com.sacumen.roombook.room.entity.Room;
import java.util.Set;
import java.util.TreeSet;

/** Room as returned by the API. Equipment is sorted so responses are stable. */
public record RoomResponse(
        Long id,
        String name,
        int capacity,
        Integer floor,
        Set<String> equipment,
        boolean active) {

    public static RoomResponse from(Room room) {
        return new RoomResponse(
                room.getId(),
                room.getName(),
                room.getCapacity(),
                room.getFloor(),
                new TreeSet<>(room.getEquipment()),
                room.isActive());
    }
}
