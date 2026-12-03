package me.nilushan.timetables_be.service;

import me.nilushan.timetables_be.dto.substitution.MeDayScheduleResponse;
import me.nilushan.timetables_be.dto.substitution.MeWeekScheduleResponse;
import me.nilushan.timetables_be.model.entity.*;
import me.nilushan.timetables_be.model.enums.SlotType;
import me.nilushan.timetables_be.model.enums.SubstitutionOutcome;
import me.nilushan.timetables_be.model.enums.UserRole;
import me.nilushan.timetables_be.model.enums.VersionStatus;
import me.nilushan.timetables_be.repository.*;
import me.nilushan.timetables_be.security.CustomUserDetails;
import me.nilushan.timetables_be.security.TenantContext;
import me.nilushan.timetables_be.service.impl.TeacherSelfServiceImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TeacherSelfServiceTest {

    @Mock private AppUserRepository appUserRepository;
    @Mock private SchoolRepository schoolRepository;
    @Mock private TeacherRepository teacherRepository;
    @Mock private TimetableVersionRepository versionRepository;
    @Mock private TimetableEntryRepository entryRepository;
    @Mock private TermRepository termRepository;
    @Mock private LessonRepository lessonRepository;
    @Mock private LessonClassRepository lessonClassRepository;
    @Mock private ClassGroupRepository classGroupRepository;
    @Mock private SubjectRepository subjectRepository;
    @Mock private RoomRepository roomRepository;
    @Mock private TimeSlotRepository timeSlotRepository;
    @Mock private TeacherAbsenceRepository absenceRepository;
    @Mock private SubstitutionRepository substitutionRepository;

    private TeacherSelfServiceImpl teacherSelfService;
    private final LocalDate tuesday = LocalDate.of(2026, 12, 8);

    @BeforeEach
    void setUp() {
        teacherSelfService = new TeacherSelfServiceImpl(
                appUserRepository, schoolRepository, teacherRepository,
                versionRepository, entryRepository, termRepository,
                lessonRepository, lessonClassRepository, classGroupRepository,
                subjectRepository, roomRepository, timeSlotRepository,
                absenceRepository, substitutionRepository
        );
        TenantContext.setSchoolId(1L);
        CustomUserDetails principal = CustomUserDetails.builder()
                .id(77L).schoolId(1L).email("nimali@school.lk").fullName("Nimali Perera")
                .password("x").role(UserRole.TEACHER).active(true).build();
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
        SecurityContextHolder.clearContext();
    }

    @Test
    void getMyTodayAndWeek_mergesPublishedLessonsAndSubstitutionDuties() {
        AppUser user = AppUser.builder().id(77L).schoolId(1L).teacherId(2L).email("nimali@school.lk").role(UserRole.TEACHER).build();
        Teacher me = Teacher.builder().id(2L).schoolId(1L).fullName("Nimali Perera").shortCode("NP").active(true).build();
        Teacher absentOrig = Teacher.builder().id(1L).schoolId(1L).fullName("Kasun Jayasuriya").shortCode("KJ").active(true).build();

        TimetableVersion published = TimetableVersion.builder().id(9L).schoolId(1L).termId(1L).status(VersionStatus.PUBLISHED).build();
        TimeSlot tueP1 = TimeSlot.builder().id(11L).schoolId(1L).dayOfWeek((short) 2).periodNo((short) 1)
                .startTime(LocalTime.of(7, 50)).endTime(LocalTime.of(8, 30)).slotType(SlotType.TEACHING).build();
        TimeSlot tueP3 = TimeSlot.builder().id(30L).schoolId(1L).dayOfWeek((short) 2).periodNo((short) 3)
                .startTime(LocalTime.of(9, 10)).endTime(LocalTime.of(9, 50)).slotType(SlotType.TEACHING).build();

        Subject math = Subject.builder().id(10L).schoolId(1L).code("MATH").nameEn("Mathematics").build();
        Subject sci = Subject.builder().id(50L).schoolId(1L).code("SCI").nameEn("Science").build();
        ClassGroup class7A = ClassGroup.builder().id(70L).schoolId(1L).name("7A").build();
        ClassGroup class8B = ClassGroup.builder().id(80L).schoolId(1L).name("8B").build();

        Lesson myRegularLesson = Lesson.builder().id(100L).schoolId(1L).teacherId(2L).subjectId(10L).build();
        Lesson absentTeacherLesson = Lesson.builder().id(200L).schoolId(1L).teacherId(1L).subjectId(50L).build();

        TimetableEntry regularEntry = TimetableEntry.builder().id(401L).schoolId(1L).versionId(9L).lessonId(100L).timeSlotId(11L).build();
        TimetableEntry subEntry = TimetableEntry.builder().id(500L).schoolId(1L).versionId(9L).lessonId(200L).timeSlotId(30L).build();
        Substitution myDuty = Substitution.builder()
                .id(888L).schoolId(1L).absenceId(100L).timetableEntryId(500L)
                .outcome(SubstitutionOutcome.ASSIGNED).substituteTeacherId(2L).notes("Cover Ch.4").build();

        when(appUserRepository.findById(77L)).thenReturn(Optional.of(user));
        when(teacherRepository.findBySchoolIdAndId(1L, 2L)).thenReturn(Optional.of(me));
        when(schoolRepository.findById(1L)).thenReturn(Optional.of(School.builder().id(1L).timezone("Asia/Colombo").build()));
        when(versionRepository.findBySchoolId(1L, Pageable.unpaged())).thenReturn(new PageImpl<>(List.of(published)));
        when(termRepository.findBySchoolId(1L, Pageable.unpaged())).thenReturn(new PageImpl<>(List.of()));
        when(lessonRepository.findBySchoolId(1L, Pageable.unpaged())).thenReturn(new PageImpl<>(List.of(myRegularLesson, absentTeacherLesson)));
        when(entryRepository.findByVersionId(9L)).thenReturn(List.of(regularEntry, subEntry));
        when(entryRepository.findById(500L)).thenReturn(Optional.of(subEntry));
        when(classGroupRepository.findBySchoolId(1L, Pageable.unpaged())).thenReturn(new PageImpl<>(List.of(class7A, class8B)));
        when(lessonClassRepository.findByIdLessonIdIn(any())).thenReturn(List.of(
                LessonClass.builder().id(new LessonClassId(100L, 70L)).build(),
                LessonClass.builder().id(new LessonClassId(200L, 80L)).build()
        ));
        when(subjectRepository.findBySchoolIdOrderByCodeAsc(1L)).thenReturn(List.of(math, sci));
        when(roomRepository.findBySchoolIdOrderByTypeAscNameAsc(1L)).thenReturn(List.of());
        when(timeSlotRepository.findBySchoolIdOrderByDayOfWeekAscPeriodNoAsc(1L)).thenReturn(List.of(tueP1, tueP3));
        when(teacherRepository.findBySchoolId(1L, Pageable.unpaged())).thenReturn(new PageImpl<>(List.of(me, absentOrig)));
        when(absenceRepository.findBySchoolIdAndAbsentDateBetweenOrderByAbsentDateDescTeacherIdAsc(eq(1L), any(), any()))
                .thenReturn(List.of());
        when(substitutionRepository.findDutiesForTeacherBetweenDates(eq(1L), eq(2L), eq(tuesday), eq(tuesday), eq(SubstitutionOutcome.ASSIGNED)))
                .thenReturn(List.<Object[]>of(new Object[]{myDuty, tuesday}));

        MeDayScheduleResponse todayResp = teacherSelfService.getMyToday(tuesday, null);
        assertThat(todayResp.slots()).hasSize(2);
        assertThat(todayResp.slots().get(0).entryType()).isEqualTo("REGULAR");
        assertThat(todayResp.slots().get(0).subjectNameEn()).isEqualTo("Mathematics");
        assertThat(todayResp.slots().get(1).entryType()).isEqualTo("SUBSTITUTION");
        assertThat(todayResp.slots().get(1).subjectNameEn()).isEqualTo("Science");
        assertThat(todayResp.slots().get(1).classNames()).containsExactly("8B");
        assertThat(todayResp.slots().get(1).originalTeacherName()).isEqualTo("Kasun Jayasuriya");

        MeWeekScheduleResponse weekResp = teacherSelfService.getMyWeek(tuesday, null);
        assertThat(weekResp.days()).hasSize(5);
        assertThat(weekResp.regularPeriodsCount()).isEqualTo(1);
        assertThat(weekResp.substitutionDutiesCount()).isEqualTo(1);
    }
}
