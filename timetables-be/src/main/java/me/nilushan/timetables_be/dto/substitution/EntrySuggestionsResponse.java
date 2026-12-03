package me.nilushan.timetables_be.dto.substitution;

import java.util.List;

public record EntrySuggestionsResponse(
        AffectedEntryResponse entry,
        List<SubstituteCandidateResponse> candidates
) {}
