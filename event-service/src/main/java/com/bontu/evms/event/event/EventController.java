package com.bontu.evms.event.event;

import com.bontu.evms.event.event.dto.CreateEventRequest;
import com.bontu.evms.event.event.dto.EventResponse;
import com.bontu.evms.event.event.dto.PageResponse;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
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

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public EventResponse create(@Valid @RequestBody CreateEventRequest request,
                                @AuthenticationPrincipal Jwt jwt) {
        return eventService.create(request, userId(jwt));
    }

    @GetMapping("/mine")
    public PageResponse<EventResponse> mine(@AuthenticationPrincipal Jwt jwt,
                                            @RequestParam(name = "page", defaultValue = "0") int page,
                                            @RequestParam(name = "size", defaultValue = "20") int size) {
        return eventService.findMine(userId(jwt), jwt.getClaimAsString("role"), page, size);
    }

    @GetMapping("/{id}")
    public EventResponse getById(@PathVariable("id") UUID id, @AuthenticationPrincipal Jwt jwt) {
        // jwt is null when no token was sent
        Long viewerId = jwt == null ? null : userId(jwt);
        String role = jwt == null ? null : jwt.getClaimAsString("role");
        return eventService.getById(id, viewerId, role);
    }

    private static Long userId(Jwt jwt) {
        return Long.valueOf(jwt.getSubject());
    }
}
