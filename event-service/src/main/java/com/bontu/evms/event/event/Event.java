package com.bontu.evms.event.event;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

@Entity
@Table(name = "events")
public class Event {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, length = 150)
    private String title;

    @Column(nullable = false, length = 2000)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private Category category;

    @Column(nullable = false, length = 200)
    private String location;

    @Column(nullable = false)
    private Instant startAt;

    @Column(nullable = false)
    private Instant endAt;

    @Column(nullable = false)
    private Instant registrationDeadline;

    @Column(nullable = false)
    private int capacity;

    @Column(nullable = false)
    private int requiredVolunteers;

    @Column(nullable = false, updatable = false)
    private Long organizerId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private StoredStatus status;

    @Version
    private Long version;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(nullable = false)
    private Instant updatedAt;

    protected Event() {
        // required by JPA
    }

    /** A new event is always a draft. */
    public Event(String title, String description, Category category, String location,
                 Instant startAt, Instant endAt, Instant registrationDeadline,
                 int capacity, int requiredVolunteers, Long organizerId) {
        this.title = title;
        this.description = description;
        this.category = category;
        this.location = location;
        this.startAt = startAt;
        this.endAt = endAt;
        this.registrationDeadline = registrationDeadline;
        this.capacity = capacity;
        this.requiredVolunteers = requiredVolunteers;
        this.organizerId = organizerId;
        this.status = StoredStatus.DRAFT;
    }

    public EventStatus effectiveStatus(Instant now) {
        if (status == StoredStatus.PUBLISHED && !endAt.isAfter(now)) {
            return EventStatus.COMPLETED;
        }
        return EventStatus.valueOf(status.name());
    }

    /** Replaces the editable fields. EventService checks the rules first. */
    public void update(String title, String description, Category category, String location,
                       Instant startAt, Instant endAt, Instant registrationDeadline,
                       int capacity, int requiredVolunteers) {
        this.title = title;
        this.description = description;
        this.category = category;
        this.location = location;
        this.startAt = startAt;
        this.endAt = endAt;
        this.registrationDeadline = registrationDeadline;
        this.capacity = capacity;
        this.requiredVolunteers = requiredVolunteers;
    }

    public void publish() {
        this.status = StoredStatus.PUBLISHED;
    }

    public void cancel() {
        this.status = StoredStatus.CANCELLED;
    }

    public UUID getId() { return id; }
    public String getTitle() { return title; }
    public String getDescription() { return description; }
    public Category getCategory() { return category; }
    public String getLocation() { return location; }
    public Instant getStartAt() { return startAt; }
    public Instant getEndAt() { return endAt; }
    public Instant getRegistrationDeadline() { return registrationDeadline; }
    public int getCapacity() { return capacity; }
    public int getRequiredVolunteers() { return requiredVolunteers; }
    public Long getOrganizerId() { return organizerId; }
    public StoredStatus getStatus() { return status; }
    public Long getVersion() { return version; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
