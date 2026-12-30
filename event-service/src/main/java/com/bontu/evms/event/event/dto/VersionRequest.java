package com.bontu.evms.event.event.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** Body for publish and cancel. */
public record VersionRequest(@NotNull @Min(0) Long version) {
}