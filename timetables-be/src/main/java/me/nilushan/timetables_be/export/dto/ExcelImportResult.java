package me.nilushan.timetables_be.export.dto;

import java.util.List;

public record ExcelImportResult(
        boolean valid,
        int subjectsImported,
        int teachersImported,
        int classesImported,
        int roomsImported,
        int lessonsImported,
        List<ExcelRowError> errors
) {}
