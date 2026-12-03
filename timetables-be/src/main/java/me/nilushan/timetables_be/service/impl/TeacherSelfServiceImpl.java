package me.nilushan.timetables_be.service.impl;

import lombok.RequiredArgsConstructor;
import me.nilushan.timetables_be.dto.substitution.MeDayScheduleResponse;
import me.nilushan.timetables_be.dto.substitution.MeScheduleSlotResponse;
import me.nilushan.timetables_be.dto.substitution.MeWeekScheduleResponse;
import me.nilushan.timetables_be.exception.BadRequestException;
import me.nilushan.timetables_be.exception.ResourceNotFoundException;
import me.nilushan.timetables_be.exception.UnauthorizedException;
import me.nilushan.timetables_be.model.entity.*;
import me.nilushan.timetables_be.model.enums.SubstitutionOutcome;
import me.nilushan.timetables_be.model.enums.UserRole;
import me.nilushan.timetables_be.model.enums.VersionStatus;
import me.nilushan.timetables_be.repository.*;
import me.nilushan.timetables_be.security.CustomUserDetails;
import me.nilushan.timetables_be.security.TenantContext;
import me.nilushan.timetables_be.service.TeacherSelfService;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.TextStyle;
import java.time.temporal.TemporalAdjusters;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class TeacherSelfServiceImpl implements TeacherSelfService {

    private final AppUserRepository appUserRepository;
    private final SchoolRepository schoolRepository;
    private final TeacherRepository teacherRepository;
    private final TimetableVersionRepository versionRepository;
    private final TimetableEntryRepository entryRepository;
    private final TermRepository termRepository;
    private final LessonRepository lessonRepository;
    private final LessonClassRepository lessonClassRepository;
    private final ClassGroupRepository classGroupRepository;
    private final SubjectRepository subjectRepository;
    private final RoomRepository roomRepository;
    private final TimeSlotRepository timeSlotRepository;
    private final TeacherAbsenceRepository absenceRepository;
    private final SubstitutionRepository substitutionRepository;

    @Override
    @Transactional(readOnly = true)
    public MeDayScheduleResponse getMyToday(LocalDate date, Long requestedTeacherId) {
        Long schoolId = requireSchoolId();
        Teacher teacher = resolveTargetTeacher(schoolId, requestedTeacherId);
        LocalDate targetDate = date != null ? date : LocalDate.now(resolveSchoolZone(schoolId));

        ScheduleContext ctx = loadScheduleContext(schoolId, targetDate, targetDate);
        return buildDaySchedule(schoolId, teacher, targetDate, ctx);
    }

    @Override
    @Transactional(readOnly = true)
    public MeWeekScheduleResponse getMyWeek(LocalDate weekStart, Long requestedTeacherId) {
        Long schoolId = requireSchoolId();
        Teacher teacher = resolveTargetTeacher(schoolId, requestedTeacherId);
        LocalDate today = LocalDate.now(resolveSchoolZone(schoolId));
        LocalDate start = (weekStart != null ? weekStart : today).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDate end = start.plusDays(4); // Mon - Fri school week

        ScheduleContext ctx = loadScheduleContext(schoolId, start, end);
        List<MeDayScheduleResponse> days = new ArrayList<>();
        int regularCount = 0;
        int subCount = 0;

        for (LocalDate d = start; !d.isAfter(end); d = d.plusDays(1)) {
            MeDayScheduleResponse dayResp = buildDaySchedule(schoolId, teacher, d, ctx);
            days.add(dayResp);
            for (MeScheduleSlotResponse slot : dayResp.slots()) {
                if ("SUBSTITUTION".equals(slot.entryType())) {
                    subCount++;
                } else {
                    regularCount++;
                }
            }
        }

        return new MeWeekScheduleResponse(
                teacher.getId(),
                teacher.getFullName(),
                start,
                end,
                regularCount,
                subCount,
                days
        );
    }

    private MeDayScheduleResponse buildDaySchedule(
            Long schoolId,
            Teacher teacher,
            LocalDate date,
            ScheduleContext ctx) {

        short dayOfWeek = (short) date.getDayOfWeek().getValue();
        String dayName = date.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.ENGLISH);

        TeacherAbsence myAbsence = ctx.absencesByTeacherAndDate()
                .get(new TeacherDateKey(teacher.getId(), date));
        boolean absent = myAbsence != null;
        boolean fullDayAbsent = myAbsence != null && Boolean.TRUE.equals(myAbsence.getFullDay());

        Optional<TimetableVersion> publishedOpt = findPublishedVersionForDate(schoolId, date, ctx.publishedVersions(), ctx.termsById());
        List<MeScheduleSlotResponse> slots = new ArrayList<>();

        if (publishedOpt.isPresent()) {
            Long versionId = publishedOpt.get().getId();
            List<TimetableEntry> versionEntries = ctx.entriesByVersionId()
                    .computeIfAbsent(versionId, entryRepository::findByVersionId);

            // 1. Regular lessons assigned to this teacher on this dayOfWeek
            for (TimetableEntry te : versionEntries) {
                Lesson lesson = ctx.lessonsById().get(te.getLessonId());
                if (lesson == null || !lesson.getTeacherId().equals(teacher.getId())) {
                    continue;
                }
                TimeSlot ts = ctx.slotsById().get(te.getTimeSlotId());
                if (ts == null || !ts.getDayOfWeek().equals(dayOfWeek)) {
                    continue;
                }
                boolean absentOnSlot = myAbsence != null
                        && (Boolean.TRUE.equals(myAbsence.getFullDay())
                                || (myAbsence.getPeriodNos() != null && myAbsence.getPeriodNos().contains(ts.getPeriodNo())));

                Subject subject = ctx.subjectsById().get(lesson.getSubjectId());
                Room room = te.getRoomId() != null ? ctx.roomsById().get(te.getRoomId()) : null;
                List<String> classNames = ctx.classNamesByLesson().getOrDefault(lesson.getId(), List.of());

                slots.add(new MeScheduleSlotResponse(
                        date,
                        dayOfWeek,
                        dayName,
                        ts.getId(),
                        ts.getPeriodNo(),
                        ts.getStartTime(),
                        ts.getEndTime(),
                        "REGULAR",
                        te.getId(),
                        null,
                        subject != null ? subject.getId() : lesson.getSubjectId(),
                        subject != null ? subject.getCode() : null,
                        subject != null ? subject.getNameEn() : null,
                        subject != null ? subject.getNameSi() : null,
                        subject != null ? subject.getNameTa() : null,
                        classNames,
                        room != null ? room.getId() : te.getRoomId(),
                        room != null ? room.getName() : null,
                        teacher.getFullName(),
                        absentOnSlot,
                        null
                ));
            }
        }

        // 2. Substitution duties assigned to this teacher on this date
        List<Object[]> duties = substitutionRepository.findDutiesForTeacherBetweenDates(
                schoolId, teacher.getId(), date, date, SubstitutionOutcome.ASSIGNED);
        for (Object[] row : duties) {
            Substitution sub = (Substitution) row[0];
            TimetableEntry te = entryRepository.findById(sub.getTimetableEntryId()).orElse(null);
            if (te == null) continue;
            Lesson lesson = ctx.lessonsById().get(te.getLessonId());
            if (lesson == null) continue;
            TimeSlot ts = ctx.slotsById().get(te.getTimeSlotId());
            if (ts == null) continue;

            Subject subject = ctx.subjectsById().get(lesson.getSubjectId());
            Room room = te.getRoomId() != null ? ctx.roomsById().get(te.getRoomId()) : null;
            List<String> classNames = ctx.classNamesByLesson().getOrDefault(lesson.getId(), List.of());
            Teacher origTeacher = ctx.teachersById().get(lesson.getTeacherId());

            slots.add(new MeScheduleSlotResponse(
                    date,
                    ts.getDayOfWeek(),
                    dayName,
                    ts.getId(),
                    ts.getPeriodNo(),
                    ts.getStartTime(),
                    ts.getEndTime(),
                    "SUBSTITUTION",
                    te.getId(),
                    sub.getId(),
                    subject != null ? subject.getId() : lesson.getSubjectId(),
                    subject != null ? subject.getCode() : null,
                    subject != null ? subject.getNameEn() : null,
                    subject != null ? subject.getNameSi() : null,
                    subject != null ? subject.getNameTa() : null,
                    classNames,
                    room != null ? room.getId() : te.getRoomId(),
                    room != null ? room.getName() : null,
                    origTeacher != null ? origTeacher.getFullName() : null,
                    false,
                    sub.getNotes()
            ));
        }

        slots.sort(Comparator.comparing(MeScheduleSlotResponse::periodNo)
                .thenComparing(MeScheduleSlotResponse::entryType));

        return new MeDayScheduleResponse(
                teacher.getId(),
                teacher.getFullName(),
                date,
                dayOfWeek,
                dayName,
                absent,
                fullDayAbsent,
                myAbsence != null ? myAbsence.getReason() : null,
                slots
        );
    }

    private ScheduleContext loadScheduleContext(Long schoolId, LocalDate from, LocalDate to) {
        List<TimetableVersion> publishedVersions = versionRepository.findBySchoolId(schoolId, Pageable.unpaged())
                .getContent().stream()
                .filter(v -> v.getStatus() == VersionStatus.PUBLISHED)
                .toList();
        Map<Long, Term> termsById = termRepository.findBySchoolId(schoolId, Pageable.unpaged()).getContent()
                .stream().collect(Collectors.toMap(Term::getId, Function.identity()));

        List<Lesson> lessons = lessonRepository.findBySchoolId(schoolId, Pageable.unpaged()).getContent();
        Map<Long, Lesson> lessonsById = lessons.stream().collect(Collectors.toMap(Lesson::getId, Function.identity()));
        List<Long> lessonIds = lessons.stream().map(Lesson::getId).toList();

        Map<Long, ClassGroup> classesById = classGroupRepository.findBySchoolId(schoolId, Pageable.unpaged())
                .getContent().stream().collect(Collectors.toMap(ClassGroup::getId, Function.identity()));

        Map<Long, List<String>> classNamesByLesson = lessonIds.isEmpty()
                ? Map.of()
                : lessonClassRepository.findByIdLessonIdIn(lessonIds).stream()
                        .collect(Collectors.groupingBy(
                                lc -> lc.getId().getLessonId(),
                                Collectors.mapping(
                                        lc -> Optional.ofNullable(classesById.get(lc.getId().getClassGroupId()))
                                                .map(ClassGroup::getName)
                                                .orElse("Class#" + lc.getId().getClassGroupId()),
                                        Collectors.toList()
                                )
                        ));
        classNamesByLesson.values().forEach(Collections::sort);

        Map<Long, Subject> subjectsById = subjectRepository.findBySchoolIdOrderByCodeAsc(schoolId)
                .stream().collect(Collectors.toMap(Subject::getId, Function.identity()));
        Map<Long, Room> roomsById = roomRepository.findBySchoolIdOrderByTypeAscNameAsc(schoolId)
                .stream().collect(Collectors.toMap(Room::getId, Function.identity()));
        Map<Long, TimeSlot> slotsById = timeSlotRepository.findBySchoolIdOrderByDayOfWeekAscPeriodNoAsc(schoolId)
                .stream().collect(Collectors.toMap(TimeSlot::getId, Function.identity()));
        Map<Long, Teacher> teachersById = teacherRepository.findBySchoolId(schoolId, Pageable.unpaged()).getContent()
                .stream().collect(Collectors.toMap(Teacher::getId, Function.identity()));

        Map<TeacherDateKey, TeacherAbsence> absences = absenceRepository
                .findBySchoolIdAndAbsentDateBetweenOrderByAbsentDateDescTeacherIdAsc(schoolId, from, to)
                .stream()
                .collect(Collectors.toMap(
                        a -> new TeacherDateKey(a.getTeacherId(), a.getAbsentDate()),
                        Function.identity(),
                        (a, b) -> a
                ));

        return new ScheduleContext(
                publishedVersions,
                termsById,
                new HashMap<>(),
                lessonsById,
                classNamesByLesson,
                subjectsById,
                roomsById,
                slotsById,
                teachersById,
                absences
        );
    }

    private Optional<TimetableVersion> findPublishedVersionForDate(
            Long schoolId, LocalDate date, List<TimetableVersion> published, Map<Long, Term> termsById) {
        if (published.isEmpty()) return Optional.empty();
        if (published.size() == 1) return Optional.of(published.get(0));
        for (TimetableVersion version : published) {
            Term term = termsById.get(version.getTermId());
            if (term != null && !date.isBefore(term.getStartDate()) && !date.isAfter(term.getEndDate())) {
                return Optional.of(version);
            }
        }
        return published.stream()
                .max(Comparator.comparing(
                        v -> v.getPublishedAt() != null ? v.getPublishedAt() : v.getCreatedAt(),
                        Comparator.nullsFirst(Comparator.naturalOrder())
                ));
    }

    private Teacher resolveTargetTeacher(Long schoolId, Long requestedTeacherId) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof CustomUserDetails details)) {
            throw new UnauthorizedException("Authenticated user required");
        }

        AppUser user = appUserRepository.findById(details.getId())
                .orElseThrow(() -> new UnauthorizedException("User account not found"));

        if (requestedTeacherId != null && !Objects.equals(requestedTeacherId, user.getTeacherId())) {
            if (user.getRole() == UserRole.TEACHER) {
                throw new AccessDeniedException("Teachers can only view their own schedule");
            }
            return teacherRepository.findBySchoolIdAndId(schoolId, requestedTeacherId)
                    .orElseThrow(() -> new ResourceNotFoundException("Teacher", requestedTeacherId));
        }

        Long teacherId = user.getTeacherId();
        if (teacherId == null && user.getEmail() != null) {
            teacherId = teacherRepository.findBySchoolIdAndEmailIgnoreCase(schoolId, user.getEmail())
                    .map(Teacher::getId)
                    .orElse(null);
        }
        if (teacherId == null) {
            throw new BadRequestException("Your user account is not linked to a teacher profile");
        }
        Long finalTeacherId = teacherId;
        return teacherRepository.findBySchoolIdAndId(schoolId, finalTeacherId)
                .orElseThrow(() -> new ResourceNotFoundException("Teacher", finalTeacherId));
    }

    private ZoneId resolveSchoolZone(Long schoolId) {
        return schoolRepository.findById(schoolId)
                .map(School::getTimezone)
                .filter(tz -> tz != null && !tz.isBlank())
                .map(ZoneId::of)
                .orElse(ZoneId.of("Asia/Colombo"));
    }

    private static Long requireSchoolId() {
        Long schoolId = TenantContext.getSchoolId();
        if (schoolId == null) {
            throw new UnauthorizedException("Tenant context required");
        }
        return schoolId;
    }

    private record TeacherDateKey(Long teacherId, LocalDate date) {}

    private record ScheduleContext(
            List<TimetableVersion> publishedVersions,
            Map<Long, Term> termsById,
            Map<Long, List<TimetableEntry>> entriesByVersionId,
            Map<Long, Lesson> lessonsById,
            Map<Long, List<String>> classNamesByLesson,
            Map<Long, Subject> subjectsById,
            Map<Long, Room> roomsById,
            Map<Long, TimeSlot> slotsById,
            Map<Long, Teacher> teachersById,
            Map<TeacherDateKey, TeacherAbsence> absencesByTeacherAndDate
    ) {}
}
