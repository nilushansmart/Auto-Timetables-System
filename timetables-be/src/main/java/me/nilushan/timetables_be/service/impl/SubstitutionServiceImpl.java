package me.nilushan.timetables_be.service.impl;

import lombok.RequiredArgsConstructor;
import me.nilushan.timetables_be.dto.substitution.*;
import me.nilushan.timetables_be.exception.BadRequestException;
import me.nilushan.timetables_be.exception.ConflictException;
import me.nilushan.timetables_be.exception.ResourceNotFoundException;
import me.nilushan.timetables_be.exception.UnauthorizedException;
import me.nilushan.timetables_be.model.entity.*;
import me.nilushan.timetables_be.model.enums.AvailabilityKind;
import me.nilushan.timetables_be.model.enums.GradeLevel;
import me.nilushan.timetables_be.model.enums.SubstitutionOutcome;
import me.nilushan.timetables_be.model.enums.VersionStatus;
import me.nilushan.timetables_be.repository.*;
import me.nilushan.timetables_be.security.CustomUserDetails;
import me.nilushan.timetables_be.security.TenantContext;
import me.nilushan.timetables_be.service.AuditLogService;
import me.nilushan.timetables_be.service.NotificationService;
import me.nilushan.timetables_be.service.SubstitutionService;
import org.springframework.data.domain.Pageable;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.TextStyle;
import java.time.temporal.TemporalAdjusters;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class SubstitutionServiceImpl implements SubstitutionService {

    private final TeacherAbsenceRepository absenceRepository;
    private final SubstitutionRepository substitutionRepository;
    private final TeacherRepository teacherRepository;
    private final TeacherSubjectRepository teacherSubjectRepository;
    private final TeacherAvailabilityRepository teacherAvailabilityRepository;
    private final TimetableVersionRepository versionRepository;
    private final TimetableEntryRepository entryRepository;
    private final TermRepository termRepository;
    private final LessonRepository lessonRepository;
    private final LessonClassRepository lessonClassRepository;
    private final ClassGroupRepository classGroupRepository;
    private final GradeRepository gradeRepository;
    private final SubjectRepository subjectRepository;
    private final MediumRepository mediumRepository;
    private final RoomRepository roomRepository;
    private final TimeSlotRepository timeSlotRepository;
    private final NotificationService notificationService;
    private final AuditLogService auditLogService;

    @Override
    @Transactional
    public List<TeacherAbsenceResponse> recordAbsences(RecordAbsenceRequest request) {
        Long schoolId = requireSchoolId();
        Teacher teacher = teacherRepository.findBySchoolIdAndId(schoolId, request.teacherId())
                .orElseThrow(() -> new ResourceNotFoundException("Teacher", request.teacherId()));

        List<LocalDate> dates = resolveRequestedDates(request);
        boolean fullDay = request.fullDay() == null || request.fullDay();
        List<Short> normalizedPeriods = normalizePeriods(fullDay, request.periodNos());
        Long currentUserId = getCurrentUserId();
        String reason = trimOrNull(request.reason());

        List<TeacherAbsence> savedAbsences = new ArrayList<>();
        for (LocalDate date : dates) {
            TeacherAbsence absence = absenceRepository
                    .findBySchoolIdAndTeacherIdAndAbsentDate(schoolId, teacher.getId(), date)
                    .orElseGet(() -> TeacherAbsence.builder()
                            .schoolId(schoolId)
                            .teacherId(teacher.getId())
                            .absentDate(date)
                            .createdBy(currentUserId)
                            .build());

            boolean isUpdate = absence.getId() != null;
            absence.setFullDay(fullDay);
            absence.setPeriodNos(normalizedPeriods);
            absence.setReason(reason);
            absence.setUpdatedAt(OffsetDateTime.now());
            TeacherAbsence saved = absenceRepository.save(absence);

            if (isUpdate) {
                pruneInvalidSubstitutionsForEditedAbsence(schoolId, saved);
            }
            savedAbsences.add(saved);

            auditLogService.logCurrent(
                    isUpdate ? "ABSENCE_UPDATED" : "ABSENCE_RECORDED",
                    "teacher_absence",
                    saved.getId(),
                    Map.of(
                            "teacherId", teacher.getId(),
                            "absentDate", saved.getAbsentDate().toString(),
                            "fullDay", fullDay
                    )
            );
        }

        return savedAbsences.stream()
                .map(a -> buildAbsenceResponse(schoolId, a, teacher))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<TeacherAbsenceResponse> listAbsences(LocalDate from, LocalDate to, Long teacherId) {
        Long schoolId = requireSchoolId();
        LocalDate effectiveFrom = from != null ? from : LocalDate.now().minusDays(7);
        LocalDate effectiveTo = to != null ? to : effectiveFrom.plusDays(30);
        if (effectiveTo.isBefore(effectiveFrom)) {
            throw new BadRequestException("'to' date cannot be before 'from' date");
        }

        List<TeacherAbsence> absences = (teacherId != null)
                ? absenceRepository.findBySchoolIdAndTeacherIdAndAbsentDateBetweenOrderByAbsentDateAsc(
                        schoolId, teacherId, effectiveFrom, effectiveTo)
                : absenceRepository.findBySchoolIdAndAbsentDateBetweenOrderByAbsentDateDescTeacherIdAsc(
                        schoolId, effectiveFrom, effectiveTo);

        Map<Long, Teacher> teachersById = teacherRepository.findBySchoolId(schoolId, Pageable.unpaged()).getContent()
                .stream().collect(Collectors.toMap(Teacher::getId, Function.identity()));

        return absences.stream()
                .map(a -> buildAbsenceResponse(schoolId, a, teachersById.get(a.getTeacherId())))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public TeacherAbsenceResponse getAbsence(Long absenceId) {
        Long schoolId = requireSchoolId();
        TeacherAbsence absence = absenceRepository.findBySchoolIdAndId(schoolId, absenceId)
                .orElseThrow(() -> new ResourceNotFoundException("TeacherAbsence", absenceId));
        Teacher teacher = teacherRepository.findBySchoolIdAndId(schoolId, absence.getTeacherId()).orElse(null);
        return buildAbsenceResponse(schoolId, absence, teacher);
    }

    @Override
    @Transactional(readOnly = true)
    public List<AffectedEntryResponse> getAffectedEntries(Long absenceId) {
        Long schoolId = requireSchoolId();
        TeacherAbsence absence = absenceRepository.findBySchoolIdAndId(schoolId, absenceId)
                .orElseThrow(() -> new ResourceNotFoundException("TeacherAbsence", absenceId));
        return computeAffectedEntries(schoolId, absence);
    }

    @Override
    @Transactional
    public TeacherAbsenceResponse updateAbsence(Long absenceId, UpdateAbsenceRequest request) {
        Long schoolId = requireSchoolId();
        TeacherAbsence absence = absenceRepository.findBySchoolIdAndId(schoolId, absenceId)
                .orElseThrow(() -> new ResourceNotFoundException("TeacherAbsence", absenceId));

        boolean fullDay = request.fullDay() != null ? request.fullDay() : Boolean.TRUE.equals(absence.getFullDay());
        List<Short> periods = (request.fullDay() != null || request.periodNos() != null)
                ? normalizePeriods(fullDay, request.periodNos())
                : absence.getPeriodNos();

        absence.setFullDay(fullDay);
        absence.setPeriodNos(periods);
        if (request.reason() != null) {
            absence.setReason(trimOrNull(request.reason()));
        }
        absence.setUpdatedAt(OffsetDateTime.now());
        TeacherAbsence saved = absenceRepository.save(absence);

        pruneInvalidSubstitutionsForEditedAbsence(schoolId, saved);

        auditLogService.logCurrent("ABSENCE_UPDATED", "teacher_absence", saved.getId(), Map.of(
                "teacherId", saved.getTeacherId(),
                "absentDate", saved.getAbsentDate().toString(),
                "fullDay", fullDay
        ));

        Teacher teacher = teacherRepository.findBySchoolIdAndId(schoolId, saved.getTeacherId()).orElse(null);
        return buildAbsenceResponse(schoolId, saved, teacher);
    }

    @Override
    @Transactional
    public void deleteAbsence(Long absenceId) {
        Long schoolId = requireSchoolId();
        TeacherAbsence absence = absenceRepository.findBySchoolIdAndId(schoolId, absenceId)
                .orElseThrow(() -> new ResourceNotFoundException("TeacherAbsence", absenceId));

        List<Substitution> existingSubs = substitutionRepository.findBySchoolIdAndAbsenceId(schoolId, absenceId);
        Map<Long, Teacher> teachersById = teacherRepository.findBySchoolId(schoolId, Pageable.unpaged()).getContent()
                .stream().collect(Collectors.toMap(Teacher::getId, Function.identity()));

        for (Substitution sub : existingSubs) {
            if (sub.getOutcome() == SubstitutionOutcome.ASSIGNED && sub.getSubstituteTeacherId() != null) {
                Teacher oldSub = teachersById.get(sub.getSubstituteTeacherId());
                if (oldSub != null) {
                    notificationService.notifyTeacher(
                            schoolId,
                            oldSub,
                            "SUBSTITUTION_REMOVED",
                            "Substitution Duty Cancelled",
                            "Your substitution duty on " + absence.getAbsentDate() + " was removed because the absence record was deleted.",
                            "substitution",
                            sub.getId()
                    );
                }
            }
        }

        substitutionRepository.deleteByAbsenceId(absenceId);
        absenceRepository.delete(absence);

        auditLogService.logCurrent("ABSENCE_DELETED", "teacher_absence", absenceId, Map.of(
                "teacherId", absence.getTeacherId(),
                "absentDate", absence.getAbsentDate().toString()
        ));
    }

    @Override
    @Transactional(readOnly = true)
    public List<EntrySuggestionsResponse> getSuggestionsForAbsence(Long absenceId) {
        Long schoolId = requireSchoolId();
        TeacherAbsence absence = absenceRepository.findBySchoolIdAndId(schoolId, absenceId)
                .orElseThrow(() -> new ResourceNotFoundException("TeacherAbsence", absenceId));

        List<AffectedEntryResponse> affected = computeAffectedEntries(schoolId, absence);
        if (affected.isEmpty()) {
            return List.of();
        }

        SuggestionContext ctx = buildSuggestionContext(schoolId, absence);
        return affected.stream()
                .map(entry -> new EntrySuggestionsResponse(entry, rankCandidatesForEntry(entry, absence, ctx)))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public EntrySuggestionsResponse getSuggestionsForEntry(Long absenceId, Long entryId) {
        Long schoolId = requireSchoolId();
        TeacherAbsence absence = absenceRepository.findBySchoolIdAndId(schoolId, absenceId)
                .orElseThrow(() -> new ResourceNotFoundException("TeacherAbsence", absenceId));

        AffectedEntryResponse target = computeAffectedEntries(schoolId, absence).stream()
                .filter(e -> e.timetableEntryId().equals(entryId))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Affected published timetable entry " + entryId + " for absence " + absenceId));

        SuggestionContext ctx = buildSuggestionContext(schoolId, absence);
        return new EntrySuggestionsResponse(target, rankCandidatesForEntry(target, absence, ctx));
    }

    @Override
    @Transactional
    public SubstitutionSummaryResponse assignSubstitution(Long absenceId, Long entryId, AssignSubstitutionRequest request) {
        Long schoolId = requireSchoolId();
        TeacherAbsence absence = absenceRepository.findBySchoolIdAndId(schoolId, absenceId)
                .orElseThrow(() -> new ResourceNotFoundException("TeacherAbsence", absenceId));

        AffectedEntryResponse affectedEntry = computeAffectedEntries(schoolId, absence).stream()
                .filter(e -> e.timetableEntryId().equals(entryId))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException(
                        "TimetableEntry " + entryId + " is not an affected published entry for absence " + absenceId));

        SubstitutionOutcome outcome = request.outcome();
        Long substituteTeacherId = null;
        Teacher newSubTeacher = null;
        Long mergedIntoEntryId = null;

        if (outcome == SubstitutionOutcome.ASSIGNED) {
            if (request.substituteTeacherId() == null) {
                throw new BadRequestException("substituteTeacherId is required when outcome is ASSIGNED");
            }
            if (request.substituteTeacherId().equals(absence.getTeacherId())) {
                throw new BadRequestException("Substitute teacher cannot be the same as the absent teacher");
            }
            newSubTeacher = teacherRepository.findBySchoolIdAndId(schoolId, request.substituteTeacherId())
                    .orElseThrow(() -> new ResourceNotFoundException("Teacher", request.substituteTeacherId()));
            if (!Boolean.TRUE.equals(newSubTeacher.getActive())) {
                throw new BadRequestException("Substitute teacher is inactive");
            }
            substituteTeacherId = newSubTeacher.getId();

            verifySubstituteAvailabilityOrThrowConflict(
                    schoolId, absence, affectedEntry, substituteTeacherId, absenceId, entryId);
        } else {
            if (request.substituteTeacherId() != null) {
                throw new BadRequestException("substituteTeacherId must be omitted/null when outcome is " + outcome);
            }
            if (outcome == SubstitutionOutcome.MERGE_CLASSES && request.mergedIntoEntryId() != null) {
                TimetableEntry targetMerge = entryRepository.findById(request.mergedIntoEntryId())
                        .filter(e -> e.getSchoolId().equals(schoolId)
                                && e.getVersionId().equals(affectedEntry.versionId())
                                && e.getTimeSlotId().equals(affectedEntry.timeSlotId()))
                        .orElseThrow(() -> new BadRequestException(
                                "mergedIntoEntryId must refer to a published entry in the same school, version and time slot"));
                mergedIntoEntryId = targetMerge.getId();
            }
        }

        Substitution existing = substitutionRepository
                .findBySchoolIdAndAbsenceIdAndTimetableEntryId(schoolId, absenceId, entryId)
                .orElse(null);

        Long previousSubTeacherId = existing != null ? existing.getSubstituteTeacherId() : null;
        boolean wasAssigned = existing != null && existing.getOutcome() == SubstitutionOutcome.ASSIGNED;

        OffsetDateTime now = OffsetDateTime.now();
        Substitution entity = (existing != null)
                ? existing
                : Substitution.builder()
                        .schoolId(schoolId)
                        .absenceId(absenceId)
                        .timetableEntryId(entryId)
                        .build();

        entity.setOutcome(outcome);
        entity.setSubstituteTeacherId(substituteTeacherId);
        entity.setMergedIntoEntryId(mergedIntoEntryId);
        entity.setNotes(trimOrNull(request.notes()));
        entity.setAssignedBy(getCurrentUserId());
        entity.setAssignedAt(now);
        entity.setUpdatedAt(now);

        Substitution saved = substitutionRepository.save(entity);

        // Notify old substitute if replaced or switched to FREE_PERIOD/MERGE_CLASSES
        if (wasAssigned && previousSubTeacherId != null && !Objects.equals(previousSubTeacherId, substituteTeacherId)) {
            teacherRepository.findBySchoolIdAndId(schoolId, previousSubTeacherId).ifPresent(oldTeacher ->
                    notificationService.notifyTeacher(
                            schoolId,
                            oldTeacher,
                            "SUBSTITUTION_UPDATED",
                            "Substitution Reassigned",
                            "You are no longer covering " + formatLessonSummary(affectedEntry, absence.getAbsentDate()) + ".",
                            "substitution",
                            saved.getId()
                    )
            );
        }

        // Notify newly assigned substitute
        if (outcome == SubstitutionOutcome.ASSIGNED && newSubTeacher != null
                && !Objects.equals(previousSubTeacherId, substituteTeacherId)) {
            String message = formatCoverMessage(affectedEntry, absence.getAbsentDate());
            notificationService.notifyTeacher(
                    schoolId,
                    newSubTeacher,
                    "SUBSTITUTION_ASSIGNED",
                    "New Substitution Duty",
                    message,
                    "substitution",
                    saved.getId()
            );
        }

        auditLogService.logCurrent(
                existing != null ? "SUBSTITUTION_UPDATED" : "SUBSTITUTION_ASSIGNED",
                "substitution",
                saved.getId(),
                Map.of(
                        "absenceId", absenceId,
                        "timetableEntryId", entryId,
                        "outcome", outcome.name(),
                        "substituteTeacherId", substituteTeacherId != null ? substituteTeacherId : 0L
                )
        );

        return new SubstitutionSummaryResponse(
                saved.getId(),
                saved.getAbsenceId(),
                saved.getTimetableEntryId(),
                saved.getOutcome(),
                saved.getSubstituteTeacherId(),
                newSubTeacher != null ? newSubTeacher.getFullName() : null,
                newSubTeacher != null ? newSubTeacher.getShortCode() : null,
                saved.getMergedIntoEntryId(),
                saved.getNotes(),
                saved.getAssignedBy(),
                saved.getAssignedAt()
        );
    }

    @Override
    @Transactional
    public void removeSubstitution(Long absenceId, Long entryId) {
        Long schoolId = requireSchoolId();
        TeacherAbsence absence = absenceRepository.findBySchoolIdAndId(schoolId, absenceId)
                .orElseThrow(() -> new ResourceNotFoundException("TeacherAbsence", absenceId));

        Substitution existing = substitutionRepository
                .findBySchoolIdAndAbsenceIdAndTimetableEntryId(schoolId, absenceId, entryId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Substitution not found for absence=" + absenceId + ", entry=" + entryId));

        if (existing.getOutcome() == SubstitutionOutcome.ASSIGNED && existing.getSubstituteTeacherId() != null) {
            Teacher prevTeacher = teacherRepository.findBySchoolIdAndId(schoolId, existing.getSubstituteTeacherId()).orElse(null);
            if (prevTeacher != null) {
                notificationService.notifyTeacher(
                        schoolId,
                        prevTeacher,
                        "SUBSTITUTION_REMOVED",
                        "Substitution Duty Removed",
                        "Your substitution assignment on " + absence.getAbsentDate() + " has been removed.",
                        "substitution",
                        existing.getId()
                );
            }
        }

        substitutionRepository.delete(existing);
        auditLogService.logCurrent("SUBSTITUTION_REMOVED", "substitution", existing.getId(), Map.of(
                "absenceId", absenceId,
                "timetableEntryId", entryId
        ));
    }

    private void verifySubstituteAvailabilityOrThrowConflict(
            Long schoolId,
            TeacherAbsence absence,
            AffectedEntryResponse entry,
            Long substituteTeacherId,
            Long currentAbsenceId,
            Long currentEntryId) {

        LocalDate absentDate = absence.getAbsentDate();

        // 1. Check if substitute teacher is themselves absent on that date/period
        absenceRepository.findBySchoolIdAndTeacherIdAndAbsentDate(schoolId, substituteTeacherId, absentDate)
                .ifPresent(subAbsence -> {
                    if (isPeriodCoveredByAbsence(subAbsence, entry.periodNo())) {
                        throw new ConflictException(
                                "Teacher " + substituteTeacherId + " is marked absent on " + absentDate
                                        + " during period " + entry.periodNo());
                    }
                });

        // 2. Check teacher_availability UNAVAILABLE mark on that time slot
        teacherAvailabilityRepository.findByIdTeacherIdAndIdTimeSlotId(substituteTeacherId, entry.timeSlotId())
                .ifPresent(avail -> {
                    if (avail.getKind() == AvailabilityKind.UNAVAILABLE) {
                        throw new ConflictException(
                                "Teacher " + substituteTeacherId + " is marked UNAVAILABLE in period " + entry.periodNo());
                    }
                });

        // 3. Check if substitute teacher has a regular published lesson in that exact time slot
        List<TimetableEntry> regularLessons = entryRepository.findByVersionIdAndTimeSlotIdAndTeacherId(
                entry.versionId(), entry.timeSlotId(), substituteTeacherId);
        if (!regularLessons.isEmpty()) {
            throw new ConflictException(
                    "Teacher " + substituteTeacherId + " already has a scheduled class in period " + entry.periodNo());
        }

        // 4. Check if substitute teacher already has another ASSIGNED substitution in that exact slot on absentDate
        List<Substitution> sameDayDuties = substitutionRepository.findDutiesForTeacherOnDate(
                schoolId, substituteTeacherId, absentDate, SubstitutionOutcome.ASSIGNED);
        if (!sameDayDuties.isEmpty()) {
            Map<Long, TimetableEntry> slotEntries = entryRepository.findByVersionIdAndTimeSlotId(
                    entry.versionId(), entry.timeSlotId()).stream()
                    .collect(Collectors.toMap(TimetableEntry::getId, Function.identity()));

            for (Substitution duty : sameDayDuties) {
                boolean sameAssignment = duty.getAbsenceId().equals(currentAbsenceId)
                        && duty.getTimetableEntryId().equals(currentEntryId);
                if (!sameAssignment && slotEntries.containsKey(duty.getTimetableEntryId())) {
                    throw new ConflictException(
                            "Teacher " + substituteTeacherId + " is already assigned another substitution on "
                                    + absentDate + " period " + entry.periodNo());
                }
            }
        }
    }

    private void pruneInvalidSubstitutionsForEditedAbsence(Long schoolId, TeacherAbsence absence) {
        List<Substitution> subs = substitutionRepository.findBySchoolIdAndAbsenceId(schoolId, absence.getId());
        if (subs.isEmpty() || Boolean.TRUE.equals(absence.getFullDay())) {
            return;
        }
        Set<Short> allowedPeriods = absence.getPeriodNos() != null
                ? new HashSet<>(absence.getPeriodNos())
                : Set.of();

        Map<Long, TimeSlot> slotsById = timeSlotRepository.findBySchoolIdOrderByDayOfWeekAscPeriodNoAsc(schoolId)
                .stream().collect(Collectors.toMap(TimeSlot::getId, Function.identity()));

        for (Substitution sub : subs) {
            TimetableEntry entry = entryRepository.findById(sub.getTimetableEntryId()).orElse(null);
            TimeSlot slot = entry != null ? slotsById.get(entry.getTimeSlotId()) : null;
            if (slot == null || !allowedPeriods.contains(slot.getPeriodNo())) {
                if (sub.getOutcome() == SubstitutionOutcome.ASSIGNED && sub.getSubstituteTeacherId() != null) {
                    teacherRepository.findBySchoolIdAndId(schoolId, sub.getSubstituteTeacherId()).ifPresent(t ->
                            notificationService.notifyTeacher(
                                    schoolId,
                                    t,
                                    "SUBSTITUTION_REMOVED",
                                    "Substitution Duty Cancelled",
                                    "The absence periods on " + absence.getAbsentDate() + " changed; your cover duty is no longer needed.",
                                    "substitution",
                                    sub.getId()
                            )
                    );
                }
                substitutionRepository.delete(sub);
            }
        }
    }

    private TeacherAbsenceResponse buildAbsenceResponse(Long schoolId, TeacherAbsence absence, Teacher teacher) {
        List<AffectedEntryResponse> affected = computeAffectedEntries(schoolId, absence);
        int coveredCount = (int) affected.stream().filter(e -> e.substitution() != null).count();

        return new TeacherAbsenceResponse(
                absence.getId(),
                absence.getSchoolId(),
                absence.getTeacherId(),
                teacher != null ? teacher.getFullName() : null,
                teacher != null ? teacher.getShortCode() : null,
                absence.getAbsentDate(),
                absence.getFullDay(),
                absence.getPeriodNos(),
                absence.getReason(),
                absence.getCreatedBy(),
                absence.getCreatedAt(),
                affected.size(),
                coveredCount,
                affected
        );
    }

    private List<AffectedEntryResponse> computeAffectedEntries(Long schoolId, TeacherAbsence absence) {
        Optional<TimetableVersion> publishedOpt = findPublishedVersionForDate(schoolId, absence.getAbsentDate());
        if (publishedOpt.isEmpty()) {
            return List.of();
        }
        TimetableVersion version = publishedOpt.get();
        short targetDayOfWeek = (short) absence.getAbsentDate().getDayOfWeek().getValue();

        List<Lesson> teacherLessons = lessonRepository.findBySchoolIdAndTeacherId(schoolId, absence.getTeacherId());
        if (teacherLessons.isEmpty()) {
            return List.of();
        }
        Map<Long, Lesson> lessonsById = teacherLessons.stream()
                .collect(Collectors.toMap(Lesson::getId, Function.identity()));

        Map<Long, TimeSlot> slotsById = timeSlotRepository.findBySchoolIdOrderByDayOfWeekAscPeriodNoAsc(schoolId)
                .stream().collect(Collectors.toMap(TimeSlot::getId, Function.identity()));

        List<TimetableEntry> affectedRaw = entryRepository.findByVersionId(version.getId()).stream()
                .filter(e -> lessonsById.containsKey(e.getLessonId()))
                .filter(e -> {
                    TimeSlot ts = slotsById.get(e.getTimeSlotId());
                    return ts != null
                            && ts.getDayOfWeek().equals(targetDayOfWeek)
                            && isPeriodCoveredByAbsence(absence, ts.getPeriodNo());
                })
                .toList();

        if (affectedRaw.isEmpty()) {
            return List.of();
        }

        Map<Long, Subject> subjectsById = subjectRepository.findBySchoolIdOrderByCodeAsc(schoolId)
                .stream().collect(Collectors.toMap(Subject::getId, Function.identity()));
        Map<Long, Room> roomsById = roomRepository.findBySchoolIdOrderByTypeAscNameAsc(schoolId)
                .stream().collect(Collectors.toMap(Room::getId, Function.identity()));
        Map<Long, ClassGroup> classesById = classGroupRepository.findBySchoolId(schoolId, Pageable.unpaged())
                .getContent().stream().collect(Collectors.toMap(ClassGroup::getId, Function.identity()));

        List<Long> affectedLessonIds = affectedRaw.stream().map(TimetableEntry::getLessonId).distinct().toList();
        Map<Long, List<String>> classNamesByLesson = lessonClassRepository.findByIdLessonIdIn(affectedLessonIds)
                .stream()
                .collect(Collectors.groupingBy(
                        lc -> lc.getId().getLessonId(),
                        Collectors.mapping(
                                lc -> Optional.ofNullable(classesById.get(lc.getId().getClassGroupId()))
                                        .map(ClassGroup::getName)
                                        .orElse("Class#" + lc.getId().getClassGroupId()),
                                Collectors.toList()
                        )
                ));

        Map<Long, Substitution> subsByEntryId = substitutionRepository.findBySchoolIdAndAbsenceId(schoolId, absence.getId())
                .stream().collect(Collectors.toMap(Substitution::getTimetableEntryId, Function.identity(), (a, b) -> b));
        Map<Long, Teacher> teachersById = teacherRepository.findBySchoolId(schoolId, Pageable.unpaged()).getContent()
                .stream().collect(Collectors.toMap(Teacher::getId, Function.identity()));

        return affectedRaw.stream()
                .map(entry -> {
                    Lesson lesson = lessonsById.get(entry.getLessonId());
                    TimeSlot ts = slotsById.get(entry.getTimeSlotId());
                    Subject subject = subjectsById.get(lesson.getSubjectId());
                    Room room = entry.getRoomId() != null ? roomsById.get(entry.getRoomId()) : null;
                    Substitution sub = subsByEntryId.get(entry.getId());
                    SubstitutionSummaryResponse subDto = null;
                    if (sub != null) {
                        Teacher subTeacher = sub.getSubstituteTeacherId() != null
                                ? teachersById.get(sub.getSubstituteTeacherId())
                                : null;
                        subDto = new SubstitutionSummaryResponse(
                                sub.getId(),
                                sub.getAbsenceId(),
                                sub.getTimetableEntryId(),
                                sub.getOutcome(),
                                sub.getSubstituteTeacherId(),
                                subTeacher != null ? subTeacher.getFullName() : null,
                                subTeacher != null ? subTeacher.getShortCode() : null,
                                sub.getMergedIntoEntryId(),
                                sub.getNotes(),
                                sub.getAssignedBy(),
                                sub.getAssignedAt()
                        );
                    }
                    List<String> cNames = new ArrayList<>(classNamesByLesson.getOrDefault(lesson.getId(), List.of()));
                    Collections.sort(cNames);
                    return new AffectedEntryResponse(
                            entry.getId(),
                            entry.getVersionId(),
                            lesson.getId(),
                            ts.getId(),
                            ts.getDayOfWeek(),
                            ts.getPeriodNo(),
                            ts.getStartTime(),
                            ts.getEndTime(),
                            subject != null ? subject.getId() : lesson.getSubjectId(),
                            subject != null ? subject.getCode() : null,
                            subject != null ? subject.getNameEn() : null,
                            subject != null ? subject.getNameSi() : null,
                            subject != null ? subject.getNameTa() : null,
                            cNames,
                            room != null ? room.getId() : entry.getRoomId(),
                            room != null ? room.getName() : null,
                            subDto
                    );
                })
                .sorted(Comparator.comparing(AffectedEntryResponse::periodNo))
                .toList();
    }

    private SuggestionContext buildSuggestionContext(Long schoolId, TeacherAbsence absence) {
        LocalDate date = absence.getAbsentDate();
        Optional<TimetableVersion> publishedOpt = findPublishedVersionForDate(schoolId, date);
        List<Teacher> activeTeachers = teacherRepository.findBySchoolIdAndActiveTrueOrderByFullNameAsc(schoolId);
        List<Long> teacherIds = activeTeachers.stream().map(Teacher::getId).toList();

        List<TeacherAbsence> dayAbsences = absenceRepository.findBySchoolIdAndAbsentDate(schoolId, date);
        Map<Long, TeacherAbsence> absenceByTeacher = dayAbsences.stream()
                .collect(Collectors.toMap(TeacherAbsence::getTeacherId, Function.identity(), (a, b) -> a));

        Map<Long, List<TeacherSubject>> qualificationsByTeacher = teacherIds.isEmpty()
                ? Map.of()
                : teacherSubjectRepository.findByIdTeacherIdIn(teacherIds).stream()
                        .collect(Collectors.groupingBy(ts -> ts.getId().getTeacherId()));

        List<Lesson> allLessons = lessonRepository.findBySchoolId(schoolId, Pageable.unpaged()).getContent();
        Map<Long, Lesson> lessonsById = allLessons.stream()
                .collect(Collectors.toMap(Lesson::getId, Function.identity()));

        List<Long> allLessonIds = allLessons.stream().map(Lesson::getId).toList();
        Map<Long, List<Long>> classIdsByLesson = allLessonIds.isEmpty()
                ? Map.of()
                : lessonClassRepository.findByIdLessonIdIn(allLessonIds).stream()
                        .collect(Collectors.groupingBy(
                                lc -> lc.getId().getLessonId(),
                                Collectors.mapping(lc -> lc.getId().getClassGroupId(), Collectors.toList())
                        ));

        Map<Long, ClassGroup> classesById = classGroupRepository.findBySchoolId(schoolId, Pageable.unpaged())
                .getContent().stream().collect(Collectors.toMap(ClassGroup::getId, Function.identity()));
        Map<Long, Grade> gradesById = gradeRepository.findBySchoolIdOrderByGradeNoAsc(schoolId)
                .stream().collect(Collectors.toMap(Grade::getId, Function.identity()));
        Map<Long, Subject> subjectsById = subjectRepository.findBySchoolIdOrderByCodeAsc(schoolId)
                .stream().collect(Collectors.toMap(Subject::getId, Function.identity()));
        Map<Short, Medium> mediumsById = mediumRepository.findAll()
                .stream().collect(Collectors.toMap(Medium::getId, Function.identity()));
        Map<Long, TimeSlot> slotsById = timeSlotRepository.findBySchoolIdOrderByDayOfWeekAscPeriodNoAsc(schoolId)
                .stream().collect(Collectors.toMap(TimeSlot::getId, Function.identity()));

        Map<Long, Set<Long>> busySlotsByTeacher = new HashMap<>();
        Map<Long, Integer> weeklyPublishedLoadByTeacher = new HashMap<>();
        Map<Long, Integer> dailyPublishedLoadByTeacher = new HashMap<>();
        Map<Long, Set<Long>> taughtClassIdsByTeacher = new HashMap<>();
        Map<Long, Set<Long>> taughtGradeIdsByTeacher = new HashMap<>();
        Map<Long, Set<GradeLevel>> taughtLevelsByTeacher = new HashMap<>();
        Map<Long, Long> entryToSlotId = new HashMap<>();

        short targetDayOfWeek = (short) date.getDayOfWeek().getValue();
        if (publishedOpt.isPresent()) {
            for (TimetableEntry te : entryRepository.findByVersionId(publishedOpt.get().getId())) {
                entryToSlotId.put(te.getId(), te.getTimeSlotId());
                Lesson lesson = lessonsById.get(te.getLessonId());
                if (lesson == null) continue;
                Long tId = lesson.getTeacherId();

                busySlotsByTeacher.computeIfAbsent(tId, k -> new HashSet<>()).add(te.getTimeSlotId());
                weeklyPublishedLoadByTeacher.merge(tId, 1, Integer::sum);

                TimeSlot slot = slotsById.get(te.getTimeSlotId());
                if (slot != null && slot.getDayOfWeek().equals(targetDayOfWeek)) {
                    dailyPublishedLoadByTeacher.merge(tId, 1, Integer::sum);
                }

                for (Long classId : classIdsByLesson.getOrDefault(lesson.getId(), List.of())) {
                    taughtClassIdsByTeacher.computeIfAbsent(tId, k -> new HashSet<>()).add(classId);
                    ClassGroup cg = classesById.get(classId);
                    if (cg != null) {
                        taughtGradeIdsByTeacher.computeIfAbsent(tId, k -> new HashSet<>()).add(cg.getGradeId());
                        Grade grade = gradesById.get(cg.getGradeId());
                        if (grade != null) {
                            taughtLevelsByTeacher.computeIfAbsent(tId, k -> new HashSet<>()).add(grade.getLevel());
                        }
                    }
                }
            }
        }

        // Track substitutions already assigned on absentDate (by slot), in this week, and in past 30 days
        LocalDate weekStart = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDate weekEnd = weekStart.plusDays(6);
        LocalDate monthWindowStart = date.minusDays(30);

        List<Substitution> recentSubs = substitutionRepository.findBySchoolIdAndAbsentDateBetween(
                schoolId, monthWindowStart, weekEnd);
        Map<Long, TeacherAbsence> recentAbsencesById = absenceRepository
                .findBySchoolIdAndAbsentDateBetweenOrderByAbsentDateDescTeacherIdAsc(schoolId, monthWindowStart, weekEnd)
                .stream().collect(Collectors.toMap(TeacherAbsence::getId, Function.identity()));

        Map<Long, Set<Long>> busySubSlotsTodayByTeacher = new HashMap<>();
        Map<Long, Integer> weeklySubCountByTeacher = new HashMap<>();
        Map<Long, Integer> dailySubCountByTeacher = new HashMap<>();
        Map<Long, Integer> recentSubCountByTeacher = new HashMap<>();

        for (Substitution sub : recentSubs) {
            if (sub.getOutcome() != SubstitutionOutcome.ASSIGNED || sub.getSubstituteTeacherId() == null) {
                continue;
            }
            Long subTId = sub.getSubstituteTeacherId();
            TeacherAbsence subAbs = recentAbsencesById.get(sub.getAbsenceId());
            if (subAbs == null) continue;
            LocalDate subDate = subAbs.getAbsentDate();

            if (!subDate.isBefore(monthWindowStart) && !subDate.isAfter(date)) {
                recentSubCountByTeacher.merge(subTId, 1, Integer::sum);
            }
            if (!subDate.isBefore(weekStart) && !subDate.isAfter(weekEnd)) {
                weeklySubCountByTeacher.merge(subTId, 1, Integer::sum);
            }
            if (subDate.equals(date)) {
                dailySubCountByTeacher.merge(subTId, 1, Integer::sum);
                Long slotId = entryToSlotId.get(sub.getTimetableEntryId());
                if (slotId != null) {
                    busySubSlotsTodayByTeacher.computeIfAbsent(subTId, k -> new HashSet<>()).add(slotId);
                }
            }
        }

        return new SuggestionContext(
                activeTeachers,
                absenceByTeacher,
                qualificationsByTeacher,
                lessonsById,
                classIdsByLesson,
                classesById,
                gradesById,
                subjectsById,
                mediumsById,
                busySlotsByTeacher,
                busySubSlotsTodayByTeacher,
                weeklyPublishedLoadByTeacher,
                dailyPublishedLoadByTeacher,
                weeklySubCountByTeacher,
                dailySubCountByTeacher,
                recentSubCountByTeacher,
                taughtClassIdsByTeacher,
                taughtGradeIdsByTeacher,
                taughtLevelsByTeacher
        );
    }

    private List<SubstituteCandidateResponse> rankCandidatesForEntry(
            AffectedEntryResponse entry,
            TeacherAbsence absence,
            SuggestionContext ctx) {

        List<Long> targetClassIds = ctx.classIdsByLesson().getOrDefault(entry.lessonId(), List.of());
        Set<Short> targetMediumIds = new HashSet<>();
        Set<Long> targetGradeIds = new HashSet<>();
        Set<GradeLevel> targetLevels = new HashSet<>();
        for (Long cid : targetClassIds) {
            ClassGroup cg = ctx.classesById().get(cid);
            if (cg != null) {
                targetMediumIds.add(cg.getMediumId());
                targetGradeIds.add(cg.getGradeId());
                Grade grade = ctx.gradesById().get(cg.getGradeId());
                if (grade != null) {
                    targetLevels.add(grade.getLevel());
                }
            }
        }

        List<Long> candidateIds = ctx.activeTeachers().stream().map(Teacher::getId).toList();
        Map<Long, AvailabilityKind> slotAvailByTeacher = candidateIds.isEmpty()
                ? Map.of()
                : teacherAvailabilityRepository.findByIdTeacherIdInAndIdTimeSlotId(candidateIds, entry.timeSlotId())
                        .stream()
                        .collect(Collectors.toMap(
                                a -> a.getId().getTeacherId(),
                                TeacherAvailability::getKind,
                                (a, b) -> a
                        ));

        Subject subject = ctx.subjectsById().get(entry.subjectId());
        String subjectLabel = subject != null ? subject.getNameEn() : "this subject";

        List<SubstituteCandidateResponse> candidates = new ArrayList<>();
        for (Teacher teacher : ctx.activeTeachers()) {
            Long tId = teacher.getId();
            if (tId.equals(absence.getTeacherId())) {
                continue;
            }
            TeacherAbsence candidateAbsence = ctx.absenceByTeacher().get(tId);
            if (candidateAbsence != null && isPeriodCoveredByAbsence(candidateAbsence, entry.periodNo())) {
                continue;
            }
            if (ctx.busySlotsByTeacher().getOrDefault(tId, Set.of()).contains(entry.timeSlotId())) {
                continue;
            }
            if (ctx.busySubSlotsTodayByTeacher().getOrDefault(tId, Set.of()).contains(entry.timeSlotId())) {
                continue;
            }
            AvailabilityKind avail = slotAvailByTeacher.get(tId);
            if (avail == AvailabilityKind.UNAVAILABLE) {
                continue;
            }

            List<String> reasons = new ArrayList<>();
            int score = 0;

            List<TeacherSubject> teacherQuals = ctx.qualificationsByTeacher().getOrDefault(tId, List.of());
            boolean subjectMatch = teacherQuals.stream()
                    .anyMatch(q -> q.getId().getSubjectId().equals(entry.subjectId()));
            boolean mediumMatched = teacherQuals.stream()
                    .anyMatch(q -> q.getId().getSubjectId().equals(entry.subjectId())
                            && (targetMediumIds.isEmpty() || targetMediumIds.contains(q.getId().getMediumId())));

            if (mediumMatched) {
                score += 50;
                String mediumsStr = targetMediumIds.stream()
                        .map(mId -> Optional.ofNullable(ctx.mediumsById().get(mId)).map(Medium::getCode).orElse(""))
                        .filter(s -> !s.isBlank())
                        .collect(Collectors.joining("/"));
                reasons.add(mediumsStr.isBlank()
                        ? "Qualified for " + subjectLabel
                        : "Qualified for " + subjectLabel + " (" + mediumsStr + " medium)");
            } else if (subjectMatch) {
                score += 20;
                reasons.add("Qualified for " + subjectLabel + " (different medium)");
            } else {
                reasons.add("Fallback: free teacher available in slot");
            }

            boolean teachesSameClass = targetClassIds.stream()
                    .anyMatch(cid -> ctx.taughtClassIdsByTeacher().getOrDefault(tId, Set.of()).contains(cid));
            if (teachesSameClass) {
                score += 25;
                reasons.add("Already teaches " + String.join("/", entry.classNames()));
            }

            boolean teachesSameGrade = targetGradeIds.stream()
                    .anyMatch(gid -> ctx.taughtGradeIdsByTeacher().getOrDefault(tId, Set.of()).contains(gid));
            boolean teachesSameLevel = targetLevels.stream()
                    .anyMatch(lvl -> ctx.taughtLevelsByTeacher().getOrDefault(tId, Set.of()).contains(lvl));
            if (teachesSameGrade) {
                score += 20;
                reasons.add("Teaches the same grade");
            } else if (teachesSameLevel) {
                score += 15;
                reasons.add("Teaches the same grade level");
            }

            int weeklyLoad = ctx.weeklyPublishedLoadByTeacher().getOrDefault(tId, 0)
                    + ctx.weeklySubCountByTeacher().getOrDefault(tId, 0);
            int dailyLoad = ctx.dailyPublishedLoadByTeacher().getOrDefault(tId, 0)
                    + ctx.dailySubCountByTeacher().getOrDefault(tId, 0);
            int recentSubs = ctx.recentSubCountByTeacher().getOrDefault(tId, 0);

            int loadScore = Math.max(0, 35 - weeklyLoad);
            int fairnessScore = Math.max(0, 20 - recentSubs * 4);
            score += loadScore + fairnessScore;
            reasons.add("Current weekly load: " + weeklyLoad + " periods (today: " + dailyLoad + ")");
            reasons.add("Recent substitutions (30d): " + recentSubs);

            if (avail == AvailabilityKind.PREFERRED) {
                score += 5;
                reasons.add("Marked slot as preferred");
            }

            if (teacher.getMaxPeriodsWeek() != null && weeklyLoad >= teacher.getMaxPeriodsWeek()) {
                score -= 20;
                reasons.add("Note: at weekly limit (" + teacher.getMaxPeriodsWeek() + " periods)");
            }
            if (teacher.getMaxPeriodsDay() != null && dailyLoad >= teacher.getMaxPeriodsDay()) {
                score -= 10;
                reasons.add("Note: at daily limit (" + teacher.getMaxPeriodsDay() + " periods)");
            }

            candidates.add(new SubstituteCandidateResponse(
                    tId,
                    teacher.getStaffNo(),
                    teacher.getFullName(),
                    teacher.getShortCode(),
                    mediumMatched || subjectMatch,
                    mediumMatched,
                    score,
                    weeklyLoad,
                    dailyLoad,
                    recentSubs,
                    teachesSameClass,
                    teachesSameGrade,
                    teachesSameLevel,
                    reasons
            ));
        }

        candidates.sort(
                Comparator.comparingInt(SubstituteCandidateResponse::score).reversed()
                        .thenComparingInt(SubstituteCandidateResponse::weeklyLoad)
                        .thenComparingInt(SubstituteCandidateResponse::recentSubstitutions)
                        .thenComparing(SubstituteCandidateResponse::fullName, String.CASE_INSENSITIVE_ORDER)
        );
        return candidates;
    }

    private Optional<TimetableVersion> findPublishedVersionForDate(Long schoolId, LocalDate date) {
        List<TimetableVersion> published = versionRepository.findBySchoolId(schoolId, Pageable.unpaged())
                .getContent().stream()
                .filter(v -> v.getStatus() == VersionStatus.PUBLISHED)
                .toList();
        if (published.isEmpty()) {
            return Optional.empty();
        }
        if (published.size() == 1) {
            return Optional.of(published.get(0));
        }

        // Match term date window when multiple terms have published versions
        for (TimetableVersion version : published) {
            Optional<Term> termOpt = termRepository.findBySchoolIdAndId(schoolId, version.getTermId());
            if (termOpt.isPresent()) {
                Term term = termOpt.get();
                if (!date.isBefore(term.getStartDate()) && !date.isAfter(term.getEndDate())) {
                    return Optional.of(version);
                }
            }
        }

        return published.stream()
                .max(Comparator.comparing(
                        v -> v.getPublishedAt() != null ? v.getPublishedAt() : v.getCreatedAt(),
                        Comparator.nullsFirst(Comparator.naturalOrder())
                ));
    }

    private static boolean isPeriodCoveredByAbsence(TeacherAbsence absence, Short periodNo) {
        if (Boolean.TRUE.equals(absence.getFullDay())) {
            return true;
        }
        return absence.getPeriodNos() != null && absence.getPeriodNos().contains(periodNo);
    }

    private static List<LocalDate> resolveRequestedDates(RecordAbsenceRequest request) {
        if (request.absentDate() != null) {
            return List.of(request.absentDate());
        }
        if (request.startDate() == null || request.endDate() == null) {
            throw new BadRequestException("Provide either absentDate or both startDate and endDate");
        }
        if (request.endDate().isBefore(request.startDate())) {
            throw new BadRequestException("endDate cannot be before startDate");
        }
        if (request.startDate().plusDays(60).isBefore(request.endDate())) {
            throw new BadRequestException("Date range cannot exceed 60 days per request");
        }
        boolean includeWeekends = Boolean.TRUE.equals(request.includeWeekends());
        List<LocalDate> dates = new ArrayList<>();
        LocalDate cursor = request.startDate();
        while (!cursor.isAfter(request.endDate())) {
            DayOfWeek dow = cursor.getDayOfWeek();
            if (includeWeekends || (dow != DayOfWeek.SATURDAY && dow != DayOfWeek.SUNDAY)) {
                dates.add(cursor);
            }
            cursor = cursor.plusDays(1);
        }
        if (dates.isEmpty()) {
            throw new BadRequestException("No working school days found in the specified date range");
        }
        return dates;
    }

    private static List<Short> normalizePeriods(boolean fullDay, List<Short> periodNos) {
        if (fullDay) {
            return null;
        }
        if (periodNos == null || periodNos.isEmpty()) {
            throw new BadRequestException("periodNos must be specified when fullDay is false");
        }
        List<Short> normalized = periodNos.stream()
                .filter(Objects::nonNull)
                .distinct()
                .sorted()
                .toList();
        if (normalized.isEmpty()) {
            throw new BadRequestException("periodNos cannot contain only null values");
        }
        return normalized;
    }

    private static String formatCoverMessage(AffectedEntryResponse entry, LocalDate absentDate) {
        String classLabel = entry.classNames().isEmpty() ? "Class" : String.join("/", entry.classNames());
        String subjectLabel = entry.subjectNameEn() != null ? entry.subjectNameEn() : entry.subjectCode();
        String dayName = absentDate.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.ENGLISH);
        return String.format("You cover %s %s, period %d, on %s (%s)",
                classLabel, subjectLabel, entry.periodNo(), dayName, absentDate);
    }

    private static String formatLessonSummary(AffectedEntryResponse entry, LocalDate absentDate) {
        String classLabel = entry.classNames().isEmpty() ? "Class" : String.join("/", entry.classNames());
        String subjectLabel = entry.subjectNameEn() != null ? entry.subjectNameEn() : entry.subjectCode();
        return String.format("%s %s (period %d on %s)", classLabel, subjectLabel, entry.periodNo(), absentDate);
    }

    private static Long requireSchoolId() {
        Long schoolId = TenantContext.getSchoolId();
        if (schoolId == null) {
            throw new UnauthorizedException("Tenant context required");
        }
        return schoolId;
    }

    private static Long getCurrentUserId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof CustomUserDetails details) {
            return details.getId();
        }
        return null;
    }

    private static String trimOrNull(String value) {
        return (value == null || value.isBlank()) ? null : value.trim();
    }

    private record SuggestionContext(
            List<Teacher> activeTeachers,
            Map<Long, TeacherAbsence> absenceByTeacher,
            Map<Long, List<TeacherSubject>> qualificationsByTeacher,
            Map<Long, Lesson> lessonsById,
            Map<Long, List<Long>> classIdsByLesson,
            Map<Long, ClassGroup> classesById,
            Map<Long, Grade> gradesById,
            Map<Long, Subject> subjectsById,
            Map<Short, Medium> mediumsById,
            Map<Long, Set<Long>> busySlotsByTeacher,
            Map<Long, Set<Long>> busySubSlotsTodayByTeacher,
            Map<Long, Integer> weeklyPublishedLoadByTeacher,
            Map<Long, Integer> dailyPublishedLoadByTeacher,
            Map<Long, Integer> weeklySubCountByTeacher,
            Map<Long, Integer> dailySubCountByTeacher,
            Map<Long, Integer> recentSubCountByTeacher,
            Map<Long, Set<Long>> taughtClassIdsByTeacher,
            Map<Long, Set<Long>> taughtGradeIdsByTeacher,
            Map<Long, Set<GradeLevel>> taughtLevelsByTeacher
    ) {}
}
