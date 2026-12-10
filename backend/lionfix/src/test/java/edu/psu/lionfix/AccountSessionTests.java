package edu.psu.lionfix;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Path;
import java.sql.DriverManager;
import java.util.UUID;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.FileSystemResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
class AccountSessionTests {

    private static final String TEST_PASSWORD = UUID.randomUUID().toString();

    @TempDir
    static Path databaseDirectory;

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry properties) {
        properties.add("spring.datasource.url", AccountSessionTests::databaseUrl);
    }

    private static String databaseUrl() {
        return "jdbc:sqlite:" + databaseDirectory.resolve("lionfix.db");
    }

    @Autowired
    WebApplicationContext context;

    @Autowired
    FilterChainProxy security;

    private MockMvc mvc;

    @BeforeAll
    static void seedDatabase() throws Exception {
        try (var connection = DriverManager.getConnection(databaseUrl())) {
            ScriptUtils.executeSqlScript(connection, new FileSystemResource("../../database/schema.sql"));
            ScriptUtils.executeSqlScript(connection, new FileSystemResource("../../database/seed.sql"));
            try (var statement = connection.prepareStatement("UPDATE users SET password_hash = ?")) {
                statement.setString(1, PasswordEncoderFactories.createDelegatingPasswordEncoder()
                        .encode(TEST_PASSWORD));
                statement.executeUpdate();
            }
            try (var statement = connection.createStatement()) {
                statement.executeUpdate("""
                        INSERT INTO notifications (id, recipient_id, issue_report_id, body)
                        VALUES (1, 1, 1, 'Your report was submitted.')
                        """);
            }
        }
    }

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).addFilters(security).build();
    }

    @Test
    void existingSessionKeepsItsReportsAfterEmailIsReused() throws Exception {
        var student = signIn("katniss@example.com", "/index.html");
        var otherStudent = signIn("peeta@example.com", "/index.html");
        var administrator = signIn("plutarch@example.com", "/administrator.html");

        mvc.perform(get("/api/student/issues/1").session(otherStudent))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/student/issues/1").session(student))
                .andExpect(status().isOk());
        mvc.perform(get("/api/administrator/students").session(student))
                .andExpect(status().isForbidden());

        changeEmail(administrator, 1, "Katniss Everdeen", "katniss-renamed@example.com");
        changeEmail(administrator, 2, "Peeta Mellark", "katniss@example.com");

        mvc.perform(get("/api/auth/me").session(student))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.email").value("katniss-renamed@example.com"));
        mvc.perform(get("/api/student/issues/1").session(student))
                .andExpect(status().isOk());
        mvc.perform(get("/api/student/issues/1").session(otherStudent))
                .andExpect(status().isForbidden());

        mvc.perform(get("/api/student/notifications").session(student))
                .andExpect(jsonPath("$[0].id").value(1));
        mvc.perform(get("/api/student/notifications").session(otherStudent))
                .andExpect(jsonPath("$").isEmpty());
        mvc.perform(withCsrf(patch("/api/student/notifications/1/read"), otherStudent))
                .andExpect(status().isNotFound());
        mvc.perform(withCsrf(patch("/api/student/notifications/1/read"), student))
                .andExpect(status().isOk());

        var newSession = signIn(" KATNISS@EXAMPLE.COM ", "/index.html");
        mvc.perform(get("/api/auth/me").session(newSession))
                .andExpect(jsonPath("$.id").value(2));
        mvc.perform(get("/api/student/issues/1").session(newSession))
                .andExpect(status().isForbidden());
    }

    @Test
    void staffQueueKeepsItsDeadlineAndPendingReplyAfterEmailIsReused() throws Exception {
        var staff = signIn("haymitch@example.com", "/staff.html");
        var administrator = signIn("plutarch@example.com", "/administrator.html");

        mvc.perform(withCsrf(put("/api/administrator/issues/1/assignment"), administrator)
                        .contentType("application/json")
                        .content("""
                                {"category":"Maintenance","priority":"High",
                                 "department":"Facilities","staffId":4,"keepPending":false}
                                """))
                .andExpect(status().isOk());
        mvc.perform(withCsrf(post("/api/staff/issues/1/messages"), staff)
                        .contentType("application/json")
                        .content("""
                                {"type":"inquiry","text":"Which entrance is affected?"}
                                """))
                .andExpect(status().isOk());

        mvc.perform(withCsrf(put("/api/administrator/staff/4"), administrator)
                        .contentType("application/json")
                        .content("""
                                {"name":"Haymitch Abernathy","email":"haymitch-renamed@example.com",
                                 "department":"Facilities"}
                                """))
                .andExpect(status().isOk());
        mvc.perform(withCsrf(put("/api/administrator/staff/5"), administrator)
                        .contentType("application/json")
                        .content("""
                                {"name":"Beetee Latier","email":"haymitch@example.com",
                                 "department":"Technology"}
                                """))
                .andExpect(status().isOk());

        mvc.perform(get("/api/staff/issues").session(staff))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(1))
                .andExpect(jsonPath("$[0].assignedStaffId").value(4))
                .andExpect(jsonPath("$[0].waitingForStudent").value(true))
                .andExpect(jsonPath("$[0].responseDueAt").isString());
        var newOwnerOfEmail = signIn("haymitch@example.com", "/staff.html");
        mvc.perform(get("/api/staff/issues").session(newOwnerOfEmail))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
        mvc.perform(get("/api/staff/issues/1").session(newOwnerOfEmail))
                .andExpect(status().isForbidden());
    }

    @Test
    void inactiveAccountIsDeniedAndLogoutClearsSession() throws Exception {
        var staff = signIn("effie@example.com", "/staff.html");
        var administrator = signIn("plutarch@example.com", "/administrator.html");
        mvc.perform(patch("/api/administrator/staff/6/active")
                        .session(administrator).contentType("application/json")
                        .content("{\"active\":false}"))
                .andExpect(status().isForbidden());
        setStaffActive(administrator, false);
        mvc.perform(get("/api/staff/issues").session(staff))
                .andExpect(status().isForbidden());
        var anonymous = new MockHttpSession();
        mvc.perform(withCsrf(post("/login"), anonymous)
                        .param("username", "effie@example.com").param("password", TEST_PASSWORD))
                .andExpect(redirectedUrl("/login.html?error"));
        setStaffActive(administrator, true);
        var signedInAgain = signIn("effie@example.com", "/staff.html");
        mvc.perform(withCsrf(post("/logout"), signedInAgain))
                .andExpect(redirectedUrl("/login.html?logout"));
        assertTrue(signedInAgain.isInvalid());
        mvc.perform(get("/api/auth/me")).andExpect(status().isUnauthorized());
    }

    private void changeEmail(MockHttpSession administrator, long id, String name, String email)
            throws Exception {
        mvc.perform(withCsrf(put("/api/administrator/students/{id}", id), administrator)
                        .contentType("application/json")
                        .content("""
                                {"name":"%s","email":"%s"}
                                """.formatted(name, email)))
                .andExpect(status().isOk());
    }

    private void setStaffActive(MockHttpSession administrator, boolean active) throws Exception {
        mvc.perform(withCsrf(patch("/api/administrator/staff/6/active"), administrator)
                        .contentType("application/json")
                        .content("{\"active\":" + active + "}"))
                .andExpect(status().isOk());
    }

    private MockHttpSession signIn(String email, String destination) throws Exception {
        var result = mvc.perform(withCsrf(post("/login"), new MockHttpSession())
                        .param("username", email).param("password", TEST_PASSWORD))
                .andExpect(redirectedUrl(destination))
                .andReturn();
        return (MockHttpSession) result.getRequest().getSession(false);
    }

    private MockHttpServletRequestBuilder withCsrf(
            MockHttpServletRequestBuilder request, MockHttpSession session) throws Exception {
        var tokenResponse = mvc.perform(get("/api/auth/csrf").session(session))
                .andExpect(status().isOk()).andReturn().getResponse();
        var token = JsonMapper.shared().readTree(tokenResponse.getContentAsString());
        return request.session(session).header(token.path("headerName").asText(), token.path("token").asText());
    }
}
