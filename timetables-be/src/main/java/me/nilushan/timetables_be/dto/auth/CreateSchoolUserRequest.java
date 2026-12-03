package me.nilushan.timetables_be.dto.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import me.nilushan.timetables_be.model.enums.UserRole;
import me.nilushan.timetables_be.security.StrongPassword;

public record CreateSchoolUserRequest(
        @NotBlank(message = "email is required")
        @Email(message = "Valid email is required")
        @Size(max = 150)
        String email,

        @NotBlank(message = "fullName is required")
        @Size(max = 150)
        String fullName,

        @NotNull(message = "role is required")
        UserRole role,

        Long teacherId,

        @Size(min = 8, max = 100, message = "Password must be 8-100 characters when supplied")
        @StrongPassword(optional = true)
        String password
) {}
