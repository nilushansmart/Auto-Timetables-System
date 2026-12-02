package me.nilushan.timetables_be.solver.constraints;

import ai.timefold.solver.core.api.domain.solution.ConstraintWeightOverrides;
import ai.timefold.solver.core.api.score.buildin.hardsoft.HardSoftScore;
import ai.timefold.solver.core.api.solver.SolutionManager;
import ai.timefold.solver.core.api.solver.SolverFactory;
import ai.timefold.solver.core.config.solver.SolverConfig;
import ai.timefold.solver.test.api.score.stream.ConstraintVerifier;
import me.nilushan.timetables_be.model.enums.AvailabilityKind;
import me.nilushan.timetables_be.solver.domain.*;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class SoftConstraintsTest {

    private final ConstraintVerifier<TimetableConstraintProvider, TimetableSolution> constraintVerifier =
            ConstraintVerifier.build(new TimetableConstraintProvider(), TimetableSolution.class, LessonOccurrence.class);

    private final SolverRoom defaultRoom = SolverRoom.builder().id(1L).name("R1").build();

    @Test
    void subjectMaxPerDay_penalizesExcessOnSameDay() {
        SolverTeacher t = SolverTeacher.builder().id(1L).fullName("Kamal").build();
        SolverSubject s = SolverSubject.builder().id(1L).code("ENG").nameEn("English").build();
        SolverTimeSlot p1 = SolverTimeSlot.builder().id(1L).dayOfWeek((short) 1).periodNo((short) 1).teachingPeriodIndexOnDay(0).build();
        SolverTimeSlot p2 = SolverTimeSlot.builder().id(2L).dayOfWeek((short) 1).periodNo((short) 2).teachingPeriodIndexOnDay(1).build();
        SolverTimeSlot p3 = SolverTimeSlot.builder().id(3L).dayOfWeek((short) 1).periodNo((short) 3).teachingPeriodIndexOnDay(2).build();

        LessonOccurrence o1 = LessonOccurrence.builder().id(1L).lessonId(10L).maxPerDay((short) 1).teacher(t).subject(s).classGroupIds(Set.of(1L)).timeSlot(p1).room(defaultRoom).build();
        LessonOccurrence o2 = LessonOccurrence.builder().id(2L).lessonId(10L).maxPerDay((short) 1).teacher(t).subject(s).classGroupIds(Set.of(1L)).timeSlot(p2).room(defaultRoom).build();
        LessonOccurrence o3 = LessonOccurrence.builder().id(3L).lessonId(10L).maxPerDay((short) 1).teacher(t).subject(s).classGroupIds(Set.of(1L)).timeSlot(p3).room(defaultRoom).build();

        constraintVerifier.verifyThat(TimetableConstraintProvider::subjectMaxPerDay)
                .given(o1, o2, o3)
                .penalizesBy(2);
    }

    @Test
    void heavySubjectLastPeriod_penalizesOnlyHeavyInLastPeriod() {
        SolverTeacher t = SolverTeacher.builder().id(1L).fullName("Kamal").build();
        SolverSubject math = SolverSubject.builder().id(1L).code("MATH").nameEn("Mathematics").heavy(true).build();
        SolverSubject art = SolverSubject.builder().id(2L).code("ART").nameEn("Art").heavy(false).build();

        SolverTimeSlot lastSlot = SolverTimeSlot.builder().id(7L).dayOfWeek((short) 1).periodNo((short) 7).lastPeriodOfDay(true).teachingPeriodIndexOnDay(6).build();
        SolverTimeSlot morningSlot = SolverTimeSlot.builder().id(1L).dayOfWeek((short) 1).periodNo((short) 1).lastPeriodOfDay(false).teachingPeriodIndexOnDay(0).build();

        LessonOccurrence heavyInLast = LessonOccurrence.builder()
                .id(1L).lessonId(10L).teacher(t).subject(math).classGroupIds(Set.of(1L))
                .eligibleTimeSlots(List.of(lastSlot)).eligibleRooms(List.of(defaultRoom))
                .timeSlot(lastSlot).room(defaultRoom).build();
        LessonOccurrence lightInLast = LessonOccurrence.builder().id(2L).lessonId(11L).teacher(t).subject(art).classGroupIds(Set.of(2L)).timeSlot(lastSlot).room(defaultRoom).build();
        LessonOccurrence heavyInMorning = LessonOccurrence.builder().id(3L).lessonId(12L).teacher(t).subject(math).classGroupIds(Set.of(3L)).timeSlot(morningSlot).room(defaultRoom).build();

        constraintVerifier.verifyThat(TimetableConstraintProvider::heavySubjectLastPeriod)
                .given(heavyInLast, lightInLast, heavyInMorning)
                .penalizesBy(1);
    }

    @Test
    void teacherGaps_penalizesFreeTeachingSlotsBetweenLessons_ignoringIntervals() {
        SolverTeacher t = SolverTeacher.builder().id(1L).fullName("Kamal").build();
        SolverSubject s = SolverSubject.builder().id(1L).code("ENG").nameEn("English").build();

        SolverTimeSlot idx0 = SolverTimeSlot.builder().id(1L).dayOfWeek((short) 1).periodNo((short) 1).teachingPeriodIndexOnDay(0).build();
        SolverTimeSlot idx4 = SolverTimeSlot.builder().id(6L).dayOfWeek((short) 1).periodNo((short) 6).teachingPeriodIndexOnDay(4).build();

        LessonOccurrence o1 = LessonOccurrence.builder().id(1L).lessonId(10L).teacher(t).subject(s).classGroupIds(Set.of(1L)).timeSlot(idx0).room(defaultRoom).build();
        LessonOccurrence o2 = LessonOccurrence.builder().id(2L).lessonId(11L).teacher(t).subject(s).classGroupIds(Set.of(2L)).timeSlot(idx4).room(defaultRoom).build();

        constraintVerifier.verifyThat(TimetableConstraintProvider::teacherGaps)
                .given(o1, o2)
                .penalizesBy(3);
    }

    @Test
    void teacherLoadBalance_prefersBalancedDaysOverConcentratedDays() {
        SolverTeacher t = SolverTeacher.builder().id(1L).fullName("Kamal").build();
        SolverSubject s = SolverSubject.builder().id(1L).code("ENG").nameEn("English").build();

        SolverTimeSlot d1p1 = SolverTimeSlot.builder().id(1L).dayOfWeek((short) 1).periodNo((short) 1).teachingPeriodIndexOnDay(0).build();
        SolverTimeSlot d1p2 = SolverTimeSlot.builder().id(2L).dayOfWeek((short) 1).periodNo((short) 2).teachingPeriodIndexOnDay(1).build();
        SolverTimeSlot d1p3 = SolverTimeSlot.builder().id(3L).dayOfWeek((short) 1).periodNo((short) 3).teachingPeriodIndexOnDay(2).build();
        SolverTimeSlot d2p1 = SolverTimeSlot.builder().id(4L).dayOfWeek((short) 2).periodNo((short) 1).teachingPeriodIndexOnDay(0).build();

        LessonOccurrence o1 = LessonOccurrence.builder().id(1L).lessonId(10L).teacher(t).subject(s).classGroupIds(Set.of(1L)).timeSlot(d1p1).room(defaultRoom).build();
        LessonOccurrence o2 = LessonOccurrence.builder().id(2L).lessonId(11L).teacher(t).subject(s).classGroupIds(Set.of(2L)).timeSlot(d1p2).room(defaultRoom).build();
        LessonOccurrence o3 = LessonOccurrence.builder().id(3L).lessonId(12L).teacher(t).subject(s).classGroupIds(Set.of(3L)).timeSlot(d1p3).room(defaultRoom).build();

        constraintVerifier.verifyThat(TimetableConstraintProvider::teacherLoadBalance)
                .given(o1, o2, o3)
                .penalizesBy(3);

        LessonOccurrence o3Moved = LessonOccurrence.builder().id(3L).lessonId(12L).teacher(t).subject(s).classGroupIds(Set.of(3L)).timeSlot(d2p1).room(defaultRoom).build();
        constraintVerifier.verifyThat(TimetableConstraintProvider::teacherLoadBalance)
                .given(o1, o2, o3Moved)
                .penalizesBy(1);
    }

    @Test
    void teacherPreferredSlot_rewardsPreferredSlotPlacement() {
        SolverTeacher t = SolverTeacher.builder().id(1L).fullName("Kamal").build();
        SolverSubject s = SolverSubject.builder().id(1L).code("ENG").nameEn("English").build();
        SolverTimeSlot prefSlot = SolverTimeSlot.builder().id(1L).dayOfWeek((short) 1).periodNo((short) 1).teachingPeriodIndexOnDay(0).build();
        SolverTimeSlot normalSlot = SolverTimeSlot.builder().id(2L).dayOfWeek((short) 1).periodNo((short) 2).teachingPeriodIndexOnDay(1).build();

        SolverTeacherAvailability pref = SolverTeacherAvailability.builder()
                .teacherId(1L).timeSlotId(1L).kind(AvailabilityKind.PREFERRED).build();

        LessonOccurrence inPref = LessonOccurrence.builder().id(1L).lessonId(10L).teacher(t).subject(s).timeSlot(prefSlot).room(defaultRoom).build();
        LessonOccurrence inNormal = LessonOccurrence.builder().id(2L).lessonId(11L).teacher(t).subject(s).timeSlot(normalSlot).room(defaultRoom).build();

        constraintVerifier.verifyThat(TimetableConstraintProvider::teacherPreferredSlot)
                .given(inPref, inNormal, pref)
                .rewardsWith(1);
    }

    @Test
    void classTeacherFirstPeriod_rewardsClassTeacherInPeriodOne() {
        SolverTeacher t = SolverTeacher.builder().id(1L).fullName("Kamal").build();
        SolverSubject s = SolverSubject.builder().id(1L).code("SIN").nameEn("Sinhala").build();
        SolverTimeSlot p1 = SolverTimeSlot.builder().id(1L).dayOfWeek((short) 1).periodNo((short) 1).firstPeriodOfDay(true).teachingPeriodIndexOnDay(0).build();
        SolverTimeSlot p2 = SolverTimeSlot.builder().id(2L).dayOfWeek((short) 1).periodNo((short) 2).firstPeriodOfDay(false).teachingPeriodIndexOnDay(1).build();

        LessonOccurrence homeroomP1 = LessonOccurrence.builder().id(1L).lessonId(10L).teacher(t).subject(s).taughtByClassTeacher(true).timeSlot(p1).room(defaultRoom).build();
        LessonOccurrence nonHomeroomP1 = LessonOccurrence.builder().id(2L).lessonId(11L).teacher(t).subject(s).taughtByClassTeacher(false).timeSlot(p1).room(defaultRoom).build();
        LessonOccurrence homeroomP2 = LessonOccurrence.builder().id(3L).lessonId(10L).teacher(t).subject(s).taughtByClassTeacher(true).timeSlot(p2).room(defaultRoom).build();

        constraintVerifier.verifyThat(TimetableConstraintProvider::classTeacherFirstPeriod)
                .given(homeroomP1, nonHomeroomP1, homeroomP2)
                .rewardsWith(1);
    }

    @Test
    void avoidSameSubjectTwicePerDay_penalizesSeparatePeriodsUnlessDoublePeriod() {
        SolverTeacher t = SolverTeacher.builder().id(1L).fullName("Kamal").build();
        SolverSubject math = SolverSubject.builder().id(1L).code("MATH").nameEn("Mathematics").build();
        SolverTimeSlot p1 = SolverTimeSlot.builder().id(1L).dayOfWeek((short) 1).periodNo((short) 1).teachingPeriodIndexOnDay(0).build();
        SolverTimeSlot p2 = SolverTimeSlot.builder().id(2L).dayOfWeek((short) 1).periodNo((short) 2).teachingPeriodIndexOnDay(1).build();
        SolverTimeSlot p6 = SolverTimeSlot.builder().id(6L).dayOfWeek((short) 1).periodNo((short) 6).teachingPeriodIndexOnDay(4).build();

        LessonOccurrence singleA = LessonOccurrence.builder().id(1L).lessonId(10L).teacher(t).subject(math).timeSlot(p1).room(defaultRoom).build();
        LessonOccurrence singleB = LessonOccurrence.builder().id(2L).lessonId(10L).teacher(t).subject(math).timeSlot(p6).room(defaultRoom).build();

        constraintVerifier.verifyThat(TimetableConstraintProvider::avoidSameSubjectTwicePerDay)
                .given(singleA, singleB)
                .penalizesBy(1);

        LessonOccurrence doubleA = LessonOccurrence.builder().id(3L).lessonId(11L).blockSize((short) 2).blockGroupKey("11:0").blockInnerIndex(0).teacher(t).subject(math).timeSlot(p1).room(defaultRoom).build();
        LessonOccurrence doubleB = LessonOccurrence.builder().id(4L).lessonId(11L).blockSize((short) 2).blockGroupKey("11:0").blockInnerIndex(1).teacher(t).subject(math).timeSlot(p2).room(defaultRoom).build();

        constraintVerifier.verifyThat(TimetableConstraintProvider::avoidSameSubjectTwicePerDay)
                .given(doubleA, doubleB)
                .hasNoImpact();
    }

    @Test
    void constraintWeightOverrides_appliesCustomWeightAndDisabling() {
        SolverTeacher t = SolverTeacher.builder().id(1L).fullName("Kamal").build();
        SolverSubject math = SolverSubject.builder().id(1L).code("MATH").nameEn("Mathematics").heavy(true).build();
        SolverTimeSlot lastSlot = SolverTimeSlot.builder().id(7L).dayOfWeek((short) 1).periodNo((short) 7).lastPeriodOfDay(true).teachingPeriodIndexOnDay(6).build();
        LessonOccurrence heavyInLast = LessonOccurrence.builder()
                .id(1L).lessonId(10L).teacher(t).subject(math).classGroupIds(Set.of(1L))
                .eligibleTimeSlots(List.of(lastSlot)).eligibleRooms(List.of(defaultRoom))
                .timeSlot(lastSlot).room(defaultRoom).build();

        TimetableSolution overriddenSolution = TimetableSolution.builder()
                .teachers(List.of(t))
                .subjects(List.of(math))
                .timeSlots(List.of(lastSlot))
                .rooms(List.of(defaultRoom))
                .lessonOccurrences(List.of(heavyInLast))
                .constraintWeightOverrides(ConstraintWeightOverrides.of(Map.of(
                        ConstraintCodes.HEAVY_SUBJECT_LAST_PERIOD, HardSoftScore.ofSoft(25),
                        ConstraintCodes.SUBJECT_MAX_PER_DAY, HardSoftScore.ZERO,
                        ConstraintCodes.TEACHER_MINIMIZE_GAPS, HardSoftScore.ZERO,
                        ConstraintCodes.TEACHER_BALANCE_LOAD, HardSoftScore.ZERO,
                        ConstraintCodes.TEACHER_PREFERRED_SLOT, HardSoftScore.ZERO,
                        ConstraintCodes.CLASS_TEACHER_FIRST_PERIOD, HardSoftScore.ZERO,
                        ConstraintCodes.AVOID_SAME_SUBJECT_TWICE_DAY, HardSoftScore.ZERO
                )))
                .build();

        SolverFactory<TimetableSolution> solverFactory = SolverFactory.create(new SolverConfig()
                .withSolutionClass(TimetableSolution.class)
                .withEntityClasses(LessonOccurrence.class)
                .withConstraintProviderClass(TimetableConstraintProvider.class));
        SolutionManager<TimetableSolution, HardSoftScore> solutionManager = SolutionManager.create(solverFactory);

        HardSoftScore calculatedScore = solutionManager.update(overriddenSolution);
        assertThat(calculatedScore).isEqualTo(HardSoftScore.ofSoft(-25));
    }
}
