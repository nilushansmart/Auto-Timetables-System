package me.nilushan.timetables_be.dto.platform;

public record MarkInvoicePaidRequest(
        String providerReference,
        Integer extendMonths,
        String notes
) {}
