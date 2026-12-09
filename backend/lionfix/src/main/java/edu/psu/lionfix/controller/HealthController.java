package edu.psu.lionfix.controller;

import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import edu.psu.lionfix.service.HealthService;

// Handle backend and database health requests.
@RestController
public class HealthController {

    private final HealthService service;

    public HealthController(HealthService service) {
        this.service = service;
    }

    @GetMapping("/api/health")
    public Map<String, String> health() {
        return service.getHealth();
    }

    @GetMapping("/api/health/database")
    public Map<String, Object> databaseHealth() {
        return service.getDatabaseHealth();
    }
}