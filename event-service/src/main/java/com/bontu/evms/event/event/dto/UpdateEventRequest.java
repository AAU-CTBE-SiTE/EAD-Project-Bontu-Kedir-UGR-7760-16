package com.bontu.evms.event.event.dto;

import com.bontu.evms.event.event.Category;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;

// A full replacement (PUT). version is the one the client last read.
public record UpdateEventRequest(
        @NotBlank @Size(max = 150) String title,
        @NotBlank @Size(max = 2000) String description,
        @NotNull Category category,
        @NotBlank @Size(max = 200) String location,
        @NotNull Instant startAt,
        @NotNull Instant endAt,
        @NotNull Instant registrationDeadline,
        @NotNull @Min(1) Integer capacity,
        @NotNull @Min(1) Integer requiredVolunteers,
        @NotNull @Min(0) Long version) {
}