package me.nilushan.timetables_be.solver.service;

import me.nilushan.timetables_be.model.entity.*;
import me.nilushan.timetables_be.solver.dto.PreSolveCheckResult;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Validates input data feasibility before invoking Timefold Solver (FR-6.6).
 */
public interface PreSolveValidator {

    PreSolveCheckResult validate(
            List<TimeSlot> teachingSlots,
            List<Room> rooms,
            List<Lesson> lessons,
            Map<Long, Set<Long>> lessonClassIdsMap,
            Map<Long, Integer> lessonRequiredCapacityMap,
            Map<Long, String> lessonParallelGroupKeyMap,
            Map<Long, Teacher> teacherMap,
            Map<Long, ClassGroup> classGroupMap,
            Map<Long, Subject> subjectMap,
            List<TeacherAvailability> availabilities
    );
}
