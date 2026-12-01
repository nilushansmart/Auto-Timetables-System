package me.nilushan.timetables_be.solver.constraints;

import ai.timefold.solver.core.api.score.stream.Constraint;
import ai.timefold.solver.core.api.score.stream.ConstraintFactory;
import ai.timefold.solver.core.api.score.stream.ConstraintProvider;

/**
 * Aggregates modular hard and soft constraints for the Timefold Timetable Solver.
 */
public class TimetableConstraintProvider implements ConstraintProvider {

    private final TeacherConflictConstraint teacherConflict = new TeacherConflictConstraint();
    private final ClassConflictConstraint classConflict = new ClassConflictConstraint();
    private final TeacherUnavailableConstraint teacherUnavailable = new TeacherUnavailableConstraint();
    private final TeacherMaxPeriodsPerDayConstraint teacherMaxPeriodsPerDay = new TeacherMaxPeriodsPerDayConstraint();

    private final SubjectMaxPerDayConstraint subjectMaxPerDay = new SubjectMaxPerDayConstraint();
    private final HeavySubjectLastPeriodConstraint heavySubjectLastPeriod = new HeavySubjectLastPeriodConstraint();
    private final TeacherGapsConstraint teacherGaps = new TeacherGapsConstraint();
    private final TeacherLoadBalanceConstraint teacherLoadBalance = new TeacherLoadBalanceConstraint();

    @Override
    public Constraint[] defineConstraints(ConstraintFactory constraintFactory) {
        return new Constraint[] {
                // Hard constraints
                teacherConflict(constraintFactory),
                classConflict(constraintFactory),
                teacherUnavailable(constraintFactory),
                teacherMaxPeriodsPerDay(constraintFactory),
                // Soft constraints
                subjectMaxPerDay(constraintFactory),
                heavySubjectLastPeriod(constraintFactory),
                teacherGaps(constraintFactory),
                teacherLoadBalance(constraintFactory)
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
}
