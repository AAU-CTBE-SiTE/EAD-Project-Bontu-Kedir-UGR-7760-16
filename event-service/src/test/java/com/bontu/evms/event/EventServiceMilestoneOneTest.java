package com.bontu.evms.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/** Needs a running PostgreSQL with the evms_event_test database. Inserted rows are rolled back. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class EventServiceMilestoneOneTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

    @Test
    void healthIsUp() throws Exception {
        mvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void migrationWasApplied() {
        Integer applied = jdbc.queryForObject(
                "SELECT count(*) FROM flyway_schema_history WHERE version = '1' AND success", Integer.class);
        assertThat(applied).isEqualTo(1);
    }

    @Test
    void validEventCanBeStored() {
        assertThat(insert("2 hours", "1 hour", 10, 5, "DRAFT")).isEqualTo(1);
    }

    @Test
    void endMustBeAfterStart() {
        assertRejected("ck_events_dates", "0 hours", "1 hour", 10, 5, "DRAFT");
    }

    @Test
    void deadlineCannotBeAfterStart() {
        assertRejected("ck_events_deadline", "2 hours", "-1 hour", 10, 5, "DRAFT");
    }

    @Test
    void requiredVolunteersCannotExceedCapacity() {
        assertRejected("ck_events_volunteers", "2 hours", "1 hour", 5, 6, "DRAFT");
    }

    @Test
    void completedIsNeverStored() {
        assertRejected("ck_events_status", "2 hours", "1 hour", 10, 5, "COMPLETED");
    }

    private void assertRejected(String constraint, String duration, String deadlineBeforeStart,
                                int capacity, int required, String state) {
        assertThatThrownBy(() -> insert(duration, deadlineBeforeStart, capacity, required, state))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining(constraint);
    }

    private int insert(String duration, String deadlineBeforeStart, int capacity, int required, String state) {
        return jdbc.update("""
                INSERT INTO events (id, title, description, category, location, start_at, end_at,
                    registration_deadline, capacity, required_volunteers, organizer_id, status,
                    version, created_at, updated_at)
                VALUES (gen_random_uuid(), 'T', 'D', 'OTHER', 'L',
                    now() + interval '1 day',
                    now() + interval '1 day' + CAST(? AS interval),
                    now() + interval '1 day' - CAST(? AS interval),
                    ?, ?, 1, ?, 0, now(), now())
                """, duration, deadlineBeforeStart, capacity, required, state);
    }
}
