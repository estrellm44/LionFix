package edu.psu.lionfix.dto;

// Safe account information for the website header.
public record CurrentAccountResponse(
        long id,
        String name,
        String email,
        String role,
        String dashboardUrl) {
}