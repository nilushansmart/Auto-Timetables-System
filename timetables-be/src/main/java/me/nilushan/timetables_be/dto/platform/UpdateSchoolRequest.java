package me.nilushan.timetables_be.dto.platform;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import me.nilushan.timetables_be.model.enums.SchoolType;

public record UpdateSchoolRequest(
        @Size(max = 20)
        String censusNo,

        @NotBlank(message = "School name is required")
        @Size(max = 200)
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
        String timezone
) {}
