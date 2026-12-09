package edu.psu.lionfix.dto;

// Requested staff status and optional repair note.
public record StaffStatusRequest(
        String status,
        String resolutionNote) {
}