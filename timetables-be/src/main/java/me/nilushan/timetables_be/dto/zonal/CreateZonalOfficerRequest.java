package me.nilushan.timetables_be.dto.zonal;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;

public record CreateZonalOfficerRequest(
        @NotBlank(message = "email is required")
        @Email(message = "Valid email is required")
        @Size(max = 150)
        String email,

        @NotBlank(message = "fullName is required")
        @Size(max = 150)
        String fullName,

        @Size(min = 8, max = 100, message = "Password must be 8-100 characters when supplied")
        String password,

        List<Long> schoolIds,

        @Valid
        List<RegionScopeRequest> regions
) {}
