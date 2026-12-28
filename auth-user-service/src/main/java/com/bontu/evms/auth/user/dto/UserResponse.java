package com.bontu.evms.auth.user.dto;

import com.bontu.evms.auth.user.Role;
import com.bontu.evms.auth.user.User;
import java.time.Instant;

public record UserResponse(Long id, String fullName, String email, String phoneNumber,
                           Role role, Instant createdAt, Instant updatedAt) {

    public static UserResponse from(User user) {
        return new UserResponse(user.getId(), user.getFullName(), user.getEmail(), user.getPhoneNumber(),
                user.getRole(), user.getCreatedAt(), user.getUpdatedAt());
    }
}
