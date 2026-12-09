package edu.psu.lionfix.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

// Verify that the database can be queried.
@Repository
public class HealthRepository {

    private final JdbcTemplate jdbc;

    public HealthRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public int countUsers() {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM users",
                Integer.class
        );

        if (count == null) {
            throw new IllegalStateException(
                    "The database did not return a user count."
            );
        }

        return count;
    }
}