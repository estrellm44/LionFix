package edu.psu.lionfix.controller;

import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import edu.psu.lionfix.service.AnalyticsService;

// Provide administrator analytics without caching account data.
@RestController
public class AnalyticsController {

    private final AnalyticsService service;

    public AnalyticsController(AnalyticsService service) {
        this.service = service;
    }

    @GetMapping("/api/administrator/analytics")
    public ResponseEntity<Map<String, Object>> getAnalytics() {
        return ResponseEntity.ok()
                .header("Cache-Control", "private, no-store")
                .body(service.getOverview());
    }
}