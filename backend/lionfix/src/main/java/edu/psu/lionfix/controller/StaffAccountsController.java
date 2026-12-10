package edu.psu.lionfix.controller;

import java.util.Map;

import jakarta.validation.Valid;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import edu.psu.lionfix.dto.AccountActiveRequest;
import edu.psu.lionfix.dto.StaffRequest;
import edu.psu.lionfix.service.StaffAccountsService;
import edu.psu.lionfix.dto.StaffAvailabilityRequest;

// Handle administrator requests to manage staff accounts.
@RestController
public class StaffAccountsController {

    private final StaffAccountsService service;

    public StaffAccountsController(StaffAccountsService service) {
        this.service = service;
    }

    @PostMapping("/api/administrator/staff")
    public Map<String, Object> createStaff(
            @Valid @RequestBody StaffRequest input) {

        return service.createStaff(input);
    }

    @PutMapping("/api/administrator/staff/{id}")
    public Map<String, String> updateStaff(
            @PathVariable("id") long id,
            @Valid @RequestBody StaffRequest input) {

        return service.updateStaff(id, input);
    }

    @PatchMapping("/api/administrator/staff/{id}/active")
    public Map<String, String> setStaffActive(
            @PathVariable("id") long id,
            @RequestBody AccountActiveRequest input) {

        return service.setStaffActive(id, input);
    }

    @PatchMapping("/api/administrator/staff/{id}/availability")
    public Map<String, String> setStaffAvailability(
            @PathVariable("id") long id,
            @RequestBody StaffAvailabilityRequest input) {

        return service.setStaffAvailability(id, input);
    }

    @ExceptionHandler(StaffAccountsService.StaffAccountException.class)
    public ResponseEntity<Map<String, String>> handleStaffAccountException(
            StaffAccountsService.StaffAccountException exception) {

        return ResponseEntity
                .status(exception.statusCode())
                .body(Map.of("detail", exception.getMessage()));
    }
}