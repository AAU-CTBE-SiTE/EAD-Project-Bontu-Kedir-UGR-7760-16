
package com.bontu.evms.event.event;

import com.bontu.evms.event.event.dto.CreateEventRequest;
import com.bontu.evms.event.event.dto.EventResponse;
import com.bontu.evms.event.event.dto.PageResponse;
import com.bontu.evms.event.event.dto.UpdateEventRequest;
import com.bontu.evms.event.event.dto.VersionRequest;

import jakarta.validation.Valid;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/events")
public class EventController {

    private final EventService eventService;

    public EventController(EventService eventService) {
        this.eventService = eventService;
    }

    // Update an existing event.
    @PutMapping("/{id}")
    public EventResponse update(
            @PathVariable("id") UUID id,
            @Valid @RequestBody UpdateEventRequest request,
            @AuthenticationPrincipal Jwt jwt) {

        return eventService.update(
                id,
                request,
                userId(jwt),
                jwt.getClaimAsString("role")
        );
    }

    // Publish a draft event.
    @PatchMapping("/{id}/publish")
    public EventResponse publish(
            @PathVariable("id") UUID id,
            @Valid @RequestBody VersionRequest request,
            @AuthenticationPrincipal Jwt jwt) {

        return eventService.publish(
                id,
                request.version(),
                userId(jwt),
                jwt.getClaimAsString("role")
        );
    }

    // Cancel a published event.
    @PatchMapping("/{id}/cancel")
    public EventResponse cancel(
            @PathVariable("id") UUID id,
            @Valid @RequestBody VersionRequest request,
            @AuthenticationPrincipal Jwt jwt) {

        return eventService.cancel(
                id,
                request.version(),
                userId(jwt),
                jwt.getClaimAsString("role")
        );
    }

    // Delete a draft event using its current version.
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(
            @PathVariable("id") UUID id,
            @RequestParam("version") Long version,
            @AuthenticationPrincipal Jwt jwt) {

        eventService.delete(
                id,
                version,
                userId(jwt),
                jwt.getClaimAsString("role")
        );
    }

    // Create a new event.
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public EventResponse create(
            @Valid @RequestBody CreateEventRequest request,
            @AuthenticationPrincipal Jwt jwt) {

        return eventService.create(request, userId(jwt));
    }

    // Get events belonging to the authenticated organizer,
    // or all events when the authenticated user is an admin.
    @GetMapping("/mine")
    public PageResponse<EventResponse> mine(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "20") int size) {

        return eventService.findMine(
                userId(jwt),
                jwt.getClaimAsString("role"),
                page,
                size
        );
    }

    // Get one event.
    // Anonymous users can view published events.
    @GetMapping("/{id}")
    public EventResponse getById(
            @PathVariable("id") UUID id,
            @AuthenticationPrincipal Jwt jwt) {

        // jwt is null when the request is anonymous.
        Long viewerId = jwt == null ? null : userId(jwt);

        String role = jwt == null
                ? null
                : jwt.getClaimAsString("role");

        return eventService.getById(id, viewerId, role);
    }

    // Extract the authenticated user's ID from the JWT subject.
    private static Long userId(Jwt jwt) {
        return Long.valueOf(jwt.getSubject());
    }
}
