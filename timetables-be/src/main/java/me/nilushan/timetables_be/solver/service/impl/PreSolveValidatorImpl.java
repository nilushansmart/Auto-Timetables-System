package me.nilushan.timetables_be.solver.service.impl;

import me.nilushan.timetables_be.model.entity.*;
import me.nilushan.timetables_be.model.enums.AvailabilityKind;
import me.nilushan.timetables_be.solver.dto.PreSolveCheckResult;
import me.nilushan.timetables_be.solver.dto.PreSolveIssue;
import me.nilushan.timetables_be.solver.service.PreSolveValidator;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

@Service
public class PreSolveValidatorImpl implements PreSolveValidator {

    @Override
    public PreSolveCheckResult validate(
            List<TimeSlot> teachingSlots,
            List<Lesson> lessons,
            Map<Long, Set<Long>> lessonClassIdsMap,
            Map<Long, Teacher> teacherMap,
            Map<Long, ClassGroup> classGroupMap,
            Map<Long, Subject> subjectMap,
            List<TeacherAvailability> availabilities
    ) {
        List<PreSolveIssue> errors = new ArrayList<>();
        List<PreSolveIssue> warnings = new ArrayList<>();

        if (teachingSlots == null || teachingSlots.isEmpty()) {
            errors.add(new PreSolveIssue("NO_TEACHING_SLOTS",
                    "No TEACHING time slots are configured for this school. Please configure the weekly time grid first."));
        }
        if (lessons == null || lessons.isEmpty()) {
            errors.add(new PreSolveIssue("NO_LESSONS",
                    "No lessons exist for the selected term's academic year."));
        }
        if (!errors.isEmpty()) {
            return PreSolveCheckResult.invalid(errors, warnings);
        }

        int totalTeachingSlots = teachingSlots.size();
        Set<Long> teachingSlotIds = teachingSlots.stream()
                .map(TimeSlot::getId)
                .collect(Collectors.toSet());

        Map<Short, List<TimeSlot>> slotsByDay = teachingSlots.stream()
                .collect(Collectors.groupingBy(TimeSlot::getDayOfWeek));
        int distinctTeachingDays = slotsByDay.size();

        Map<Long, Set<Long>> unavailableTeachingSlotsByTeacher = new HashMap<>();
        if (availabilities != null) {
            for (TeacherAvailability avail : availabilities) {
                if (avail.getKind() == AvailabilityKind.UNAVAILABLE
                        && avail.getId() != null
                        && teachingSlotIds.contains(avail.getId().getTimeSlotId())) {
                    unavailableTeachingSlotsByTeacher
                            .computeIfAbsent(avail.getId().getTeacherId(), k -> new HashSet<>())
                            .add(avail.getId().getTimeSlotId());
                }
            }
        }

        Map<Long, Integer> periodsPerTeacher = new HashMap<>();
        Map<Long, Integer> periodsPerClass = new HashMap<>();

        for (Lesson lesson : lessons) {
            Subject subject = subjectMap.get(lesson.getSubjectId());
            String subjectLabel = subject != null ? subject.getNameEn() + " (" + subject.getCode() + ")" : "Subject #" + lesson.getSubjectId();

            Teacher teacher = teacherMap.get(lesson.getTeacherId());
            if (teacher == null) {
                errors.add(new PreSolveIssue("TEACHER_NOT_FOUND",
                        String.format("Lesson #%d (%s) references missing teacher ID %d.",
                                lesson.getId(), subjectLabel, lesson.getTeacherId())));
            } else {
                periodsPerTeacher.merge(teacher.getId(), (int) lesson.getPeriodsPerWeek(), Integer::sum);
                if (Boolean.FALSE.equals(teacher.getActive())) {
                    warnings.add(new PreSolveIssue("INACTIVE_TEACHER",
                            String.format("Teacher %s is marked inactive but is assigned to Lesson #%d (%s).",
                                    teacher.getFullName(), lesson.getId(), subjectLabel)));
                }
            }

            Set<Long> classIds = lessonClassIdsMap.getOrDefault(lesson.getId(), Set.of());
            if (classIds.isEmpty()) {
                errors.add(new PreSolveIssue("LESSON_WITHOUT_CLASSES",
                        String.format("Lesson #%d (%s) has no linked classes.", lesson.getId(), subjectLabel)));
            } else {
                for (Long classId : classIds) {
                    periodsPerClass.merge(classId, (int) lesson.getPeriodsPerWeek(), Integer::sum);
                }
            }

            int maxPerDayCapacity = lesson.getMaxPerDay() * distinctTeachingDays;
            if (lesson.getPeriodsPerWeek() > maxPerDayCapacity) {
                String classNames = classIds.stream()
                        .map(cid -> {
                            ClassGroup cg = classGroupMap.get(cid);
                            return cg != null ? cg.getName() : "Class #" + cid;
                        })
                        .collect(Collectors.joining(", "));
                warnings.add(new PreSolveIssue("SUBJECT_MAX_PER_DAY_EXCEEDED",
                        String.format("Lesson #%d (%s for %s) requires %d periods/week, which exceeds max %d/day across %d teaching days (soft constraint will incur penalty).",
                                lesson.getId(), subjectLabel, classNames.isEmpty() ? "unassigned class" : classNames,
                                lesson.getPeriodsPerWeek(), lesson.getMaxPerDay(), distinctTeachingDays)));
            }
        }

        // Teacher capacity checks
        for (Map.Entry<Long, Integer> entry : periodsPerTeacher.entrySet()) {
            Long teacherId = entry.getKey();
            int assignedPeriods = entry.getValue();
            Teacher teacher = teacherMap.get(teacherId);
            if (teacher == null) {
                continue;
            }

            Set<Long> unavailableSlots = unavailableTeachingSlotsByTeacher.getOrDefault(teacherId, Set.of());
            int availableSlotsCount = totalTeachingSlots - unavailableSlots.size();

            if (assignedPeriods > availableSlotsCount) {
                errors.add(new PreSolveIssue("TEACHER_SLOT_SHORTAGE",
                        String.format("Teacher %s is assigned %d periods/week, but only has %d available teaching slots (%d total minus %d unavailable).",
                                teacher.getFullName(), assignedPeriods, availableSlotsCount,
                                totalTeachingSlots, unavailableSlots.size())));
            }

            if (teacher.getMaxPeriodsWeek() != null && assignedPeriods > teacher.getMaxPeriodsWeek()) {
                errors.add(new PreSolveIssue("TEACHER_WEEKLY_OVERLOAD",
                        String.format("Teacher %s is assigned %d periods/week, exceeding their weekly limit of %d.",
                                teacher.getFullName(), assignedPeriods, teacher.getMaxPeriodsWeek())));
            }

            if (teacher.getMaxPeriodsDay() != null) {
                int dailyCappedCapacity = 0;
                for (List<TimeSlot> daySlots : slotsByDay.values()) {
                    int dayAvailable = (int) daySlots.stream()
                            .filter(s -> !unavailableSlots.contains(s.getId()))
                            .count();
                    dailyCappedCapacity += Math.min(dayAvailable, teacher.getMaxPeriodsDay());
                }
                if (assignedPeriods > dailyCappedCapacity) {
                    errors.add(new PreSolveIssue("TEACHER_DAILY_CAPACITY_OVERLOAD",
                            String.format("Teacher %s is assigned %d periods/week, exceeding their daily-capped weekly capacity of %d (max %d periods/day across available days).",
                                    teacher.getFullName(), assignedPeriods, dailyCappedCapacity, teacher.getMaxPeriodsDay())));
                }
            }
        }

        // Class capacity checks
        for (Map.Entry<Long, Integer> entry : periodsPerClass.entrySet()) {
            Long classId = entry.getKey();
            int assignedPeriods = entry.getValue();
            if (assignedPeriods > totalTeachingSlots) {
                ClassGroup cg = classGroupMap.get(classId);
                String className = cg != null ? cg.getName() : "Class #" + classId;
                errors.add(new PreSolveIssue("CLASS_SLOT_SHORTAGE",
                        String.format("Class %s requires %d periods/week, but only %d teaching slots exist in the weekly grid.",
                                className, assignedPeriods, totalTeachingSlots)));
            }
        }

        if (!errors.isEmpty()) {
            return PreSolveCheckResult.invalid(errors, warnings);
        }
        return PreSolveCheckResult.ok(warnings);
    }
}
