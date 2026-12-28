package com.bontu.evms.auth.user;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** Real controllers, security filters, services and JPA, with H2 standing in for PostgreSQL. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class UserApiIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired UserRepository users;
    @Autowired PasswordEncoder passwordEncoder;

    @BeforeEach
    void cleanDatabase() {
        users.deleteAll();
    }

    private ResultActions register(String email) throws Exception {
        // "role" is sent on purpose: it must be ignored.
        return mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content("""
                {"fullName":"Test User","email":"%s","password":"password123","role":"ADMIN"}
                """.formatted(email)));
    }

    private ResultActions login(String email, String password) throws Exception {
        return mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content("""
                {"email":"%s","password":"%s"}
                """.formatted(email, password)));
    }

    private String bearer(String email) throws Exception {
        String body = login(email, "password123").andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.<String>read(body, "$.accessToken");
    }

    private Long idOf(String email) {
        return users.findByEmail(email).orElseThrow().getId();
    }

    @Test
    void registerCreatesVolunteerAndHidesPassword() throws Exception {
        register("a@example.com")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("VOLUNTEER"))
                .andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }

    @Test
    void duplicateEmailIsConflictRegardlessOfCase() throws Exception {
        register("a@example.com").andExpect(status().isCreated());
        register("A@Example.com").andExpect(status().isConflict());
    }

    @Test
    void invalidRegistrationListsFieldErrors() throws Exception {
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"\",\"email\":\"bad\",\"password\":\"123\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.fullName").exists())
                .andExpect(jsonPath("$.errors.email").exists())
                .andExpect(jsonPath("$.errors.password").exists());
    }

    @Test
    void wrongPasswordAndUnknownEmailAreUnauthorized() throws Exception {
        register("a@example.com");
        login("a@example.com", "wrong-password").andExpect(status().isUnauthorized());
        login("nobody@example.com", "password123").andExpect(status().isUnauthorized());
    }

    @Test
    void profileRequiresValidToken() throws Exception {
        mvc.perform(get("/api/users/me")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/users/me").header("Authorization", "Bearer not-a-token"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void userCanReadAndUpdateOwnProfile() throws Exception {
        register("a@example.com");
        String token = bearer("a@example.com");

        mvc.perform(put("/api/users/me").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"New Name\",\"phoneNumber\":\"+251911000000\"}"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/users/me").header("Authorization", token))
                .andExpect(jsonPath("$.fullName").value("New Name"));
        mvc.perform(get("/api/users/" + idOf("a@example.com")).header("Authorization", token))
                .andExpect(status().isOk());
    }

    @Test
    void volunteerCannotReadOthersOrChangeRoles() throws Exception {
        register("a@example.com");
        register("b@example.com");
        String token = bearer("a@example.com");
        Long other = idOf("b@example.com");

        mvc.perform(get("/api/users/" + other).header("Authorization", token))
                .andExpect(status().isForbidden());
        mvc.perform(patch("/api/users/" + other + "/role").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"role\":\"ADMIN\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminCanReadUsersAndChangeRoles() throws Exception {
        users.save(new User("Admin", "admin@example.com",
                passwordEncoder.encode("password123"), null, Role.ADMIN));
        register("b@example.com");
        String token = bearer("admin@example.com");
        Long other = idOf("b@example.com");

        mvc.perform(get("/api/users/" + other).header("Authorization", token))
                .andExpect(status().isOk());
        mvc.perform(patch("/api/users/" + other + "/role").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"role\":\"ORGANIZER\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("ORGANIZER"));
        mvc.perform(get("/api/users/999999").header("Authorization", token))
                .andExpect(status().isNotFound());
    }

    @Test
    void healthIsPublic() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }
}
