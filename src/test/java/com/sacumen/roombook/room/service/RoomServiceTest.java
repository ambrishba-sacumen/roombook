package com.sacumen.roombook.room.service;

import com.sacumen.roombook.room.dto.CreateRoomRequest;
import com.sacumen.roombook.room.dto.RoomResponse;
import com.sacumen.roombook.room.dto.UpdateRoomRequest;
import com.sacumen.roombook.room.entity.Room;
import com.sacumen.roombook.room.repository.RoomRepository;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.sacumen.roombook.booking.service.BookingRules;
import com.sacumen.roombook.common.error.BookingConflictException;
import com.sacumen.roombook.common.error.BookingRuleViolationException;
import com.sacumen.roombook.common.error.ResourceNotFoundException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class RoomServiceTest {

    @Mock
    RoomRepository rooms;

    @Mock
    BookingRules bookingRules; // rule checks themselves are covered by BookingRulesTest

    @InjectMocks
    RoomService service;

    private static final LocalDateTime START = LocalDateTime.of(2030, 1, 7, 10, 0);
    private static final LocalDateTime END = START.plusHours(1);

    @Test
    void findAvailableValidatesThenMapsRoomsInRepositoryOrder() {
        when(rooms.findAvailable(START, END, 6)).thenReturn(List.of(room(2L, "K2"), room(1L, "Everest")));

        List<RoomResponse> available = service.findAvailable(START, END, 6);

        assertThat(available).extracting(RoomResponse::id, RoomResponse::name)
                .containsExactly(tuple(2L, "K2"), tuple(1L, "Everest"));
        InOrder order = inOrder(bookingRules, rooms);
        order.verify(bookingRules).validate(START, END);
        order.verify(rooms).findAvailable(START, END, 6);
    }

    @Test
    void findAvailableWithInvalidIntervalDoesNotQuery() {
        doThrow(new BookingRuleViolationException("Booking cannot start in the past"))
                .when(bookingRules).validate(START, END);

        assertThatThrownBy(() -> service.findAvailable(START, END, 1))
                .isInstanceOf(BookingRuleViolationException.class);
        verifyNoInteractions(rooms);
    }

    private static Room room(long id, String name) {
        Room room = new Room(name, 8, 3, Set.of("TV"));
        ReflectionTestUtils.setField(room, "id", id); // id is normally set by the database
        return room;
    }

    @Test
    void createSavesActiveRoom() {
        when(rooms.existsByName("Everest")).thenReturn(false);
        when(rooms.save(any(Room.class))).thenAnswer(inv -> {
            Room r = inv.getArgument(0);
            ReflectionTestUtils.setField(r, "id", 1L);
            return r;
        });

        RoomResponse created = service.create(
                new CreateRoomRequest("Everest", 8, 3, Set.of("WHITEBOARD", "PROJECTOR")));

        assertThat(created).isEqualTo(
                new RoomResponse(1L, "Everest", 8, 3, Set.of("PROJECTOR", "WHITEBOARD"), true));
    }

    @Test
    void createWithNullEquipmentGivesEmptySet() {
        when(rooms.save(any(Room.class))).thenAnswer(inv -> inv.getArgument(0));

        RoomResponse created = service.create(new CreateRoomRequest("K2", 4, null, null));

        assertThat(created.equipment()).isEmpty();
        assertThat(created.floor()).isNull();
    }

    @Test
    void createRejectsDuplicateName() {
        when(rooms.existsByName("Everest")).thenReturn(true);

        assertThatThrownBy(() -> service.create(new CreateRoomRequest("Everest", 8, 3, Set.of())))
                .isInstanceOf(BookingConflictException.class)
                .hasMessageContaining("Everest");
        verify(rooms, never()).save(any());
    }

    @Test
    void listMapsPage() {
        PageRequest pageable = PageRequest.of(0, 20);
        when(rooms.findAll(pageable)).thenReturn(new PageImpl<>(List.of(room(1, "A"), room(2, "B")), pageable, 2));

        Page<RoomResponse> page = service.list(pageable);

        assertThat(page.getTotalElements()).isEqualTo(2);
        assertThat(page.getContent()).extracting(RoomResponse::name).containsExactly("A", "B");
    }

    @Test
    void getReturnsRoom() {
        when(rooms.findById(1L)).thenReturn(Optional.of(room(1, "Everest")));

        assertThat(service.get(1L).name()).isEqualTo("Everest");
    }

    @Test
    void getUnknownIdThrowsNotFound() {
        when(rooms.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.get(99L))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("99");
    }

    @Test
    void updateReplacesFields() {
        when(rooms.findById(1L)).thenReturn(Optional.of(room(1, "Everest")));
        when(rooms.existsByNameAndIdNot("Everest II", 1L)).thenReturn(false);

        RoomResponse updated = service.update(1L, new UpdateRoomRequest("Everest II", 12, null, Set.of("VC")));

        assertThat(updated).isEqualTo(new RoomResponse(1L, "Everest II", 12, null, Set.of("VC"), true));
    }

    @Test
    void updateKeepingOwnNameIsAllowed() {
        when(rooms.findById(1L)).thenReturn(Optional.of(room(1, "Everest")));
        when(rooms.existsByNameAndIdNot("Everest", 1L)).thenReturn(false);

        assertThat(service.update(1L, new UpdateRoomRequest("Everest", 10, 3, Set.of())).capacity()).isEqualTo(10);
    }

    @Test
    void updateToAnotherRoomsNameIsRejected() {
        when(rooms.findById(1L)).thenReturn(Optional.of(room(1, "Everest")));
        when(rooms.existsByNameAndIdNot("K2", 1L)).thenReturn(true);

        assertThatThrownBy(() -> service.update(1L, new UpdateRoomRequest("K2", 8, 3, Set.of())))
                .isInstanceOf(BookingConflictException.class);
    }

    @Test
    void updateUnknownIdThrowsNotFound() {
        when(rooms.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.update(99L, new UpdateRoomRequest("X", 1, null, null)))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void deactivateMarksRoomInactiveAndIsRepeatable() {
        when(rooms.findById(1L)).thenReturn(Optional.of(room(1, "Everest")));

        assertThat(service.deactivate(1L).active()).isFalse();
        assertThat(service.deactivate(1L).active()).isFalse();
    }

    @Test
    void deactivateUnknownIdThrowsNotFound() {
        when(rooms.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.deactivate(99L)).isInstanceOf(ResourceNotFoundException.class);
    }
}
