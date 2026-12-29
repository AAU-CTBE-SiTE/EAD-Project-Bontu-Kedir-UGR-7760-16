package com.bontu.evms.event.config;

import java.nio.charset.StandardCharsets;
import java.util.Set;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

/** Event Service only verifies tokens. Auth Service is the only one that issues them. */
@Configuration
public class JwtConfig {

    private static final String ISSUER = "evms-auth";
    private static final Set<String> ROLES = Set.of("ADMIN", "ORGANIZER", "VOLUNTEER", "COORDINATOR");

    @Bean
    JwtDecoder jwtDecoder(@Value("${app.jwt.secret}") String secret) {
        byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < 32) {
            throw new IllegalStateException("JWT_SECRET must be at least 32 bytes long");
        }

        NimbusJwtDecoder decoder =
                NimbusJwtDecoder.withSecretKey(new SecretKeySpec(bytes, "HmacSHA256"))
                        .macAlgorithm(MacAlgorithm.HS256)
                        .build();

        // The first validator checks issuer and expiry, the second checks what the default ones allow to be missing.
        decoder.setJwtValidator(
                new DelegatingOAuth2TokenValidator<>(
                        JwtValidators.createDefaultWithIssuer(ISSUER), requiredClaims()));

        return decoder;
    }

    private OAuth2TokenValidator<Jwt> requiredClaims() {
        return token -> {
            String subject = token.getSubject();
            Object role = token.getClaims().get("role");
            boolean valid =
                    token.getExpiresAt() != null
                            && isValidSubject(subject)
                            && role instanceof String name
                            && ROLES.contains(name);

            return valid
                    ? OAuth2TokenValidatorResult.success()
                    : OAuth2TokenValidatorResult.failure(
                    new OAuth2Error("invalid_token", "Required claims are missing or invalid", null));
        };
    }

    private boolean isValidSubject(String subject) {
        if (subject == null) {
            return false;
        }
        try {
            return Long.parseLong(subject) > 0;
        } catch (NumberFormatException exception) {
            return false;
        }
    }
}
