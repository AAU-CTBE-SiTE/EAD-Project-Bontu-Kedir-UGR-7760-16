package com.bontu.evms.event.event;

import com.bontu.evms.event.event.dto.CreateEventRequest;
import com.bontu.evms.event.event.dto.EventResponse;
import com.bontu.evms.event.event.dto.PageResponse;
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
        if (!request.endAt().isAfter(request.startAt())) {
            throw badRequest("endAt must be after startAt");
        }
        if (request.registrationDeadline().isAfter(request.startAt())) {
            throw badRequest("registrationDeadline must not be after startAt");
        }
        if (!request.registrationDeadline().isAfter(now)) {
            throw badRequest("registrationDeadline must be in the future");
        }
        if (request.requiredVolunteers() > request.capacity()) {
            throw badRequest("requiredVolunteers must not exceed capacity");
        }
        Event event = new Event(request.title().strip(), request.description().strip(), request.category(),
                request.location().strip(), request.startAt(), request.endAt(), request.registrationDeadline(),
                request.capacity(), request.requiredVolunteers(), organizerId);
        return EventResponse.from(events.saveAndFlush(event), now);
    }

    /** viewerId is null for anonymous callers. */
    @Transactional(readOnly = true)
    public EventResponse getById(UUID id, Long viewerId, String viewerRole) {
        Event event = events.findById(id).orElseThrow(EventService::notFound);
        if (event.getStatus() == StoredStatus.DRAFT) {
            boolean admin = "ADMIN".equals(viewerRole);
            boolean owner = "ORGANIZER".equals(viewerRole) && event.getOrganizerId().equals(viewerId);
            if (!admin && !owner) {
                throw notFound(); // same answer as an unknown id, so drafts stay hidden
            }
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

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Event not found");
    }

    private static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
