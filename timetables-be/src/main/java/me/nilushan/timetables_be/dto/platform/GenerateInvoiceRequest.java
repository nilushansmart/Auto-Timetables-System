package me.nilushan.timetables_be.dto.platform;

import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.LocalDate;

public record GenerateInvoiceRequest(
        @NotNull(message = "periodStart is required")
        LocalDate periodStart,

        @NotNull(message = "periodEnd is required")
        LocalDate periodEnd,

        String planCode,

        BigDecimal amountLkr,

        LocalDate dueDate,

        String notes
) {}
