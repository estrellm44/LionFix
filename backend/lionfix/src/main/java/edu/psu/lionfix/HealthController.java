package edu.psu.lionfix;

import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

// Check that the backend runs and can read the database.
@RestController
public class HealthController {

    private final JdbcTemplate jdbc;

    public HealthController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping("/api/health")
    public Map<String, String> health() {
        return Map.of("status", "LionFix backend is running");
    }

    @GetMapping("/api/health/database")
    public Map<String, Object> databaseHealth() {
        Integer userCount = jdbc.queryForObject(
                "SELECT COUNT(*) FROM users",
                Integer.class
        );

        return Map.of(
                "status", "Database connected",
                "userCount", userCount
        );
    }
}