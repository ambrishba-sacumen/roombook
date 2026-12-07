package com.sacumen.roombook.room.entity;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import java.util.Collections;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

/** A bookable meeting room. Mapped to the tables created by V1__create_room.sql. */
@Entity
@Table(name = "room")
public class Room {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "name", nullable = false, unique = true, length = 100)
    private String name;

    @Column(name = "capacity", nullable = false)
    private int capacity;

    @Column(name = "floor")
    private Integer floor;

    @Column(name = "active", nullable = false)
    private boolean active = true;

    @ElementCollection
    @CollectionTable(name = "room_equipment", joinColumns = @JoinColumn(name = "room_id"))
    @Column(name = "equipment", nullable = false, length = 100)
    private Set<String> equipment = new HashSet<>();

    protected Room() {
        // for JPA
    }

    public Room(String name, int capacity, Integer floor, Set<String> equipment) {
        this.name = name;
        this.capacity = capacity;
        this.floor = floor;
        replaceEquipment(equipment);
    }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public int getCapacity() {
        return capacity;
    }

    public void setCapacity(int capacity) {
        this.capacity = capacity;
    }

    public Integer getFloor() {
        return floor;
    }

    public void setFloor(Integer floor) {
        this.floor = floor;
    }

    public boolean isActive() {
        return active;
    }

    public void activate() {
        this.active = true;
    }

    public void deactivate() {
        this.active = false;
    }

    /** Read-only view; use {@link #replaceEquipment} to change it. */
    public Set<String> getEquipment() {
        return Collections.unmodifiableSet(equipment);
    }

    public void replaceEquipment(Set<String> newEquipment) {
        equipment.clear();
        if (newEquipment != null) {
            equipment.addAll(newEquipment);
        }
    }

    // Identity is the database id; a new (unsaved) room only equals itself.
    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        return o instanceof Room other && id != null && Objects.equals(id, other.id);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
