package me.nilushan.timetables_be.solver.constraints;

import ai.timefold.solver.core.api.score.stream.Constraint;
import ai.timefold.solver.core.api.score.stream.ConstraintFactory;
import ai.timefold.solver.core.api.score.stream.ConstraintProvider;

/**
 * Aggregates modular hard and soft constraints for Sri Lankan school timetabling.
 */
public class TimetableConstraintProvider implements ConstraintProvider {

    private final TeacherConflictConstraint teacherConflict = new TeacherConflictConstraint();
    private final ClassConflictConstraint classConflict = new ClassConflictConstraint();
    private final TeacherUnavailableConstraint teacherUnavailable = new TeacherUnavailableConstraint();
    private final TeacherMaxPeriodsPerDayConstraint teacherMaxPeriodsPerDay = new TeacherMaxPeriodsPerDayConstraint();
    private final ParallelGroupSyncConstraint parallelGroupSync = new ParallelGroupSyncConstraint();
    private final DoublePeriodConstraint doublePeriod = new DoublePeriodConstraint();
    private final RoomConflictConstraint roomConflict = new RoomConflictConstraint();
    private final RoomRequirementConstraint roomRequirement = new RoomRequirementConstraint();
    private final RoomCapacityConstraint roomCapacity = new RoomCapacityConstraint();

    private final SubjectMaxPerDayConstraint subjectMaxPerDay = new SubjectMaxPerDayConstraint();
    private final HeavySubjectLastPeriodConstraint heavySubjectLastPeriod = new HeavySubjectLastPeriodConstraint();
    private final TeacherGapsConstraint teacherGaps = new TeacherGapsConstraint();
    private final TeacherLoadBalanceConstraint teacherLoadBalance = new TeacherLoadBalanceConstraint();
    private final TeacherPreferredSlotConstraint teacherPreferredSlot = new TeacherPreferredSlotConstraint();
    private final ClassTeacherFirstPeriodConstraint classTeacherFirstPeriod = new ClassTeacherFirstPeriodConstraint();
    private final AvoidSameSubjectTwicePerDayConstraint avoidSameSubjectTwicePerDay = new AvoidSameSubjectTwicePerDayConstraint();

    @Override
    public Constraint[] defineConstraints(ConstraintFactory constraintFactory) {
        return new Constraint[] {
                // Hard constraints
                teacherConflict(constraintFactory),
                classConflict(constraintFactory),
                teacherUnavailable(constraintFactory),
                teacherMaxPeriodsPerDay(constraintFactory),
                parallelGroupSync(constraintFactory),
                doublePeriod(constraintFactory),
                roomConflict(constraintFactory),
                roomRequirement(constraintFactory),
                roomCapacity(constraintFactory),
                // Soft constraints
                subjectMaxPerDay(constraintFactory),
                heavySubjectLastPeriod(constraintFactory),
                teacherGaps(constraintFactory),
                teacherLoadBalance(constraintFactory),
                teacherPreferredSlot(constraintFactory),
                classTeacherFirstPeriod(constraintFactory),
                avoidSameSubjectTwicePerDay(constraintFactory)
        };
    }

    public Constraint teacherConflict(ConstraintFactory cf) {
        return teacherConflict.build(cf);
    }

    public Constraint classConflict(ConstraintFactory cf) {
        return classConflict.build(cf);
    }

    public Constraint teacherUnavailable(ConstraintFactory cf) {
        return teacherUnavailable.build(cf);
    }

    public Constraint teacherMaxPeriodsPerDay(ConstraintFactory cf) {
        return teacherMaxPeriodsPerDay.build(cf);
    }

    public Constraint parallelGroupSync(ConstraintFactory cf) {
        return parallelGroupSync.build(cf);
    }

    public Constraint doublePeriod(ConstraintFactory cf) {
        return doublePeriod.build(cf);
    }

    public Constraint roomConflict(ConstraintFactory cf) {
        return roomConflict.build(cf);
    }

    public Constraint roomRequirement(ConstraintFactory cf) {
        return roomRequirement.build(cf);
    }

    public Constraint roomCapacity(ConstraintFactory cf) {
        return roomCapacity.build(cf);
    }

    public Constraint subjectMaxPerDay(ConstraintFactory cf) {
        return subjectMaxPerDay.build(cf);
    }

    public Constraint heavySubjectLastPeriod(ConstraintFactory cf) {
        return heavySubjectLastPeriod.build(cf);
    }

    public Constraint teacherGaps(ConstraintFactory cf) {
        return teacherGaps.build(cf);
    }

    public Constraint teacherLoadBalance(ConstraintFactory cf) {
        return teacherLoadBalance.build(cf);
    }

    public Constraint teacherPreferredSlot(ConstraintFactory cf) {
        return teacherPreferredSlot.build(cf);
    }

    public Constraint classTeacherFirstPeriod(ConstraintFactory cf) {
        return classTeacherFirstPeriod.build(cf);
    }

    public Constraint avoidSameSubjectTwicePerDay(ConstraintFactory cf) {
        return avoidSameSubjectTwicePerDay.build(cf);
    }
}
