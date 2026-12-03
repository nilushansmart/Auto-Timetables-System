package me.nilushan.timetables_be.dto.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import me.nilushan.timetables_be.security.StrongPassword;

public record SetupPasswordRequest(
        @NotBlank(message = "Setup token is required")
        String token,

        @NotBlank(message = "New password is required")
        @Size(min = 8, max = 100, message = "Password must be between 8 and 100 characters")
        @StrongPassword
        String newPassword
) {}
