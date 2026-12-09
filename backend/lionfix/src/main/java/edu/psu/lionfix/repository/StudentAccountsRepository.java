package edu.psu.lionfix.repository;

import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

// Read and save student account data.
@Repository
public class StudentAccountsRepository {

    private final JdbcTemplate jdbc;

    public StudentAccountsRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Map<String, Object>> findStudents() {
        return jdbc.queryForList("""
                SELECT id, name, email, active
                FROM users
                WHERE role = 'Student'
                ORDER BY name COLLATE NOCASE, id
                """);
    }

    public boolean studentExists(long id) {
        Integer count = jdbc.queryForObject("""
                SELECT COUNT(*)
                FROM users
                WHERE id = ?
                    AND role = 'Student'
                """, Integer.class, id);

        return count != null && count == 1;
    }

    public boolean administratorExists(String email) {
        Integer count = jdbc.queryForObject("""
                SELECT COUNT(*)
                FROM users
                WHERE email = ?
                    AND role = 'Administrator'
                    AND active = 1
                """, Integer.class, email);

        return count != null && count == 1;
    }

    public List<Long> findAccountIdsByEmail(String email) {
        return jdbc.queryForList("""
                SELECT id
                FROM users
                WHERE email = ? COLLATE NOCASE
                """, Long.class, email);
    }

    public long insertStudent(String name, String email) {
        Long id = jdbc.queryForObject("""
                INSERT INTO users (name, email, role, active)
                VALUES (?, ?, 'Student', 1)
                RETURNING id
                """, Long.class, name, email);

        if (id == null) {
            throw new IllegalStateException(
                    "The student account ID was not returned."
            );
        }

        return id;
    }

    public void updateStudent(long id, String name, String email) {
        jdbc.update("""
                UPDATE users
                SET name = ?, email = ?
                WHERE id = ?
                    AND role = 'Student'
                """, name, email, id);
    }

    public void updateActive(long id, boolean active) {
        jdbc.update("""
                UPDATE users
                SET active = ?
                WHERE id = ?
                    AND role = 'Student'
                """, active ? 1 : 0, id);
    }
}