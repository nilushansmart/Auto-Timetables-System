package me.nilushan.timetables_be.service.impl;

import lombok.RequiredArgsConstructor;
import me.nilushan.timetables_be.dto.timetable.ClashCheckResult;
import me.nilushan.timetables_be.dto.timetable.SlotClashCheckItem;
import me.nilushan.timetables_be.exception.ConflictException;
import me.nilushan.timetables_be.exception.ResourceNotFoundException;
import me.nilushan.timetables_be.model.entity.*;
import me.nilushan.timetables_be.model.enums.AvailabilityKind;
import me.nilushan.timetables_be.model.enums.SlotType;
import me.nilushan.timetables_be.repository.*;
import me.nilushan.timetables_be.service.ClashDetectionService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
@RequiredArgsConstructor
public class ClashDetectionServiceImpl implements ClashDetectionService {

    private final TimetableEntryRepository timetableEntryRepository;
    private final LessonRepository lessonRepository;
    private final LessonClassRepository lessonClassRepository;
    private final TimeSlotRepository timeSlotRepository;
    private final TeacherRepository teacherRepository;
    private final TeacherAvailabilityRepository teacherAvailabilityRepository;
    private final RoomRepository roomRepository;
    private final ClassGroupRepository classGroupRepository;
    private final SubjectRepository subjectRepository;

    @Override
    @Transactional(readOnly = true)
    public void validateNoClash(Long schoolId, Long versionId, Long lessonId, Long timeSlotId, Long roomId, Long excludeEntryId) {
        ClashCheckResult result = checkClash(schoolId, versionId, lessonId, timeSlotId, roomId, excludeEntryId);
        if (result.hasClash()) {
            throw new ConflictException(result.reason());
        }
    }

    @Override
    @Transactional(readOnly = true)
    public ClashCheckResult checkClash(Long schoolId, Long versionId, Long lessonId, Long timeSlotId, Long roomId, Long excludeEntryId) {
        TimeSlot slot = timeSlotRepository.findBySchoolIdAndId(schoolId, timeSlotId)
                .orElseThrow(() -> new ResourceNotFoundException("TimeSlot", timeSlotId));

        // 1. Teaching Slot Check (FR-5.7)
        if (slot.getSlotType() != SlotType.TEACHING) {
            return ClashCheckResult.conflict(
                    "NON_TEACHING_SLOT",
                    String.format("Cannot place lesson in day %d period %d: slot type is %s (only TEACHING slots are allowed)",
                            slot.getDayOfWeek(), slot.getPeriodNo(), slot.getSlotType())
            );
        }

        Lesson targetLesson = lessonRepository.findBySchoolIdAndId(schoolId, lessonId)
                .orElseThrow(() -> new ResourceNotFoundException("Lesson", lessonId));

        Teacher teacher = teacherRepository.findBySchoolIdAndId(schoolId, targetLesson.getTeacherId())
                .orElseThrow(() -> new ResourceNotFoundException("Teacher", targetLesson.getTeacherId()));

        // 2. Teacher Availability Check (FR-5.5)
        Optional<TeacherAvailability> availabilityOpt = teacherAvailabilityRepository
                .findByIdTeacherIdAndIdTimeSlotId(teacher.getId(), slot.getId());
        if (availabilityOpt.isPresent() && availabilityOpt.get().getKind() == AvailabilityKind.UNAVAILABLE) {
            return ClashCheckResult.conflict(
                    "TEACHER_UNAVAILABLE",
                    String.format("Teacher %s (%s) is marked UNAVAILABLE on day %d period %d",
                            teacher.getFullName(), teacher.getShortCode() != null ? teacher.getShortCode() : "",
                            slot.getDayOfWeek(), slot.getPeriodNo())
            );
        }

        // Get all other entries in this version and time slot
        List<TimetableEntry> slotEntries = timetableEntryRepository.findByVersionIdAndTimeSlotId(versionId, timeSlotId)
                .stream()
                .filter(e -> excludeEntryId == null || !e.getId().equals(excludeEntryId))
                .toList();

        // 3. Teacher Double-Booking Check (FR-5.1)
        for (TimetableEntry entry : slotEntries) {
            Lesson existingLesson = lessonRepository.findById(entry.getLessonId()).orElse(null);
            if (existingLesson != null && existingLesson.getTeacherId().equals(targetLesson.getTeacherId())) {
                Subject existingSubject = subjectRepository.findById(existingLesson.getSubjectId()).orElse(null);
                String subName = existingSubject != null ? existingSubject.getNameEn() : "Lesson " + existingLesson.getId();
                return ClashCheckResult.conflict(
                        "TEACHER_DOUBLE_BOOKING",
                        String.format("Teacher clash: %s is already scheduled for '%s' on day %d period %d",
                                teacher.getFullName(), subName, slot.getDayOfWeek(), slot.getPeriodNo())
                );
            }
        }

        // 4. Room Double-Booking Check (FR-5.3)
        if (roomId != null) {
            Room room = roomRepository.findBySchoolIdAndId(schoolId, roomId)
                    .orElseThrow(() -> new ResourceNotFoundException("Room", roomId));

            for (TimetableEntry entry : slotEntries) {
                if (entry.getRoomId() != null && entry.getRoomId().equals(roomId)) {
                    return ClashCheckResult.conflict(
                            "ROOM_DOUBLE_BOOKING",
                            String.format("Room clash: Room '%s' is already occupied on day %d period %d",
                                    room.getName(), slot.getDayOfWeek(), slot.getPeriodNo())
                    );
                }
            }
        }

        // 5. Class Double-Booking & Parallel Lesson Group Exception (FR-5.2)
        List<Long> targetClassGroupIds = lessonClassRepository.findByIdLessonId(targetLesson.getId()).stream()
                .map(lc -> lc.getId().getClassGroupId())
                .toList();

        for (TimetableEntry entry : slotEntries) {
            Lesson existingLesson = lessonRepository.findById(entry.getLessonId()).orElse(null);
            if (existingLesson == null) continue;

            List<Long> existingClassGroupIds = lessonClassRepository.findByIdLessonId(existingLesson.getId()).stream()
                    .map(lc -> lc.getId().getClassGroupId())
                    .toList();

            Set<Long> sharedClassIds = new HashSet<>(targetClassGroupIds);
            sharedClassIds.retainAll(existingClassGroupIds);

            if (!sharedClassIds.isEmpty()) {
                // Lessons in the same lesson_group may share a slot for the same class (e.g. religion, basket)
                boolean sameGroup = targetLesson.getLessonGroupId() != null
                        && existingLesson.getLessonGroupId() != null
                        && targetLesson.getLessonGroupId().equals(existingLesson.getLessonGroupId());

                if (!sameGroup) {
                    Long conflictingClassId = sharedClassIds.iterator().next();
                    ClassGroup conflictingClass = classGroupRepository.findById(conflictingClassId).orElse(null);
                    String className = conflictingClass != null ? conflictingClass.getName() : "Class " + conflictingClassId;
                    Subject existingSubject = subjectRepository.findById(existingLesson.getSubjectId()).orElse(null);
                    String subName = existingSubject != null ? existingSubject.getNameEn() : "Lesson " + existingLesson.getId();

                    return ClashCheckResult.conflict(
                            "CLASS_DOUBLE_BOOKING",
                            String.format("Class clash: %s is already scheduled for '%s' on day %d period %d",
                                    className, subName, slot.getDayOfWeek(), slot.getPeriodNo())
                    );
                }
            }
        }

        return ClashCheckResult.ok();
    }

