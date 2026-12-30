
package com.bontu.evms.event;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.bontu.evms.event.event.Category;
import com.bontu.evms.event.event.Event;
import com.bontu.evms.event.event.EventRepository;
import com.bontu.evms.event.event.StoredStatus;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class EventManagementApiTest {

    private static final Instant NOW =
            Instant.parse("2030-01-01T00:00:00Z");

    @TestConfiguration
    static class FixedClock {

        @Bean
        @Primary
        Clock testClock() {
            return Clock.fixed(NOW, ZoneOffset.UTC);
        }
    }

    @Autowired MockMvc mvc;
    @Autowired EventRepository events;
    @Autowired JdbcTemplate jdbc;

    @Value("${app.jwt.secret}")
    String secret;

    @BeforeEach
    void cleanDatabase() {
        events.deleteAllInBatch();
    }

    // ---------------- JWT helpers ----------------

    private String token(long userId, String role) {
        Instant realNow = Instant.now();

        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer("evms-auth")
                .subject(String.valueOf(userId))
                .issuedAt(realNow)
                .expiresAt(realNow.plus(Duration.ofHours(1)))
                .claim("role", role)
                .build();

        var encoder = new NimbusJwtEncoder(
                new ImmutableSecret<>(
                        new SecretKeySpec(
                                secret.getBytes(StandardCharsets.UTF_8),
                                "HmacSHA256")));

        var header = JwsHeader.with(MacAlgorithm.HS256).build();

        return "Bearer " + encoder.encode(
                JwtEncoderParameters.from(header, claims)
        ).getTokenValue();
    }

    // ---------------- Event helpers ----------------

    private Event draft() {
        return saveEvent(
                NOW.plusSeconds(86400),
                NOW.plusSeconds(172800),
                NOW.plusSeconds(43200),
                StoredStatus.DRAFT
        );
    }

    private Event published() {
        return saveEvent(
                NOW.plusSeconds(86400),
                NOW.plusSeconds(172800),
                NOW.plusSeconds(43200),
                StoredStatus.PUBLISHED
        );
    }

    private Event saveEvent(
            Instant start,
            Instant end,
            Instant deadline,
            StoredStatus storedStatus) {

        Event event = new Event(
                "Community Event",
                "Community service activity",
                Category.COMMUNITY,
                "Addis Ababa",
                start,
                end,
                deadline,
                20,
                10,
                7L
        );

        if (storedStatus == StoredStatus.PUBLISHED) {
            event.publish();
        } else if (storedStatus == StoredStatus.CANCELLED) {
            event.cancel();
        }

        return events.saveAndFlush(event);
    }

    // ---------------- Request helpers ----------------

    private String updateBody(
            long version,
            Instant start,
            Instant end,
            Instant deadline,
            int capacity,
            int volunteers) {

        return """
                {
                  "title":"Updated Community Event",
                  "description":"Updated event description",
                  "category":"COMMUNITY",
                  "location":"Addis Ababa",
                  "startAt":"%s",
                  "endAt":"%s",
                  "registrationDeadline":"%s",
                  "capacity":%d,
                  "requiredVolunteers":%d,
                  "version":%d
                }
                """.formatted(
                start, end, deadline, capacity, volunteers, version
        );
    }

    private String validUpdateBody(long version) {
        return updateBody(
                version,
                NOW.plusSeconds(86400),
                NOW.plusSeconds(172800),
                NOW.plusSeconds(43200),
                20,
                10
        );
    }

    private ResultActions update(
            UUID id,
            String authorization,
            String body) throws Exception {

        return mvc.perform(
                put("/api/events/" + id)
                        .header("Authorization", authorization)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)
        );
    }

    private ResultActions action(
            UUID id,
            String operation,
            String authorization,
            String body) throws Exception {

        return mvc.perform(
                patch("/api/events/" + id + "/" + operation)
                        .header("Authorization", authorization)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)
        );
    }

    private String versionBody(long version) {
        return """
                {"version":%d}
                """.formatted(version);
    }

    private ResultActions remove(
            UUID id,
            String authorization,
            long version) throws Exception {

        return mvc.perform(
                delete("/api/events/" + id)
                        .header("Authorization", authorization)
                        .param("version", String.valueOf(version))
        );
    }

    // ---------------- 17 Milestone 3 tests ----------------

    @Test
    void ownerUpdatesDraft() throws Exception {
        Event event = draft();

        update(
                event.getId(),
                token(7, "ORGANIZER"),
                validUpdateBody(event.getVersion())
        )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title")
                        .value("Updated Community Event"));
    }

    @Test
    void ownerPublishesDraft() throws Exception {
        Event event = draft();

        action(
                event.getId(),
                "publish",
                token(7, "ORGANIZER"),
                versionBody(event.getVersion())
        )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PUBLISHED"));
    }

    @Test
    void ownerCancelsPublishedEvent() throws Exception {
        Event event = published();

        action(
                event.getId(),
                "cancel",
                token(7, "ORGANIZER"),
                versionBody(event.getVersion())
        )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @Test
    void ownerDeletesDraft() throws Exception {
        Event event = draft();

        remove(
                event.getId(),
                token(7, "ORGANIZER"),
                event.getVersion()
        ).andExpect(status().isNoContent());

        // Flush and verify the deletion.
        events.flush();
        org.assertj.core.api.Assertions.assertThat(
                events.findById(event.getId())
        ).isEmpty();
    }

    @Test
    void adminCanManageAnotherUsersEvent() throws Exception {
        Event event = draft();

        update(
                event.getId(),
                token(1, "ADMIN"),
                validUpdateBody(event.getVersion())
        ).andExpect(status().isOk());
    }

    @Test
    void anonymousAndVolunteerAreRejected() throws Exception {
        Event event = draft();

        mvc.perform(
                put("/api/events/" + event.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validUpdateBody(event.getVersion()))
        ).andExpect(status().isUnauthorized());

        update(
                event.getId(),
                token(8, "VOLUNTEER"),
                validUpdateBody(event.getVersion())
        ).andExpect(status().isForbidden());
    }

    @Test
    void otherOrganizerCannotManage() throws Exception {
        Event draftEvent = draft();

        update(
                draftEvent.getId(),
                token(8, "ORGANIZER"),
                validUpdateBody(draftEvent.getVersion())
        ).andExpect(status().isNotFound());

        Event publishedEvent = published();

        update(
                publishedEvent.getId(),
                token(8, "ORGANIZER"),
                validUpdateBody(publishedEvent.getVersion())
        ).andExpect(status().isForbidden());
    }

    @Test
    void staleVersionIsAConflict() throws Exception {
        Event event = draft();

        update(
                event.getId(),
                token(7, "ORGANIZER"),
                validUpdateBody(event.getVersion() + 10)
        ).andExpect(status().isConflict());
    }

    @Test
    void missingVersionIsABadRequest() throws Exception {
        Event event = draft();

        action(
                event.getId(),
                "publish",
                token(7, "ORGANIZER"),
                "{}"
        ).andExpect(status().isBadRequest());
    }

    @Test
    void concurrentWriteIsDetected() {
        Event event = draft();

        // Simulate another transaction changing the database version.
        jdbc.update(
                "UPDATE events SET version = version + 1 WHERE id = ?",
                event.getId()
        );

        // Our managed entity still has the old version.
        event.publish();

        assertThatThrownBy(() -> events.flush())
                .isInstanceOf(OptimisticLockingFailureException.class);
    }

    @Test
    void invalidTransitionsAreConflicts() throws Exception {
        Event publishedEvent = published();

        action(
                publishedEvent.getId(),
                "publish",
                token(7, "ORGANIZER"),
                versionBody(publishedEvent.getVersion())
        ).andExpect(status().isConflict());

        Event draftEvent = draft();

        action(
                draftEvent.getId(),
                "cancel",
                token(7, "ORGANIZER"),
                versionBody(draftEvent.getVersion())
        ).andExpect(status().isConflict());

        remove(
                publishedEvent.getId(),
                token(7, "ORGANIZER"),
                publishedEvent.getVersion()
        ).andExpect(status().isConflict());
    }

    @Test
    void cannotPublishAfterDeadline() throws Exception {
        Event event = saveEvent(
                NOW.plusSeconds(86400),
                NOW.plusSeconds(172800),
                NOW.minusSeconds(60),
                StoredStatus.DRAFT
        );

        action(
                event.getId(),
                "publish",
                token(7, "ORGANIZER"),
                versionBody(event.getVersion())
        ).andExpect(status().isConflict());
    }

    @Test
    void invalidUpdatesAreRejected() throws Exception {
        Event event = draft();
        String authorization = token(7, "ORGANIZER");

        // End must be after start.
        update(
                event.getId(),
                authorization,
                updateBody(
                        event.getVersion(),
                        NOW.plusSeconds(86400),
                        NOW.plusSeconds(86400),
                        NOW.plusSeconds(43200),
                        20,
                        10
                )
        ).andExpect(status().isBadRequest());

        // Registration deadline cannot be after start.
        update(
                event.getId(),
                authorization,
                updateBody(
                        event.getVersion(),
                        NOW.plusSeconds(86400),
                        NOW.plusSeconds(172800),
                        NOW.plusSeconds(90000),
                        20,
                        10
                )
        ).andExpect(status().isBadRequest());

        // Required volunteers cannot exceed capacity.
        update(
                event.getId(),
                authorization,
                updateBody(
                        event.getVersion(),
                        NOW.plusSeconds(86400),
                        NOW.plusSeconds(172800),
                        NOW.plusSeconds(43200),
                        5,
                        10
                )
        ).andExpect(status().isBadRequest());
    }

    @Test
    void publishedCapacityCanGrowButNotShrink() throws Exception {
        Event event = published();

        update(
                event.getId(),
                token(7, "ORGANIZER"),
                updateBody(
                        event.getVersion(),
                        NOW.plusSeconds(86400),
                        NOW.plusSeconds(172800),
                        NOW.plusSeconds(43200),
                        30,
                        10
                )
        ).andExpect(status().isOk());

        Event refreshed = events.findById(event.getId()).orElseThrow();

        update(
                event.getId(),
                token(7, "ORGANIZER"),
                updateBody(
                        refreshed.getVersion(),
                        NOW.plusSeconds(86400),
                        NOW.plusSeconds(172800),
                        NOW.plusSeconds(43200),
                        10,
                        5
                )
        ).andExpect(status().isConflict());
    }

    @Test
    void publishedEventCanBeEditedAfterDeadlineIfDeadlineIsUnchanged()
            throws Exception {

        Instant oldDeadline = NOW.minusSeconds(3600);

        Event event = saveEvent(
                NOW.plusSeconds(86400),
                NOW.plusSeconds(172800),
                oldDeadline,
                StoredStatus.PUBLISHED
        );

        update(
                event.getId(),
                token(7, "ORGANIZER"),
                updateBody(
                        event.getVersion(),
                        NOW.plusSeconds(90000),
                        NOW.plusSeconds(180000),
                        oldDeadline,
                        25,
                        12
                )
        ).andExpect(status().isOk());
    }

    @Test
    void startedEventCannotBeEditedButCanBeCancelled() throws Exception {
        Event event = saveEvent(
                NOW.minusSeconds(3600),
                NOW.plusSeconds(3600),
                NOW.minusSeconds(7200),
                StoredStatus.PUBLISHED
        );

        update(
                event.getId(),
                token(7, "ORGANIZER"),
                updateBody(
                        event.getVersion(),
                        NOW.plusSeconds(86400),
                        NOW.plusSeconds(172800),
                        NOW.minusSeconds(7200),
                        20,
                        10
                )
        ).andExpect(status().isConflict());

        action(
                event.getId(),
                "cancel",
                token(7, "ORGANIZER"),
                versionBody(event.getVersion())
        ).andExpect(status().isOk())
         .andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @Test
    void cancelledAndCompletedEventsAreReadOnly() throws Exception {
        Event cancelled = saveEvent(
                NOW.plusSeconds(86400),
                NOW.plusSeconds(172800),
                NOW.plusSeconds(43200),
                StoredStatus.CANCELLED
        );

        update(
                cancelled.getId(),
                token(7, "ORGANIZER"),
                validUpdateBody(cancelled.getVersion())
        ).andExpect(status().isConflict());

        Event completed = saveEvent(
                NOW.minusSeconds(172800),
                NOW.minusSeconds(86400),
                NOW.minusSeconds(200000),
                StoredStatus.PUBLISHED
        );

        update(
                completed.getId(),
                token(7, "ORGANIZER"),
                validUpdateBody(completed.getVersion())
        ).andExpect(status().isConflict());

        action(
                completed.getId(),
                "cancel",
                token(7, "ORGANIZER"),
                versionBody(completed.getVersion())
        ).andExpect(status().isConflict());
    }
}
