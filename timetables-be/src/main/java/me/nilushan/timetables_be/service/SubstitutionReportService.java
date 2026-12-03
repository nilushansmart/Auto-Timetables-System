package me.nilushan.timetables_be.service;

import me.nilushan.timetables_be.dto.substitution.SubstitutionFairnessReportResponse;
import me.nilushan.timetables_be.dto.substitution.TeacherAbsenceFrequencyItem;
import me.nilushan.timetables_be.dto.substitution.TeacherMonthlySubstitutionReportItem;

import java.time.LocalDate;
import java.util.List;

public interface SubstitutionReportService {
    List<TeacherMonthlySubstitutionReportItem> getMonthlyReport(Integer year, Integer month);
    SubstitutionFairnessReportResponse getFairnessReport(LocalDate from, LocalDate to);
    List<TeacherAbsenceFrequencyItem> getAbsenceFrequencyReport(LocalDate from, LocalDate to);
}