    @Override
    @Transactional(readOnly = true)
    public List<SlotClashCheckItem> checkClashesBatch(Long schoolId, Long versionId, Long lessonId, List<Long> timeSlotIds, Long roomId, Long excludeEntryId) {
        if (timeSlotIds == null || timeSlotIds.isEmpty()) {
            return List.of();
        }

        Map<Long, TimeSlot> slotMap = new HashMap<>();
        for (TimeSlot ts : timeSlotRepository.findBySchoolIdOrderByDayOfWeekAscPeriodNoAsc(schoolId)) {
            slotMap.put(ts.getId(), ts);
        }

        Lesson targetLesson = lessonRepository.findBySchoolIdAndId(schoolId, lessonId)
                .orElseThrow(() -> new ResourceNotFoundException("Lesson", lessonId));
        Teacher teacher = teacherRepository.findBySchoolIdAndId(schoolId, targetLesson.getTeacherId())
                .orElseThrow(() -> new ResourceNotFoundException("Teacher", targetLesson.getTeacherId()));
        Room targetRoom = roomId != null
                ? roomRepository.findBySchoolIdAndId(schoolId, roomId)
                        .orElseThrow(() -> new ResourceNotFoundException("Room", roomId))
                : null;

        Set<Long> unavailableSlotIds = new HashSet<>();
        for (TeacherAvailability ta : teacherAvailabilityRepository.findByIdTeacherId(teacher.getId())) {
            if (ta.getKind() == AvailabilityKind.UNAVAILABLE && ta.getId() != null) {
                unavailableSlotIds.add(ta.getId().getTimeSlotId());
            }
        }

        List<TimetableEntry> versionEntries = timetableEntryRepository.findByVersionId(versionId).stream()
                .filter(e -> excludeEntryId == null || !e.getId().equals(excludeEntryId))
                .toList();

        Map<Long, List<TimetableEntry>> entriesBySlot = new HashMap<>();
        Set<Long> referencedLessonIds = new HashSet<>();
        referencedLessonIds.add(targetLesson.getId());
        for (TimetableEntry entry : versionEntries) {
            entriesBySlot.computeIfAbsent(entry.getTimeSlotId(), k -> new ArrayList<>()).add(entry);
            referencedLessonIds.add(entry.getLessonId());
        }

        Map<Long, Lesson> lessonById = new HashMap<>();
        Set<Long> referencedSubjectIds = new HashSet<>();
        for (Lesson l : lessonRepository.findAllById(referencedLessonIds)) {
            lessonById.put(l.getId(), l);
            referencedSubjectIds.add(l.getSubjectId());
        }

        Map<Long, List<Long>> classIdsByLesson = new HashMap<>();
        Set<Long> referencedClassIds = new HashSet<>();
        for (LessonClass lc : lessonClassRepository.findByIdLessonIdIn(referencedLessonIds)) {
            classIdsByLesson.computeIfAbsent(lc.getId().getLessonId(), k -> new ArrayList<>()).add(lc.getId().getClassGroupId());
            referencedClassIds.add(lc.getId().getClassGroupId());
        }

        Map<Long, Subject> subjectById = new HashMap<>();
        for (Subject s : subjectRepository.findAllById(referencedSubjectIds)) {
            subjectById.put(s.getId(), s);
        }

        Map<Long, ClassGroup> classById = new HashMap<>();
        for (ClassGroup cg : classGroupRepository.findAllById(referencedClassIds)) {
            classById.put(cg.getId(), cg);
        }

        List<Long> targetClassGroupIds = classIdsByLesson.getOrDefault(targetLesson.getId(), List.of());

        List<SlotClashCheckItem> results = new ArrayList<>(timeSlotIds.size());
        for (Long slotId : timeSlotIds) {
            TimeSlot slot = slotMap.get(slotId);
            if (slot == null) {
                throw new ResourceNotFoundException("TimeSlot", slotId);
            }
            if (slot.getSlotType() != SlotType.TEACHING) {
                results.add(new SlotClashCheckItem(slotId, true, "NON_TEACHING_SLOT",
                        String.format("Cannot place lesson in day %d period %d: slot type is %s (only TEACHING slots are allowed)",
                                slot.getDayOfWeek(), slot.getPeriodNo(), slot.getSlotType())));
                continue;
            }
            if (unavailableSlotIds.contains(slotId)) {
                results.add(new SlotClashCheckItem(slotId, true, "TEACHER_UNAVAILABLE",
                        String.format("Teacher %s (%s) is marked UNAVAILABLE on day %d period %d",
                                teacher.getFullName(), teacher.getShortCode() != null ? teacher.getShortCode() : "",
                                slot.getDayOfWeek(), slot.getPeriodNo())));
                continue;
            }

            List<TimetableEntry> slotEntries = entriesBySlot.getOrDefault(slotId, List.of());
            SlotClashCheckItem item = null;

            for (TimetableEntry entry : slotEntries) {
                Lesson existing = lessonById.get(entry.getLessonId());
                if (existing != null && existing.getTeacherId().equals(targetLesson.getTeacherId())) {
                    Subject sub = subjectById.get(existing.getSubjectId());
                    String subName = sub != null ? sub.getNameEn() : "Lesson " + existing.getId();
                    item = new SlotClashCheckItem(slotId, true, "TEACHER_DOUBLE_BOOKING",
                            String.format("Teacher clash: %s is already scheduled for '%s' on day %d period %d",
                                    teacher.getFullName(), subName, slot.getDayOfWeek(), slot.getPeriodNo()));
                    break;
                }
            }

            if (item == null && targetRoom != null) {
                for (TimetableEntry entry : slotEntries) {
                    if (entry.getRoomId() != null && entry.getRoomId().equals(roomId)) {
                        item = new SlotClashCheckItem(slotId, true, "ROOM_DOUBLE_BOOKING",
                                String.format("Room clash: Room '%s' is already occupied on day %d period %d",
                                        targetRoom.getName(), slot.getDayOfWeek(), slot.getPeriodNo()));
                        break;
                    }
                }
            }

            if (item == null && !targetClassGroupIds.isEmpty()) {
                for (TimetableEntry entry : slotEntries) {
                    Lesson existing = lessonById.get(entry.getLessonId());
                    if (existing == null) continue;
                    List<Long> existingClassIds = classIdsByLesson.getOrDefault(existing.getId(), List.of());
                    Set<Long> shared = new HashSet<>(targetClassGroupIds);
                    shared.retainAll(existingClassIds);
                    if (!shared.isEmpty()) {
                        boolean sameGroup = targetLesson.getLessonGroupId() != null
                                && existing.getLessonGroupId() != null
                                && targetLesson.getLessonGroupId().equals(existing.getLessonGroupId());
                        if (!sameGroup) {
                            Long conflictClassId = shared.iterator().next();
                            ClassGroup cg = classById.get(conflictClassId);
                            String className = cg != null ? cg.getName() : "Class " + conflictClassId;
                            Subject sub = subjectById.get(existing.getSubjectId());
                            String subName = sub != null ? sub.getNameEn() : "Lesson " + existing.getId();
                            item = new SlotClashCheckItem(slotId, true, "CLASS_DOUBLE_BOOKING",
                                    String.format("Class clash: %s is already scheduled for '%s' on day %d period %d",
                                            className, subName, slot.getDayOfWeek(), slot.getPeriodNo()));
                            break;
                        }
                    }
                }
            }

            results.add(item != null ? item : new SlotClashCheckItem(slotId, false, null, null));
        }

        return results;
    }
}
