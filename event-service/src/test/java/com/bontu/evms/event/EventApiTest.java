package com.bontu.evms.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.bontu.evms.event.event.Category;
import com.bontu.evms.event.event.Event;
import com.bontu.evms.event.event.EventRepository;
import com.jayway.jsonpath.JsonPath;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import jakarta.persistence.EntityManager;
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
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

/** Real security, controller, service and PostgreSQL. Every test is rolled back. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class EventApiTest {

    private static final Instant NOW = Instant.parse("2030-01-01T00:00:00Z");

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
    @Autowired EntityManager entityManager;
    @Value("${app.jwt.secret}") String secret;

    @BeforeEach
    void emptyTable() {
        events.deleteAllInBatch(); // test database only, and rolled back afterwards
    }

    // ---- tokens, shaped like the ones Auth Service issues ----

    private JwtClaimsSet.Builder claims(String subject, String role) {
        Instant realNow = Instant.now(); // token expiry is checked against the real clock
        JwtClaimsSet.Builder builder = JwtClaimsSet.builder()
                .issuer("evms-auth")
                .issuedAt(realNow)
                .expiresAt(realNow.plus(Duration.ofHours(1)));
        if (subject != null) builder.subject(subject);
        if (role != null) builder.claim("role", role);
        return builder;
    }

    private String sign(JwtClaimsSet claims, String key) {
        var encoder = new NimbusJwtEncoder(new ImmutableSecret<>(
                new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA256")));
        var header = JwsHeader.with(MacAlgorithm.HS256).build();
        return "Bearer " + encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    private String token(long userId, String role) {
        return sign(claims(String.valueOf(userId), role).build(), secret);
    }

    // ---- helpers ----

    private String body(String start, String end, String deadline, int capacity, int volunteers) {
        return """
                {"title":"Clean-up","description":"Park clean-up","category":"ENVIRONMENT",
                 "location":"Central Park","startAt":"%s","endAt":"%s","registrationDeadline":"%s",
                 "capacity":%d,"requiredVolunteers":%d,"organizerId":999,"status":"PUBLISHED"}
                """.formatted(start, end, deadline, capacity, volunteers);
    }

    private String validBody() {
        return body("2030-02-10T09:00:00+03:00", "2030-02-10T13:00:00+03:00",
                "2030-02-07T00:00:00Z", 100, 15);
    }

    private ResultActions create(String authorization, String json) throws Exception {
        var request = post("/api/events").contentType(MediaType.APPLICATION_JSON).content(json);
        if (authorization != null) request.header("Authorization", authorization);
        return mvc.perform(request);
    }

    private String createdId(long organizerId) throws Exception {
        String response = create(token(organizerId, "ORGANIZER"), validBody())
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(response, "$.id");
    }

    /** There is no publish endpoint yet, so set the stored status directly. */
    private UUID published(Instant start, Instant end) {
        Event event = events.saveAndFlush(new Event("T", "D", Category.OTHER, "L",
                start, end, start.minusSeconds(60), 10, 5, 7L));
        jdbc.update("UPDATE events SET status = 'PUBLISHED' WHERE id = ?", event.getId());
        entityManager.clear();
        return event.getId();
    }

    private ResultActions fetch(Object id, String authorization) throws Exception {
        var request = get("/api/events/" + id);
        if (authorization != null) request.header("Authorization", authorization);
        return mvc.perform(request);
    }

    // ---- creation ----

    @Test
    void organizerCreatesDraftAndClientCannotChooseOwnerOrStatus() throws Exception {
        create(token(7, "ORGANIZER"), validBody())
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNotEmpty())
                .andExpect(jsonPath("$.organizerId").value(7))
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.startAt").value("2030-02-10T06:00:00Z"));
    }

    @Test
    void adminCanCreate() throws Exception {
        create(token(1, "ADMIN"), validBody()).andExpect(status().isCreated());
    }

    @Test
    void volunteerAndCoordinatorCannotCreate() throws Exception {
        create(token(8, "VOLUNTEER"), validBody()).andExpect(status().isForbidden());
        create(token(9, "COORDINATOR"), validBody()).andExpect(status().isForbidden());
        assertThat(events.count()).isZero();
    }

    @Test
    void anonymousCannotCreate() throws Exception {
        create(null, validBody()).andExpect(status().isUnauthorized());
    }

    @Test
    void invalidDatesAndCapacityAreRejected() throws Exception {
        String organizer = token(7, "ORGANIZER");
        String start = "2030-02-10T09:00:00Z";
        String end = "2030-02-10T13:00:00Z";
        String deadline = "2030-02-07T00:00:00Z";
        create(organizer, body(start, start, deadline, 10, 5)).andExpect(status().isBadRequest());
        create(organizer, body(start, end, "2030-02-11T00:00:00Z", 10, 5)).andExpect(status().isBadRequest());
        create(organizer, body(start, end, "2029-12-31T00:00:00Z", 10, 5)).andExpect(status().isBadRequest());
        create(organizer, body(start, end, deadline, 5, 6)).andExpect(status().isBadRequest());
        create(organizer, body(start, end, deadline, 0, 0))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.capacity").exists());
        assertThat(events.count()).isZero();
    }

    @Test
    void missingFieldsAndUnknownCategoryAreRejected() throws Exception {
        create(token(7, "ORGANIZER"), "{}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.title").exists())
                .andExpect(jsonPath("$.errors.startAt").exists());
        create(token(7, "ORGANIZER"), validBody().replace("ENVIRONMENT", "PARTY"))
                .andExpect(status().isBadRequest());
    }

    // ---- token validation ----

    @Test
    void badTokensAreUnauthorizedEvenOnPublicEndpoint() throws Exception {
        UUID id = published(NOW.plusSeconds(3600), NOW.plusSeconds(7200));
        Instant realNow = Instant.now();
        String[] bad = {
                "Bearer not-a-token",
                sign(claims("7", "ORGANIZER").build(), "another-secret-that-is-at-least-32-bytes"),
                sign(claims("7", "ORGANIZER").issuer("someone-else").build(), secret),
                sign(claims("7", "ORGANIZER").issuedAt(realNow.minusSeconds(7200))
                        .expiresAt(realNow.minusSeconds(3600)).build(), secret),
                sign(JwtClaimsSet.builder().issuer("evms-auth").subject("7")
                        .claim("role", "ORGANIZER").build(), secret), // no expiry
                sign(claims(null, "ORGANIZER").build(), secret),
                sign(claims("abc", "ORGANIZER").build(), secret),
                sign(claims("7", null).build(), secret),
                sign(claims("7", "SUPERUSER").build(), secret)
        };
        for (String authorization : bad) {
            fetch(id, authorization).andExpect(status().isUnauthorized());
        }
    }

    // ---- retrieval ----

    @Test
    void draftIsVisibleOnlyToOwnerAndAdmin() throws Exception {
        String id = createdId(7);
        fetch(id, token(7, "ORGANIZER")).andExpect(status().isOk());
        fetch(id, token(1, "ADMIN")).andExpect(status().isOk());
        fetch(id, token(8, "ORGANIZER")).andExpect(status().isNotFound());
        fetch(id, token(7, "VOLUNTEER")).andExpect(status().isNotFound()); // owner who lost the role
        fetch(id, null).andExpect(status().isNotFound());
    }

    @Test
    void publishedEventIsPublic() throws Exception {
        UUID id = published(NOW.plusSeconds(3600), NOW.plusSeconds(7200));
        fetch(id, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PUBLISHED"))
                .andExpect(jsonPath("$.registrationOpen").value(true));
    }

    @Test
    void endedPublishedEventIsReportedAsCompleted() throws Exception {
        UUID id = published(NOW.minusSeconds(7200), NOW.minusSeconds(3600));
        fetch(id, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.registrationOpen").value(false));
    }

    @Test
    void unknownIdIsNotFoundAndMalformedIdIsBadRequest() throws Exception {
        fetch(UUID.randomUUID(), null).andExpect(status().isNotFound());
        fetch("123", null).andExpect(status().isBadRequest());
    }

    // ---- mine ----

    @Test
    void organizerSeesOnlyOwnEventsAndAdminSeesAll() throws Exception {
        createdId(7);
        createdId(7);
        createdId(8);

        mvc.perform(get("/api/events/mine").header("Authorization", token(7, "ORGANIZER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.items[?(@.organizerId != 7)]").isEmpty());
        mvc.perform(get("/api/events/mine").header("Authorization", token(1, "ADMIN")))
                .andExpect(jsonPath("$.totalItems").value(3));
    }

    @Test
    void mineIsPaged() throws Exception {
        createdId(7);
        createdId(7);
        createdId(7);

        mvc.perform(get("/api/events/mine?page=1&size=2").header("Authorization", token(7, "ORGANIZER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.totalItems").value(3))
                .andExpect(jsonPath("$.totalPages").value(2));
        mvc.perform(get("/api/events/mine?size=101").header("Authorization", token(7, "ORGANIZER")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void mineRequiresOrganizerOrAdmin() throws Exception {
        mvc.perform(get("/api/events/mine")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/events/mine").header("Authorization", token(8, "VOLUNTEER")))
                .andExpect(status().isForbidden());
    }
}
