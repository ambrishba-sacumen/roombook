package com.sacumen.roombook.booking.entity;

import com.sacumen.roombook.room.entity.Room;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import java.util.Objects;
import java.util.UUID;

/**
 * A reservation of a room for the half-open interval [startTime, endTime).
 * Mapped to the table created by V2__create_booking.sql.
 */
@Entity
@Table(name = "booking")
public class Booking {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "room_id", nullable = false)
    private Room room;

    @Column(name = "organiser", nullable = false, length = 100)
    private String organiser;

    @Column(name = "title", nullable = false, length = 200)
    private String title;

    @Column(name = "start_time", nullable = false)
    private LocalDateTime startTime;

    @Column(name = "end_time", nullable = false)
    private LocalDateTime endTime;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private BookingStatus status = BookingStatus.CONFIRMED;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    /** Shared by all occurrences of a recurring booking (V4__booking_series.sql); null for one-off bookings. */
    @Column(name = "series_id")
    private UUID seriesId;

    protected Booking() {
        // for JPA
    }

    /** New bookings start CONFIRMED. createdAt comes from the injected Clock, not now(). */
    public Booking(Room room, String organiser, String title,
                   LocalDateTime startTime, LocalDateTime endTime, LocalDateTime createdAt) {
        this(room, organiser, title, startTime, endTime, createdAt, null);
    }

    /** One occurrence of a recurring booking; all occurrences share {@code seriesId}. */
    public Booking(Room room, String organiser, String title,
                   LocalDateTime startTime, LocalDateTime endTime, LocalDateTime createdAt, UUID seriesId) {
        this.seriesId = seriesId;
        this.room = room;
        this.organiser = organiser;
        this.title = title;
        this.startTime = startTime;
        this.endTime = endTime;
        this.createdAt = createdAt;
    }

    public Long getId() {
        return id;
    }

    public Room getRoom() {
        return room;
    }

    public String getOrganiser() {
        return organiser;
    }

    public String getTitle() {
        return title;
    }

    public LocalDateTime getStartTime() {
        return startTime;
    }

    public LocalDateTime getEndTime() {
        return endTime;
    }

    public BookingStatus getStatus() {
        return status;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public UUID getSeriesId() {
        return seriesId;
    }

    /** Soft cancel. The "already cancelled" check (409) belongs in the service. */
    public void cancel() {
        this.status = BookingStatus.CANCELLED;
    }

    // Identity is the database id; a new (unsaved) booking only equals itself.
    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        return o instanceof Booking other && id != null && Objects.equals(id, other.id);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
