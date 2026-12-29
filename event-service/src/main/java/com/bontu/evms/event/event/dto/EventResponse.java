package com.bontu.evms.event.event.dto;

import com.bontu.evms.event.event.Category;
import com.bontu.evms.event.event.Event;
import com.bontu.evms.event.event.EventStatus;
import java.time.Instant;
import java.util.UUID;

public record EventResponse(UUID id, String title, String description, Category category, String location,
                            Instant startAt, Instant endAt, Instant registrationDeadline,
                            int capacity, int requiredVolunteers, Long organizerId, EventStatus status,
                            boolean registrationOpen, Long version, Instant createdAt, Instant updatedAt) {

    public static EventResponse from(Event e, Instant now) {
        EventStatus status = e.effectiveStatus(now);
        boolean open = status == EventStatus.PUBLISHED && now.isBefore(e.getRegistrationDeadline());
        return new EventResponse(e.getId(), e.getTitle(), e.getDescription(), e.getCategory(), e.getLocation(),
                e.getStartAt(), e.getEndAt(), e.getRegistrationDeadline(), e.getCapacity(),
                e.getRequiredVolunteers(), e.getOrganizerId(), status, open, e.getVersion(),
                e.getCreatedAt(), e.getUpdatedAt());
    }
}
