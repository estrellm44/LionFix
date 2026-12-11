package edu.psu.lionfix.dto;

// Classification and assignment choices received from the administrator.
public record AssignmentRequest(
        String category,
        String priority,
        String department,
        Long staffId,
        boolean keepPending,
        String source) {
}