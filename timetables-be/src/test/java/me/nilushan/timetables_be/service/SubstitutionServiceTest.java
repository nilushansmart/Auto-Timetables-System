package me.nilushan.timetables_be.service;

import me.nilushan.timetables_be.dto.substitution.*;
import me.nilushan.timetables_be.exception.ConflictException;
import me.nilushan.timetables_be.model.entity.*;
import me.nilushan.timetables_be.model.enums.*;
import me.nilushan.timetables_be.repository.*;
import me.nilushan.timetables_be.security.TenantContext;
import me.nilushan.timetables_be.service.impl.NotificationServiceImpl;
import me.nilushan.timetables_be.service.impl.SubstitutionServiceImpl;
import me.nilushan.timetables_be.service.notification.EmailNotificationChannelStub;
import me.nilushan.timetables_be.service.notification.InAppNotificationChannel;
import me.nilushan.timetables_be.service.notification.SmsNotificationChannelStub;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SubstitutionServiceTest {

    @Mock private TeacherAbsenceRepository absenceRepository;
    @Mock private SubstitutionRepository substitutionRepository;
    @Mock private TeacherRepository teacherRepository;
    @Mock private TeacherSubjectRepository teacherSubjectRepository;
    @Mock private TeacherAvailabilityRepository teacherAvailabilityRepository;
    @Mock private TimetableVersionRepository versionRepository;
    @Mock private TimetableEntryRepository entryRepository;
    @Mock private TermRepository termRepository;
    @Mock private LessonRepository lessonRepository;
    @Mock private LessonClassRepository lessonClassRepository;
    @Mock private ClassGroupRepository classGroupRepository;
    @Mock private GradeRepository gradeRepository;
    @Mock private SubjectRepository subjectRepository;
    @Mock private MediumRepository mediumRepository;
    @Mock private RoomRepository roomRepository;
    @Mock private TimeSlotRepository timeSlotRepository;
    @Mock private NotificationRepository notificationRepository;
    @Mock private AppUserRepository appUserRepository;
    @Mock private AuditLogService auditLogService;

    private SubstitutionServiceImpl substitutionService;

    // Fixed Tuesday so DayOfWeek = 2
    private final LocalDate tuesday = LocalDate.of(2026, 12, 8);

    @BeforeEach
    void setUp() {
        NotificationServiceImpl notificationService = new NotificationServiceImpl(
                List.of(
                        new InAppNotificationChannel(notificationRepository),
                        new EmailNotificationChannelStub(),
                        new SmsNotificationChannelStub()
                ),
                notificationRepository,
                appUserRepository,
                teacherRepository
        );

        substitutionService = new SubstitutionServiceImpl(
                absenceRepository, substitutionRepository, teacherRepository,
                teacherSubjectRepository, teacherAvailabilityRepository,
                versionRepository, entryRepository, termRepository,
                lessonRepository, lessonClassRepository, classGroupRepository,
                gradeRepository, subjectRepository, mediumRepository,
                roomRepository, timeSlotRepository, notificationService, auditLogService
        );
        TenantContext.setSchoolId(1L);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void getSuggestionsForAbsence_filtersUnavailableAndRanksByQualificationLoadAndAffinity() {
        Teacher absentT = teacher(1L, "T01", "Absent Teacher", "ABS", (short) 30, (short) 6);
        Teacher tBest = teacher(2L, "T02", "Nimali Perera", "NP", (short) 30, (short) 6);
        Teacher tHighLoad = teacher(3L, "T03", "Kamal Silva", "KS", (short) 30, (short) 6);
        Teacher tFallback = teacher(4L, "T04", "Ruwan Fernando", "RF", (short) 30, (short) 6);
        Teacher tBusy = teacher(5L, "T05", "Busy Teacher", "BT", (short) 30, (short) 6);
        Teacher tAlsoAbsent = teacher(6L, "T06", "Absent Sub", "AS", (short) 30, (short) 6);
        Teacher tUnavail = teacher(7L, "T07", "Unavailable Teacher", "UT", (short) 30, (short) 6);

        TeacherAbsence absence = TeacherAbsence.builder()
                .id(100L).schoolId(1L).teacherId(1L).absentDate(tuesday).fullDay(true).build();
        TeacherAbsence otherAbsence = TeacherAbsence.builder()
                .id(101L).schoolId(1L).teacherId(6L).absentDate(tuesday).fullDay(true).build();

        TimeSlot tueP3 = TimeSlot.builder().id(30L).schoolId(1L).dayOfWeek((short) 2).periodNo((short) 3)
                .startTime(LocalTime.of(9, 10)).endTime(LocalTime.of(9, 50)).slotType(SlotType.TEACHING).build();
        TimeSlot monP1 = TimeSlot.builder().id(10L).schoolId(1L).dayOfWeek((short) 1).periodNo((short) 1)
                .startTime(LocalTime.of(7, 50)).endTime(LocalTime.of(8, 30)).slotType(SlotType.TEACHING).build();
        TimeSlot wedP2 = TimeSlot.builder().id(40L).schoolId(1L).dayOfWeek((short) 3).periodNo((short) 2)
                .startTime(LocalTime.of(8, 30)).endTime(LocalTime.of(9, 10)).slotType(SlotType.TEACHING).build();

        Grade g8 = Grade.builder().id(8L).schoolId(1L).gradeNo((short) 8).level(GradeLevel.JUNIOR_SECONDARY).build();
        ClassGroup class8B = ClassGroup.builder().id(80L).schoolId(1L).gradeId(8L).mediumId((short) 3).name("8B").build();
        Subject sci = Subject.builder().id(50L).schoolId(1L).code("SCI").nameEn("Science").build();
        Subject math = Subject.builder().id(51L).schoolId(1L).code("MATH").nameEn("Mathematics").build();
        Medium en = Medium.builder().id((short) 3).code("EN").name("English").build();

        Lesson absentLesson = Lesson.builder().id(200L).schoolId(1L).teacherId(1L).subjectId(50L).periodsPerWeek((short) 4).build();
        Lesson bestOtherLesson = Lesson.builder().id(201L).schoolId(1L).teacherId(2L).subjectId(51L).periodsPerWeek((short) 1).build();
        Lesson busyLesson = Lesson.builder().id(202L).schoolId(1L).teacherId(5L).subjectId(51L).periodsPerWeek((short) 1).build();
        Lesson highLoadLesson = Lesson.builder().id(203L).schoolId(1L).teacherId(3L).subjectId(50L).periodsPerWeek((short) 4).build();

        TimetableVersion published = TimetableVersion.builder().id(9L).schoolId(1L).termId(1L).status(VersionStatus.PUBLISHED).build();
        TimetableEntry affectedEntry = TimetableEntry.builder().id(500L).schoolId(1L).versionId(9L).lessonId(200L).timeSlotId(30L).build();
        TimetableEntry bestMonEntry = TimetableEntry.builder().id(501L).schoolId(1L).versionId(9L).lessonId(201L).timeSlotId(10L).build();
        TimetableEntry busyTueP3Entry = TimetableEntry.builder().id(502L).schoolId(1L).versionId(9L).lessonId(202L).timeSlotId(30L).build();
        TimetableEntry highLoadMon1 = TimetableEntry.builder().id(503L).schoolId(1L).versionId(9L).lessonId(203L).timeSlotId(10L).build();
        TimetableEntry highLoadWed2 = TimetableEntry.builder().id(504L).schoolId(1L).versionId(9L).lessonId(203L).timeSlotId(40L).build();

        when(absenceRepository.findBySchoolIdAndId(1L, 100L)).thenReturn(Optional.of(absence));
        when(versionRepository.findBySchoolId(1L, Pageable.unpaged())).thenReturn(new PageImpl<>(List.of(published)));
        when(lessonRepository.findBySchoolIdAndTeacherId(1L, 1L)).thenReturn(List.of(absentLesson));
        when(lessonRepository.findBySchoolId(1L, Pageable.unpaged()))
                .thenReturn(new PageImpl<>(List.of(absentLesson, bestOtherLesson, busyLesson, highLoadLesson)));
        when(entryRepository.findByVersionId(9L))
                .thenReturn(List.of(affectedEntry, bestMonEntry, busyTueP3Entry, highLoadMon1, highLoadWed2));
        when(timeSlotRepository.findBySchoolIdOrderByDayOfWeekAscPeriodNoAsc(1L))
                .thenReturn(List.of(monP1, tueP3, wedP2));
        when(subjectRepository.findBySchoolIdOrderByCodeAsc(1L)).thenReturn(List.of(sci, math));
        when(mediumRepository.findAll()).thenReturn(List.of(en));
        when(roomRepository.findBySchoolIdOrderByTypeAscNameAsc(1L)).thenReturn(List.of());
        when(classGroupRepository.findBySchoolId(1L, Pageable.unpaged())).thenReturn(new PageImpl<>(List.of(class8B)));
        when(gradeRepository.findBySchoolIdOrderByGradeNoAsc(1L)).thenReturn(List.of(g8));
        when(lessonClassRepository.findByIdLessonIdIn(any())).thenReturn(List.of(
                LessonClass.builder().id(new LessonClassId(200L, 80L)).build(),
                LessonClass.builder().id(new LessonClassId(201L, 80L)).build()
        ));
        when(substitutionRepository.findBySchoolIdAndAbsenceId(1L, 100L)).thenReturn(List.of());
        when(teacherRepository.findBySchoolId(1L, Pageable.unpaged()))
                .thenReturn(new PageImpl<>(List.of(absentT, tBest, tHighLoad, tFallback, tBusy, tAlsoAbsent, tUnavail)));
        when(teacherRepository.findBySchoolIdAndActiveTrueOrderByFullNameAsc(1L))
                .thenReturn(List.of(absentT, tBest, tHighLoad, tFallback, tBusy, tAlsoAbsent, tUnavail));
        when(absenceRepository.findBySchoolIdAndAbsentDate(1L, tuesday)).thenReturn(List.of(absence, otherAbsence));
        when(absenceRepository.findBySchoolIdAndAbsentDateBetweenOrderByAbsentDateDescTeacherIdAsc(eq(1L), any(), any()))
                .thenReturn(List.of(absence, otherAbsence));
        when(substitutionRepository.findBySchoolIdAndAbsentDateBetween(eq(1L), any(), any())).thenReturn(List.of(
                Substitution.builder().id(77L).schoolId(1L).absenceId(101L).timetableEntryId(999L)
                        .outcome(SubstitutionOutcome.ASSIGNED).substituteTeacherId(3L).build(),
                Substitution.builder().id(78L).schoolId(1L).absenceId(101L).timetableEntryId(998L)
                        .outcome(SubstitutionOutcome.ASSIGNED).substituteTeacherId(3L).build()
        ));
        when(teacherSubjectRepository.findByIdTeacherIdIn(any())).thenReturn(List.of(
                TeacherSubject.builder().id(new TeacherSubjectId(2L, 50L, (short) 3)).build(),
                TeacherSubject.builder().id(new TeacherSubjectId(3L, 50L, (short) 3)).build()
        ));
        when(teacherAvailabilityRepository.findByIdTeacherIdInAndIdTimeSlotId(any(), eq(30L))).thenReturn(List.of(
                TeacherAvailability.builder().id(new TeacherAvailabilityId(7L, 30L)).kind(AvailabilityKind.UNAVAILABLE).build(),
                TeacherAvailability.builder().id(new TeacherAvailabilityId(2L, 30L)).kind(AvailabilityKind.PREFERRED).build()
        ));

        List<EntrySuggestionsResponse> suggestions = substitutionService.getSuggestionsForAbsence(100L);

        assertThat(suggestions).hasSize(1);
        List<SubstituteCandidateResponse> candidates = suggestions.get(0).candidates();
        assertThat(candidates).extracting(SubstituteCandidateResponse::teacherId)
                .containsExactly(2L, 3L, 4L);

        SubstituteCandidateResponse top = candidates.get(0);
        assertThat(top.qualified()).isTrue();
        assertThat(top.teachesSameClass()).isTrue();
        assertThat(top.reasons()).anyMatch(r -> r.contains("Qualified for Science"));
        assertThat(top.reasons()).anyMatch(r -> r.contains("Already teaches 8B"));

        SubstituteCandidateResponse fallback = candidates.get(2);
        assertThat(fallback.qualified()).isFalse();
        assertThat(fallback.reasons()).anyMatch(r -> r.contains("Fallback"));
    }

    @Test
    void assignSubstitution_preventsDoubleBooking_dispatchesNotification_andSupportsFreePeriod() {
        Teacher subTeacher = teacher(2L, "T02", "Nimali Perera", "NP", (short) 30, (short) 6);
        TeacherAbsence absence = TeacherAbsence.builder()
                .id(100L).schoolId(1L).teacherId(1L).absentDate(tuesday).fullDay(true).build();
        TimeSlot tueP3 = TimeSlot.builder().id(30L).schoolId(1L).dayOfWeek((short) 2).periodNo((short) 3)
                .startTime(LocalTime.of(9, 10)).endTime(LocalTime.of(9, 50)).slotType(SlotType.TEACHING).build();
        ClassGroup class8B = ClassGroup.builder().id(80L).schoolId(1L).gradeId(8L).mediumId((short) 3).name("8B").build();
        Subject sci = Subject.builder().id(50L).schoolId(1L).code("SCI").nameEn("Science").build();
        Lesson absentLesson = Lesson.builder().id(200L).schoolId(1L).teacherId(1L).subjectId(50L).periodsPerWeek((short) 4).build();
        TimetableVersion published = TimetableVersion.builder().id(9L).schoolId(1L).termId(1L).status(VersionStatus.PUBLISHED).build();
        TimetableEntry entry = TimetableEntry.builder().id(500L).schoolId(1L).versionId(9L).lessonId(200L).timeSlotId(30L).build();

        when(absenceRepository.findBySchoolIdAndId(1L, 100L)).thenReturn(Optional.of(absence));
        when(versionRepository.findBySchoolId(1L, Pageable.unpaged())).thenReturn(new PageImpl<>(List.of(published)));
        when(lessonRepository.findBySchoolIdAndTeacherId(1L, 1L)).thenReturn(List.of(absentLesson));
        when(timeSlotRepository.findBySchoolIdOrderByDayOfWeekAscPeriodNoAsc(1L)).thenReturn(List.of(tueP3));
        when(entryRepository.findByVersionId(9L)).thenReturn(List.of(entry));
        when(subjectRepository.findBySchoolIdOrderByCodeAsc(1L)).thenReturn(List.of(sci));
        when(roomRepository.findBySchoolIdOrderByTypeAscNameAsc(1L)).thenReturn(List.of());
        when(classGroupRepository.findBySchoolId(1L, Pageable.unpaged())).thenReturn(new PageImpl<>(List.of(class8B)));
        when(lessonClassRepository.findByIdLessonIdIn(any()))
                .thenReturn(List.of(LessonClass.builder().id(new LessonClassId(200L, 80L)).build()));
        when(substitutionRepository.findBySchoolIdAndAbsenceId(1L, 100L)).thenReturn(List.of());
        when(teacherRepository.findBySchoolId(1L, Pageable.unpaged())).thenReturn(new PageImpl<>(List.of(subTeacher)));
        when(teacherRepository.findBySchoolIdAndId(1L, 2L)).thenReturn(Optional.of(subTeacher));

        // 1. Busy in published version -> 409 ConflictException
        when(absenceRepository.findBySchoolIdAndTeacherIdAndAbsentDate(1L, 2L, tuesday)).thenReturn(Optional.empty());
        when(teacherAvailabilityRepository.findByIdTeacherIdAndIdTimeSlotId(2L, 30L)).thenReturn(Optional.empty());
        when(entryRepository.findByVersionIdAndTimeSlotIdAndTeacherId(9L, 30L, 2L))
                .thenReturn(List.of(TimetableEntry.builder().id(599L).build()));

        assertThatThrownBy(() -> substitutionService.assignSubstitution(
                100L, 500L, new AssignSubstitutionRequest(SubstitutionOutcome.ASSIGNED, 2L, null, null)))
                .isInstanceOf(ConflictException.class);

        // 2. Free slot -> succeeds and sends readable In-App Notification
        when(entryRepository.findByVersionIdAndTimeSlotIdAndTeacherId(9L, 30L, 2L)).thenReturn(List.of());
        when(substitutionRepository.findDutiesForTeacherOnDate(1L, 2L, tuesday, SubstitutionOutcome.ASSIGNED))
                .thenReturn(List.of());
        when(substitutionRepository.findBySchoolIdAndAbsenceIdAndTimetableEntryId(1L, 100L, 500L))
                .thenReturn(Optional.empty());
        when(substitutionRepository.save(any())).thenAnswer(inv -> {
            Substitution s = inv.getArgument(0);
            s.setId(888L);
            return s;
        });
        when(appUserRepository.findFirstBySchoolIdAndTeacherIdAndActiveTrue(1L, 2L))
                .thenReturn(Optional.of(AppUser.builder().id(42L).schoolId(1L).teacherId(2L).build()));

        SubstitutionSummaryResponse assigned = substitutionService.assignSubstitution(
                100L, 500L, new AssignSubstitutionRequest(SubstitutionOutcome.ASSIGNED, 2L, null, "Lab sheet prepared"));

        assertThat(assigned.outcome()).isEqualTo(SubstitutionOutcome.ASSIGNED);
        assertThat(assigned.substituteTeacherId()).isEqualTo(2L);

        ArgumentCaptor<Notification> notifCaptor = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository).save(notifCaptor.capture());
        assertThat(notifCaptor.getValue().getMessage()).contains("You cover 8B Science, period 3, on Tuesday");
        assertThat(notifCaptor.getValue().getRecipientUserId()).isEqualTo(42L);

        // 3. FREE_PERIOD without substitute teacher
        SubstitutionSummaryResponse freePeriod = substitutionService.assignSubstitution(
                100L, 500L, new AssignSubstitutionRequest(SubstitutionOutcome.FREE_PERIOD, null, null, "Library study"));
        assertThat(freePeriod.outcome()).isEqualTo(SubstitutionOutcome.FREE_PERIOD);
        assertThat(freePeriod.substituteTeacherId()).isNull();
    }

    private Teacher teacher(Long id, String staffNo, String fullName, String code, short maxWeek, short maxDay) {
        return Teacher.builder()
                .id(id).schoolId(1L).staffNo(staffNo).fullName(fullName).shortCode(code)
                .email(code.toLowerCase() + "@school.lk").phone("077000000" + id)
                .maxPeriodsWeek(maxWeek).maxPeriodsDay(maxDay).active(true).build();
    }
}
