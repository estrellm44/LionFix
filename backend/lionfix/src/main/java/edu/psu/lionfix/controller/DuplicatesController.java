package edu.psu.lionfix.controller;

import java.util.List;
import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import edu.psu.lionfix.dto.DuplicateRequest;
import edu.psu.lionfix.service.DuplicatesService;

// Handle administrator requests for duplicate detection and review.
@RestController
public class DuplicatesController {

    private final DuplicatesService service;

    public DuplicatesController(DuplicatesService service) {
        this.service = service;
    }

    @PostMapping("/api/administrator/issues/{id}/duplicates")
    public List<Map<String, Object>> findDuplicates(
            @PathVariable("id") long id) {

        return service.findDuplicates(id);
    }

    @PatchMapping(
            "/api/administrator/issues/{id}/duplicates/{candidateId}"
    )
    public Map<String, String> saveDuplicateDecision(
            @PathVariable("id") long id,
            @PathVariable("candidateId") long candidateId,
            @RequestBody DuplicateRequest input) {

        return service.saveDuplicateDecision(id, candidateId, input);
    }

    @ExceptionHandler(DuplicatesService.DuplicateException.class)
    public ResponseEntity<Map<String, String>> handleDuplicateException(
            DuplicatesService.DuplicateException exception) {

        return ResponseEntity
                .status(exception.statusCode())
                .body(Map.of("detail", exception.getMessage()));
    }
}