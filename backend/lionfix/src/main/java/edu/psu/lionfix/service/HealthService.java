package edu.psu.lionfix.service;

import java.util.Map;

import org.springframework.stereotype.Service;

import edu.psu.lionfix.repository.HealthRepository;

// Provide backend and database health information.
@Service
public class HealthService {

    private final HealthRepository repository;

    public HealthService(HealthRepository repository) {
        this.repository = repository;
    }

    public Map<String, String> getHealth() {
        return Map.of("status", "LionFix backend is running");
    }

    public Map<String, Object> getDatabaseHealth() {
        return Map.of(
                "status", "Database connected",
                "userCount", repository.countUsers()
        );
    }
}