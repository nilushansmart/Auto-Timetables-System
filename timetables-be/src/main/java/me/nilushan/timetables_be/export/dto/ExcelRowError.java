package me.nilushan.timetables_be.export.dto;

public record ExcelRowError(
        String sheet,
        int rowNumber,
        String field,
        String value,
        String message
) {}
