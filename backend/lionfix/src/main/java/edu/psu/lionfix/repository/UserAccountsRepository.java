package edu.psu.lionfix.repository;

import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

// Load account information needed for authentication.
@Repository
public class UserAccountsRepository {

    private final JdbcTemplate jdbc;

    private static final RowMapper<Account> ACCOUNT_MAPPER = (row, rowNumber) ->
            new Account(
                    row.getLong("id"),
                    row.getString("name"),
                    row.getString("email"),
                    row.getString("password_hash"),
                    row.getString("role"),
                    row.getInt("active") == 1
            );

    public UserAccountsRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record Account(
            long id,
            String name,
            String email,
            String passwordHash,
            String role,
            boolean active) {
    }

    public Optional<Account> findByEmail(String email) {
        return jdbc.query("""
                SELECT id, name, email, password_hash, role, active
                FROM users
                WHERE email = ? COLLATE NOCASE
                """, ACCOUNT_MAPPER, email).stream().findFirst();
    }

    public Optional<Account> findById(long id) {
        return jdbc.query("""
                SELECT id, name, email, password_hash, role, active
                FROM users
                WHERE id = ?
                """, ACCOUNT_MAPPER, id).stream().findFirst();
    }
}
