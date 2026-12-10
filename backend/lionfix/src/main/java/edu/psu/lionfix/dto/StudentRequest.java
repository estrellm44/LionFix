package edu.psu.lionfix.dto;

import java.util.Locale;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

// Student account details received from the administrator.
public record StudentRequest(
        @NotBlank @Size(max = 100) String name,
        @NotBlank @Email @Size(max = 254) String email,
        @Size(min = 12, max = 72) String password) {

    public StudentRequest {
        name = name == null ? "" : name.trim();

        email = email == null
                ? ""
                : email.trim().toLowerCase(Locale.ROOT);

        // Preserve the password exactly as entered, including spaces.
    }
}