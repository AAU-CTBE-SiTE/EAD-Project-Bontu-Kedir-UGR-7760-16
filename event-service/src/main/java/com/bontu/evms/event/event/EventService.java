package com.bontu.evms.event.event;

import com.bontu.evms.event.event.dto.CreateEventRequest;
import com.bontu.evms.event.event.dto.EventResponse;
import com.bontu.evms.event.event.dto.PageResponse;
import com.bontu.evms.event.event.dto.UpdateEventRequest;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class EventService {

    private final EventRepository events;
    private final Clock clock;

    public EventService(EventRepository events, Clock clock) {
        this.events = events;
        this.clock = clock;
    }

    @Transactional
    public EventResponse create(CreateEventRequest request, Long organizerId) {
        Instant now = clock.instant();
        checkDetails(request.startAt(), request.endAt(), request.registrationDeadline(),
                request.capacity(), request.requiredVolunteers());
        checkDeadlineInFuture(request.registrationDeadline(), now);
        Event event = new Event(request.title().strip(), request.description().strip(), request.category(),
                request.location().strip(), request.startAt(), request.endAt(), request.registrationDeadline(),
                request.capacity(), request.requiredVolunteers(), organizerId);
        return EventResponse.from(events.saveAndFlush(event), now);
    }

    @Transactional
    public EventResponse update(UUID id, UpdateEventRequest request, Long userId, String role) {
        Instant now = clock.instant();
        Event event = findManageable(id, userId, role);
        checkVersion(event, request.version());

        EventStatus status = event.effectiveStatus(now);
        if (status == EventStatus.CANCELLED || status == EventStatus.COMPLETED) {
            throw conflict("Cancelled and completed events are read-only");
        }
        checkDetails(request.startAt(), request.endAt(), request.registrationDeadline(),
                request.capacity(), request.requiredVolunteers());

        if (status == EventStatus.PUBLISHED) {
            if (!event.getStartAt().isAfter(now)) {
                throw conflict("A published event cannot be edited after it starts");
            }
            if (request.capacity() < event.getCapacity()) {
                throw conflict("Capacity of a published event cannot be decreased");
            }
            if (!request.startAt().isAfter(now)) {
                throw badRequest("startAt must be in the future");
            }
            if (!request.registrationDeadline().equals(event.getRegistrationDeadline())) {
                checkDeadlineInFuture(request.registrationDeadline(), now);
            }
        } else {
            checkDeadlineInFuture(request.registrationDeadline(), now);
        }

        event.update(request.title().strip(), request.description().strip(), request.category(),
                request.location().strip(), request.startAt(), request.endAt(), request.registrationDeadline(),
                request.capacity(), request.requiredVolunteers());
        events.flush(); // write now, so the response carries the new version
        return EventResponse.from(event, now);
    }

    @Transactional
    public EventResponse publish(UUID id, Long version, Long userId, String role) {
        Instant now = clock.instant();
        Event event = findManageable(id, userId, role);
        checkVersion(event, version);
        if (event.getStatus() != StoredStatus.DRAFT) {
            throw conflict("Only a draft event can be published");
        }
        if (!event.getRegistrationDeadline().isAfter(now)) {
            throw conflict("Update the registration deadline before publishing");
        }
        event.publish();
        events.flush();
        return EventResponse.from(event, now);
    }

    @Transactional
    public EventResponse cancel(UUID id, Long version, Long userId, String role) {
        Instant now = clock.instant();
        Event event = findManageable(id, userId, role);
        checkVersion(event, version);
        if (event.effectiveStatus(now) != EventStatus.PUBLISHED) {
            throw conflict("Only a published event that has not ended can be cancelled");
        }
        event.cancel();
        events.flush();
        return EventResponse.from(event, now);
    }

    @Transactional
    public void delete(UUID id, Long version, Long userId, String role) {
        Event event = findManageable(id, userId, role);
        checkVersion(event, version);
        if (event.getStatus() != StoredStatus.DRAFT) {
            throw conflict("Only a draft event can be deleted");
        }
        events.delete(event);
        events.flush();
    }

    /** viewerId is null for anonymous callers. */
    @Transactional(readOnly = true)
    public EventResponse getById(UUID id, Long viewerId, String viewerRole) {
        Event event = events.findById(id).orElseThrow(EventService::notFound);
        if (event.getStatus() == StoredStatus.DRAFT && !canManage(event, viewerId, viewerRole)) {
            throw notFound(); // same answer as an unknown id, so drafts stay hidden
        }
        return EventResponse.from(event, clock.instant());
    }

    @Transactional(readOnly = true)
    public PageResponse<EventResponse> findMine(Long userId, String role, int page, int size) {
        if (page < 0 || page > 10_000 || size < 1 || size > 100) {
            throw badRequest("page must be 0 to 10000 and size 1 to 100");
        }
        var pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt", "id"));
        Page<Event> result = "ADMIN".equals(role)
                ? events.findAll(pageable)
                : events.findByOrganizerId(userId, pageable);
        Instant now = clock.instant();
        return PageResponse.from(result.map(event -> EventResponse.from(event, now)));
    }

    private Event findManageable(UUID id, Long userId, String role) {
        Event event = events.findById(id).orElseThrow(EventService::notFound);
        if (canManage(event, userId, role)) {
            return event;
        }
        if (event.getStatus() == StoredStatus.DRAFT) {
            throw notFound();
        }
        throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You cannot manage this event");
    }

    private static boolean canManage(Event event, Long userId, String role) {
        return "ADMIN".equals(role)
                || ("ORGANIZER".equals(role) && event.getOrganizerId().equals(userId));
    }

    private static void checkVersion(Event event, Long expected) {
        if (!event.getVersion().equals(expected)) {
            throw conflict("The event was changed by someone else. Reload it and try again");
        }
    }

    private static void checkDetails(Instant start, Instant end, Instant deadline,
                                     int capacity, int requiredVolunteers) {
        if (!end.isAfter(start)) {
            throw badRequest("endAt must be after startAt");
        }
        if (deadline.isAfter(start)) {
            throw badRequest("registrationDeadline must not be after startAt");
        }
        if (requiredVolunteers > capacity) {
            throw badRequest("requiredVolunteers must not exceed capacity");
        }
    }

    private static void checkDeadlineInFuture(Instant deadline, Instant now) {
        if (!deadline.isAfter(now)) {
            throw badRequest("registrationDeadline must be in the future");
        }
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Event not found");
    }

    private static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}