package com.bontu.evms.auth.user.dto;

import com.bontu.evms.auth.user.Role;
import jakarta.validation.constraints.NotNull;

public record RoleUpdateRequest(@NotNull Role role) {
}
