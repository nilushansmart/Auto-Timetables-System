package me.nilushan.timetables_be.service;

import me.nilushan.timetables_be.dto.substitution.*;

import java.time.LocalDate;
import java.util.List;

public interface SubstitutionService {
    List<TeacherAbsenceResponse> recordAbsences(RecordAbsenceRequest request);
    List<TeacherAbsenceResponse> listAbsences(LocalDate from, LocalDate to, Long teacherId);
    TeacherAbsenceResponse getAbsence(Long absenceId);
    List<AffectedEntryResponse> getAffectedEntries(Long absenceId);
    TeacherAbsenceResponse updateAbsence(Long absenceId, UpdateAbsenceRequest request);
    void deleteAbsence(Long absenceId);

    List<EntrySuggestionsResponse> getSuggestionsForAbsence(Long absenceId);
    EntrySuggestionsResponse getSuggestionsForEntry(Long absenceId, Long entryId);

    SubstitutionSummaryResponse assignSubstitution(Long absenceId, Long entryId, AssignSubstitutionRequest request);
    void removeSubstitution(Long absenceId, Long entryId);
}
