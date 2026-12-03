package me.nilushan.timetables_be.dto.platform;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import me.nilushan.timetables_be.model.enums.SchoolType;

public record CreateSchoolRequest(
        @Size(max = 20, message = "Census number cannot exceed 20 characters")
        String censusNo,

        @NotBlank(message = "School name is required")
        @Size(max = 200, message = "School name cannot exceed 200 characters")
        String name,

        @NotNull(message = "School type is required")
        SchoolType type,

        @Size(max = 50)
        String province,

        @Size(max = 80)
        String zone,

        @Size(max = 50)
        String district,

        @Size(max = 40)
        String timezone,

        String templateCode,

        String planCode,

        Integer trialDays,

        @NotBlank(message = "Initial school admin email is required")
        @Email(message = "Valid admin email is required")
        @Size(max = 150)
        String adminEmail,

        @NotBlank(message = "Initial school admin full name is required")
        @Size(max = 150)
        String adminFullName
) {}
