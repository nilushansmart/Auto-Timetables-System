package me.nilushan.timetables_be.dto.platform;

import me.nilushan.timetables_be.model.enums.InvoiceStatus;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;

public record InvoiceResponse(
        Long id,
        Long schoolId,
        Long subscriptionId,
        String invoiceNo,
        LocalDate periodStart,
        LocalDate periodEnd,
        BigDecimal amountLkr,
        InvoiceStatus status,
        String provider,
        String providerReference,
        LocalDate dueDate,
        OffsetDateTime paidAt,
        String notes,
        OffsetDateTime createdAt
) {}
