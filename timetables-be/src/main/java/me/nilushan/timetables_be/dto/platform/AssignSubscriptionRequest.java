package me.nilushan.timetables_be.dto.platform;

import jakarta.validation.constraints.NotBlank;
import me.nilushan.timetables_be.model.enums.SubscriptionStatus;

import java.time.OffsetDateTime;

public record AssignSubscriptionRequest(
        @NotBlank(message = "planCode is required")
        String planCode,
        SubscriptionStatus status,
        OffsetDateTime expiresAt,
        Boolean autoRenew
) {}
