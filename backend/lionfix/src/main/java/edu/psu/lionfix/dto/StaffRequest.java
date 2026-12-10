package edu.psu.lionfix.dto;

import java.util.Locale;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

// Staff account details received from the administrator.
public record StaffRequest(
        @NotBlank @Size(max = 100) String name,
        @NotBlank @Email @Size(max = 254) String email,
        @NotBlank String department,
        @Size(min = 12, max = 72) String password) {

    public StaffRequest {
        name = name == null ? "" : name.trim();

        email = email == null
                ? ""
                : email.trim().toLowerCase(Locale.ROOT);

        department = department == null ? "" : department.trim();

        // Preserve the password exactly as entered, including spaces.
    }
}