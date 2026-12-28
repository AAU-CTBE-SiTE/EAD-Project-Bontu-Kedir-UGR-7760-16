package com.bontu.evms.auth.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.bontu.evms.auth.security.JwtService;
import com.bontu.evms.auth.user.dto.RegisterRequest;
import com.bontu.evms.auth.user.dto.UserResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    @Mock UserRepository users;
    @Mock PasswordEncoder passwordEncoder;
    @Mock AuthenticationManager authenticationManager;
    @Mock JwtService jwtService;

    private UserService service;

    @BeforeEach
    void setUp() {
        service = new UserService(users, passwordEncoder, authenticationManager, jwtService);
    }

    @Test
    void registerHashesPasswordNormalizesEmailAndAssignsVolunteer() {
        when(passwordEncoder.encode("password123")).thenReturn("hashed");
        when(users.saveAndFlush(any(User.class))).thenAnswer(i -> i.getArgument(0));

        UserResponse response = service.register(
                new RegisterRequest("Abebe", "Abebe@Example.com", "password123", null));

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(users).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getPasswordHash()).isEqualTo("hashed");
        assertThat(response.email()).isEqualTo("abebe@example.com");
        assertThat(response.role()).isEqualTo(Role.VOLUNTEER);
    }

    @Test
    void registerRejectsDuplicateEmail() {
        when(users.existsByEmail("a@example.com")).thenReturn(true);

        assertThatThrownBy(() -> service.register(
                new RegisterRequest("A", "a@example.com", "password123", null)))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("409");
        verify(users, never()).saveAndFlush(any());
    }

    @Test
    void registerRejectsPasswordOver72Bytes() {
        String thirtyThreeByteTriples = "ሀ".repeat(33); // 33 characters, 99 bytes

        assertThatThrownBy(() -> service.register(
                new RegisterRequest("A", "a@example.com", thirtyThreeByteTriples, null)))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("400");
    }

    @Test
    void adminCannotChangeOwnRole() {
        assertThatThrownBy(() -> service.changeRole(1L, 1L, Role.VOLUNTEER))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("409");
    }
}
