package me.nilushan.timetables_be.solver.service.impl;

import me.nilushan.timetables_be.model.entity.*;
import me.nilushan.timetables_be.model.enums.AvailabilityKind;
import me.nilushan.timetables_be.model.enums.RoomType;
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
            List<Room> rooms,
            List<Lesson> lessons,
            Map<Long, Set<Long>> lessonClassIdsMap,
            Map<Long, Integer> lessonRequiredCapacityMap,
            Map<Long, String> lessonParallelGroupKeyMap,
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
        if (rooms == null || rooms.isEmpty()) {
            errors.add(new PreSolveIssue("NO_ROOMS",
                    "No rooms are configured for this school. Please create at least one room before solving."));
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

        boolean hasConsecutiveTeachingPair = hasConsecutiveTeachingPair(slotsByDay);

        Map<Long, Room> roomMap = rooms.stream()
                .collect(Collectors.toMap(Room::getId, r -> r));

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
        // Per class: non-parallel lesson periods + max(periodsPerWeek) per distinct parallelGroupKey
        Map<Long, Integer> ungroupedPeriodsPerClass = new HashMap<>();
        Map<Long, Map<String, Integer>> parallelPeriodsPerClass = new HashMap<>();
        Map<RoomType, Integer> periodsByRoomType = new EnumMap<>(RoomType.class);
        Map<String, List<Lesson>> lessonsByParallelGroup = new HashMap<>();

        for (Lesson lesson : lessons) {
            Subject subject = subjectMap.get(lesson.getSubjectId());
            String subjectLabel = subject != null
                    ? subject.getNameEn() + " (" + subject.getCode() + ")"
                    : "Subject #" + lesson.getSubjectId();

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
            String parallelKey = lessonParallelGroupKeyMap != null
                    ? lessonParallelGroupKeyMap.get(lesson.getId())
                    : null;
            if (parallelKey != null) {
                lessonsByParallelGroup.computeIfAbsent(parallelKey, k -> new ArrayList<>()).add(lesson);
            }

            if (classIds.isEmpty()) {
                errors.add(new PreSolveIssue("LESSON_WITHOUT_CLASSES",
                        String.format("Lesson #%d (%s) has no linked classes.", lesson.getId(), subjectLabel)));
            } else {
                int periods = lesson.getPeriodsPerWeek();
                for (Long classId : classIds) {
                    if (parallelKey == null) {
                        ungroupedPeriodsPerClass.merge(classId, periods, Integer::sum);
                    } else {
                        parallelPeriodsPerClass
                                .computeIfAbsent(classId, k -> new HashMap<>())
                                .merge(parallelKey, periods, Math::max);
                    }
                }
            }

            if (lesson.getBlockSize() != null && lesson.getBlockSize() >= 2 && !hasConsecutiveTeachingPair) {
                errors.add(new PreSolveIssue("NO_CONSECUTIVE_SLOTS_FOR_DOUBLE_PERIOD",
                        String.format("Lesson #%d (%s) requires double periods (block_size=%d), but no consecutive TEACHING slots exist without an interval.",
                                lesson.getId(), subjectLabel, lesson.getBlockSize())));
            }

            // Room existence, type & capacity checks
            int requiredCap = lessonRequiredCapacityMap != null
                    ? lessonRequiredCapacityMap.getOrDefault(lesson.getId(), 0)
                    : 0;
            if (lesson.getFixedRoomId() != null) {
                Room fixed = roomMap.get(lesson.getFixedRoomId());
                if (fixed == null) {
                    errors.add(new PreSolveIssue("FIXED_ROOM_NOT_FOUND",
                            String.format("Lesson #%d (%s) specifies missing fixed room ID %d.",
                                    lesson.getId(), subjectLabel, lesson.getFixedRoomId())));
                } else if (requiredCap > 0 && fixed.getCapacity() != null && fixed.getCapacity() < requiredCap) {
                    errors.add(new PreSolveIssue("FIXED_ROOM_CAPACITY_TOO_SMALL",
                            String.format("Lesson #%d (%s) needs %d seats, exceeding fixed room '%s' capacity of %d.",
                                    lesson.getId(), subjectLabel, requiredCap, fixed.getName(), fixed.getCapacity())));
                }
            } else {
                boolean hasEligibleRoom = rooms.stream().anyMatch(r ->
                        (lesson.getRequiredRoomType() == null || r.getType() == lesson.getRequiredRoomType())
                                && (requiredCap <= 0 || r.getCapacity() == null || r.getCapacity() >= requiredCap));
                if (!hasEligibleRoom) {
                    errors.add(new PreSolveIssue("NO_MATCHING_ROOM",
                            String.format("Lesson #%d (%s) has no eligible room (type=%s, minCapacity=%d).",
                                    lesson.getId(), subjectLabel, lesson.getRequiredRoomType(), requiredCap)));
                }
            }

            if (lesson.getRequiredRoomType() != null) {
                periodsByRoomType.merge(lesson.getRequiredRoomType(), (int) lesson.getPeriodsPerWeek(), Integer::sum);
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
                        String.format("Lesson #%d (%s for %s) requires %d periods/week, exceeding max %d/day across %d teaching days.",
                                lesson.getId(), subjectLabel, classNames.isEmpty() ? "unassigned class" : classNames,
                                lesson.getPeriodsPerWeek(), lesson.getMaxPerDay(), distinctTeachingDays)));
            }
        }

        // Parallel group consistency checks
        for (Map.Entry<String, List<Lesson>> entry : lessonsByParallelGroup.entrySet()) {
            List<Lesson> groupLessons = entry.getValue();
            if (groupLessons.size() <= 1) {
                continue;
            }
            Set<Short> distinctPeriods = groupLessons.stream()
                    .map(Lesson::getPeriodsPerWeek)
                    .collect(Collectors.toSet());
            if (distinctPeriods.size() > 1) {
                errors.add(new PreSolveIssue("PARALLEL_GROUP_PERIOD_MISMATCH",
                        String.format("Parallel group '%s' has lessons with differing periods_per_week (%s). All parallel lessons must match.",
                                entry.getKey(), distinctPeriods)));
            }
            if (groupLessons.size() > rooms.size()) {
                errors.add(new PreSolveIssue("PARALLEL_GROUP_ROOM_SHORTAGE",
                        String.format("Parallel group '%s' runs %d lessons simultaneously, but only %d rooms exist.",
                                entry.getKey(), groupLessons.size(), rooms.size())));
            }
            Set<Long> distinctTeachers = new HashSet<>();
            for (Lesson gl : groupLessons) {
                if (!distinctTeachers.add(gl.getTeacherId())) {
                    Teacher t = teacherMap.get(gl.getTeacherId());
                    String tName = t != null ? t.getFullName() : "Teacher #" + gl.getTeacherId();
                    errors.add(new PreSolveIssue("PARALLEL_GROUP_TEACHER_CLASH",
                            String.format("Teacher %s is assigned to multiple parallel lessons in group '%s'.",
                                    tName, entry.getKey())));
                    break;
                }
            }
        }

        // Room-type total capacity check
        for (Map.Entry<RoomType, Integer> entry : periodsByRoomType.entrySet()) {
            RoomType rType = entry.getKey();
            long roomCount = rooms.stream().filter(r -> r.getType() == rType).count();
            if (roomCount > 0 && entry.getValue() > roomCount * totalTeachingSlots) {
                errors.add(new PreSolveIssue("ROOM_TYPE_SLOT_SHORTAGE",
                        String.format("Lessons requiring room type %s need %d periods/week, exceeding %d total weekly room-slots.",
                                rType, entry.getValue(), roomCount * totalTeachingSlots)));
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

        // Class capacity checks (counting each parallel group once per class)
        Set<Long> allClassIds = new HashSet<>(ungroupedPeriodsPerClass.keySet());
        allClassIds.addAll(parallelPeriodsPerClass.keySet());
        for (Long classId : allClassIds) {
            int ungrouped = ungroupedPeriodsPerClass.getOrDefault(classId, 0);
            int parallel = parallelPeriodsPerClass.getOrDefault(classId, Map.of()).values().stream()
                    .mapToInt(Integer::intValue)
                    .sum();
            int effectiveTotal = ungrouped + parallel;
            if (effectiveTotal > totalTeachingSlots) {
                ClassGroup cg = classGroupMap.get(classId);
                String className = cg != null ? cg.getName() : "Class #" + classId;
                errors.add(new PreSolveIssue("CLASS_SLOT_SHORTAGE",
                        String.format("Class %s requires %d periods/week (accounting for parallel groups), but only %d teaching slots exist in the weekly grid.",
                                className, effectiveTotal, totalTeachingSlots)));
            }
        }

        if (!errors.isEmpty()) {
            return PreSolveCheckResult.invalid(errors, warnings);
        }
        return PreSolveCheckResult.ok(warnings);
    }

    private boolean hasConsecutiveTeachingPair(Map<Short, List<TimeSlot>> slotsByDay) {
        for (List<TimeSlot> daySlots : slotsByDay.values()) {
            List<TimeSlot> sorted = daySlots.stream()
                    .sorted(Comparator.comparing(TimeSlot::getPeriodNo))
                    .toList();
            for (int i = 1; i < sorted.size(); i++) {
                if (sorted.get(i).getPeriodNo() == sorted.get(i - 1).getPeriodNo() + 1) {
                    return true;
                }
            }
        }
        return false;
    }
}
