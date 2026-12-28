package com.bontu.evms.auth.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bontu.evms.auth.config.JwtConfig;
import com.bontu.evms.auth.user.Role;
import com.bontu.evms.auth.user.User;
import javax.crypto.SecretKey;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtException;

class JwtServiceTest {

    private final JwtConfig config = new JwtConfig();
    private final SecretKey key = config.jwtKey("first-secret-used-only-in-tests-123456");
    private final User user = new User("A", "a@example.com", "hash", null, Role.ORGANIZER);

    @Test
    void tokenCarriesRoleAndCanBeVerified() {
        String token = new JwtService(config.jwtEncoder(key), 60).createToken(user);

        Jwt jwt = config.jwtDecoder(key).decode(token);

        assertThat(jwt.getClaimAsString("role")).isEqualTo("ORGANIZER");
        assertThat(jwt.getExpiresAt()).isAfter(jwt.getIssuedAt());
    }

    @Test
    void tokenSignedWithAnotherKeyIsRejected() {
        SecretKey other = config.jwtKey("another-secret-used-only-in-tests-12345");
        String forged = new JwtService(config.jwtEncoder(other), 60).createToken(user);

        assertThatThrownBy(() -> config.jwtDecoder(key).decode(forged)).isInstanceOf(JwtException.class);
    }

    @Test
    void shortSecretIsRefused() {
        assertThatThrownBy(() -> config.jwtKey("short")).isInstanceOf(IllegalStateException.class);
    }
}
