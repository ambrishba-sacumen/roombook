package com.sacumen.roombook.room.service;

import com.sacumen.roombook.booking.service.BookingRules;
import java.time.LocalDateTime;
import java.util.List;
import com.sacumen.roombook.room.dto.CreateRoomRequest;
import com.sacumen.roombook.room.dto.RoomResponse;
import com.sacumen.roombook.room.dto.UpdateRoomRequest;
import com.sacumen.roombook.room.entity.Room;
import com.sacumen.roombook.room.repository.RoomRepository;
import com.sacumen.roombook.common.error.BookingConflictException;
import com.sacumen.roombook.common.error.ResourceNotFoundException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RoomService {

    private final RoomRepository rooms;
    private final BookingRules bookingRules;

    public RoomService(RoomRepository rooms, BookingRules bookingRules) {
        this.rooms = rooms;
        this.bookingRules = bookingRules;
    }

    /**
     * Active rooms with at least {@code capacity} seats that are free for [start, end), smallest first.
     * The interval must itself be bookable (same rules as creating a booking), otherwise 400.
     */
    @Transactional(readOnly = true)
    public List<RoomResponse> findAvailable(LocalDateTime start, LocalDateTime end, int capacity) {
        bookingRules.validate(start, end);
        return rooms.findAvailable(start, end, capacity).stream()
                .map(RoomResponse::from)
                .toList();
    }

    @Transactional
    public RoomResponse create(CreateRoomRequest request) {
        if (rooms.existsByName(request.name())) {
            throw duplicateName(request.name());
        }
        Room room = new Room(request.name(), request.capacity(), request.floor(), request.equipment());
        return RoomResponse.from(rooms.save(room));
    }

    @Transactional(readOnly = true)
    public Page<RoomResponse> list(Pageable pageable) {
        return rooms.findAll(pageable).map(RoomResponse::from);
    }

    @Transactional(readOnly = true)
    public RoomResponse get(Long id) {
        return RoomResponse.from(find(id));
    }

    @Transactional
    public RoomResponse update(Long id, UpdateRoomRequest request) {
        Room room = find(id);
        if (rooms.existsByNameAndIdNot(request.name(), id)) {
            throw duplicateName(request.name());
        }
        room.setName(request.name());
        room.setCapacity(request.capacity());
        room.setFloor(request.floor());
        room.replaceEquipment(request.equipment());
        return RoomResponse.from(room);
    }

    /** Soft delete. Calling it on an already inactive room is a no-op. */
    @Transactional
    public RoomResponse deactivate(Long id) {
        Room room = find(id);
        room.deactivate();
        return RoomResponse.from(room);
    }

    private Room find(Long id) {
        return rooms.findById(id).orElseThrow(() -> new ResourceNotFoundException("Room " + id + " not found"));
    }

    private static BookingConflictException duplicateName(String name) {
        return new BookingConflictException("A room named '" + name + "' already exists");
    }
}
