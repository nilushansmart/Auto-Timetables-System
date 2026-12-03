package me.nilushan.timetables_be.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import me.nilushan.timetables_be.dto.platform.AuditLogResponse;
import me.nilushan.timetables_be.dto.platform.PlatformSchoolResponse;
import me.nilushan.timetables_be.exception.BadRequestException;
import me.nilushan.timetables_be.exception.ResourceNotFoundException;
import me.nilushan.timetables_be.model.entity.*;
import me.nilushan.timetables_be.repository.*;
import me.nilushan.timetables_be.security.TenantContext;
import me.nilushan.timetables_be.service.AuditLogService;
import me.nilushan.timetables_be.service.PlatformAdminService;
import me.nilushan.timetables_be.service.SchoolDataLifecycleService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

@Slf4j
@Service
@RequiredArgsConstructor
public class SchoolDataLifecycleServiceImpl implements SchoolDataLifecycleService {

    private final SchoolRepository schoolRepository;
    private final AppUserRepository appUserRepository;
    private final AcademicYearRepository academicYearRepository;
    private final TermRepository termRepository;
    private final GradeRepository gradeRepository;
    private final StreamRepository streamRepository;
    private final TimeSlotRepository timeSlotRepository;
    private final SubjectRepository subjectRepository;
    private final RoomRepository roomRepository;
    private final TeacherRepository teacherRepository;
    private final ClassGroupRepository classGroupRepository;
    private final LessonRepository lessonRepository;
    private final LessonClassRepository lessonClassRepository;
    private final TimetableVersionRepository versionRepository;
    private final TimetableEntryRepository entryRepository;
    private final TimetableShareRepository shareRepository;
    private final SchoolSubscriptionRepository subscriptionRepository;
    private final InvoiceRepository invoiceRepository;
    private final AuditLogRepository auditLogRepository;
    private final PlatformAdminService platformAdminService;
    private final AuditLogService auditLogService;
    private final ObjectMapper objectMapper;
    private final PlatformTransactionManager transactionManager;

    @Value("${app.pdpa.retention-days:30}")
    private int retentionDays;

    @Override
    public byte[] exportSchoolDataZip(Long schoolId, String format) {
        String normalizedFormat = (format == null || format.isBlank()) ? "json" : format.trim().toLowerCase(Locale.ROOT);
        if (!"json".equals(normalizedFormat) && !"csv".equals(normalizedFormat)) {
            throw new BadRequestException("Unsupported export format '" + format + "'. Supported formats: json, csv");
        }

        School school = schoolRepository.findById(schoolId)
                .orElseThrow(() -> new ResourceNotFoundException("School", schoolId));

        Long prevSchool = TenantContext.getSchoolId();
        boolean prevPlatform = TenantContext.isPlatformAdmin();
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.setReadOnly(true);

        byte[] zipBytes;
        try {
            TenantContext.setPlatformAdmin(false);
            TenantContext.setSchoolId(schoolId);
            zipBytes = tx.execute(status -> buildSchoolExportZip(school, schoolId, normalizedFormat));
        } finally {
            TenantContext.setSchoolId(prevSchool);
            TenantContext.setPlatformAdmin(prevPlatform);
        }

        auditLogService.logCurrent("PDPA_DATA_EXPORTED", "school", schoolId, Map.of("format", normalizedFormat));
        return zipBytes;
    }

    private byte[] buildSchoolExportZip(School school, Long schoolId, String normalizedFormat) {

        List<UserExportView> users = appUserRepository.findBySchoolId(schoolId, Pageable.unpaged()).getContent()
                .stream()
                .map(u -> new UserExportView(
                        u.getId(), u.getSchoolId(), u.getTeacherId(), u.getEmail(),
                        u.getFullName(), u.getRole().name(), u.getActive(), u.getLastLoginAt(), u.getCreatedAt()
                ))
                .toList();
        List<AcademicYear> academicYears = academicYearRepository.findBySchoolId(schoolId, Pageable.unpaged()).getContent();
        List<Term> terms = termRepository.findBySchoolId(schoolId, Pageable.unpaged()).getContent();
        List<Grade> grades = gradeRepository.findBySchoolIdOrderByGradeNoAsc(schoolId);
        List<Stream> streams = streamRepository.findBySchoolIdOrderByNameAsc(schoolId);
        List<TimeSlot> timeSlots = timeSlotRepository.findBySchoolIdOrderByDayOfWeekAscPeriodNoAsc(schoolId);
        List<Subject> subjects = subjectRepository.findBySchoolIdOrderByCodeAsc(schoolId);
        List<Room> rooms = roomRepository.findBySchoolIdOrderByTypeAscNameAsc(schoolId);
        List<Teacher> teachers = teacherRepository.findBySchoolId(schoolId, Pageable.unpaged()).getContent();
        List<ClassGroup> classGroups = classGroupRepository.findBySchoolId(schoolId, Pageable.unpaged()).getContent();
        List<Lesson> lessons = lessonRepository.findBySchoolId(schoolId, Pageable.unpaged()).getContent();
        List<LessonClassExportView> lessonClasses = lessons.isEmpty()
                ? List.of()
                : lessonClassRepository.findByIdLessonIdIn(lessons.stream().map(Lesson::getId).toList())
                        .stream()
                        .map(lc -> new LessonClassExportView(lc.getId().getLessonId(), lc.getId().getClassGroupId()))
                        .toList();
        List<TimetableVersion> versions = versionRepository.findBySchoolId(schoolId, Pageable.unpaged()).getContent();
        List<TimetableEntry> entries = versions.stream()
                .flatMap(v -> entryRepository.findByVersionId(v.getId()).stream())
                .toList();
        List<SchoolSubscription> subscriptions = subscriptionRepository.findBySchoolIdOrderByCreatedAtDesc(schoolId);
        List<Invoice> invoices = invoiceRepository.findBySchoolIdOrderByCreatedAtDesc(schoolId);
        List<AuditLog> auditLogs = auditLogRepository.findBySchoolIdOrderByCreatedAtDesc(schoolId);

        Map<String, Object> manifest = new LinkedHashMap<>();
        manifest.put("schoolId", school.getId());
        manifest.put("schoolName", school.getName());
        manifest.put("censusNo", school.getCensusNo());
        manifest.put("format", normalizedFormat);
        manifest.put("exportedAt", OffsetDateTime.now());
        manifest.put("counts", Map.ofEntries(
                Map.entry("users", users.size()),
                Map.entry("teachers", teachers.size()),
                Map.entry("classGroups", classGroups.size()),
                Map.entry("subjects", subjects.size()),
                Map.entry("rooms", rooms.size()),
                Map.entry("lessons", lessons.size()),
                Map.entry("timetableVersions", versions.size()),
                Map.entry("timetableEntries", entries.size()),
                Map.entry("subscriptions", subscriptions.size()),
                Map.entry("invoices", invoices.size()),
                Map.entry("auditLogs", auditLogs.size())
        ));

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(baos, StandardCharsets.UTF_8)) {
            writeJsonEntry(zos, "manifest.json", manifest);

            if ("json".equals(normalizedFormat)) {
                writeJsonEntry(zos, "school.json", school);
                writeJsonEntry(zos, "users.json", users);
                writeJsonEntry(zos, "academic_years.json", academicYears);
                writeJsonEntry(zos, "terms.json", terms);
                writeJsonEntry(zos, "grades.json", grades);
                writeJsonEntry(zos, "streams.json", streams);
                writeJsonEntry(zos, "time_slots.json", timeSlots);
                writeJsonEntry(zos, "subjects.json", subjects);
                writeJsonEntry(zos, "rooms.json", rooms);
                writeJsonEntry(zos, "teachers.json", teachers);
                writeJsonEntry(zos, "class_groups.json", classGroups);
                writeJsonEntry(zos, "lessons.json", lessons);
                writeJsonEntry(zos, "lesson_classes.json", lessonClasses);
                writeJsonEntry(zos, "timetable_versions.json", versions);
                writeJsonEntry(zos, "timetable_entries.json", entries);
                writeJsonEntry(zos, "subscriptions.json", subscriptions);
                writeJsonEntry(zos, "invoices.json", invoices);
                writeJsonEntry(zos, "audit_logs.json", auditLogs);
            } else {
                writeCsvEntry(zos, "school.csv", List.of("id", "censusNo", "name", "type", "province", "zone", "district", "timezone", "active", "createdAt"),
                        List.of(school), s -> Arrays.asList(s.getId(), s.getCensusNo(), s.getName(), s.getType(), s.getProvince(), s.getZone(), s.getDistrict(), s.getTimezone(), s.getActive(), s.getCreatedAt()));
                writeCsvEntry(zos, "users.csv", List.of("id", "schoolId", "teacherId", "email", "fullName", "role", "active", "lastLoginAt", "createdAt"),
                        users, u -> Arrays.asList(u.id(), u.schoolId(), u.teacherId(), u.email(), u.fullName(), u.role(), u.active(), u.lastLoginAt(), u.createdAt()));
                writeCsvEntry(zos, "academic_years.csv", List.of("id", "schoolId", "year"),
                        academicYears, ay -> Arrays.asList(ay.getId(), ay.getSchoolId(), ay.getYear()));
                writeCsvEntry(zos, "terms.csv", List.of("id", "schoolId", "academicYearId", "termNo", "startDate", "endDate"),
                        terms, t -> Arrays.asList(t.getId(), t.getSchoolId(), t.getAcademicYearId(), t.getTermNo(), t.getStartDate(), t.getEndDate()));
                writeCsvEntry(zos, "grades.csv", List.of("id", "schoolId", "gradeNo", "level"),
                        grades, g -> Arrays.asList(g.getId(), g.getSchoolId(), g.getGradeNo(), g.getLevel()));
                writeCsvEntry(zos, "streams.csv", List.of("id", "schoolId", "name"),
                        streams, st -> Arrays.asList(st.getId(), st.getSchoolId(), st.getName()));
                writeCsvEntry(zos, "time_slots.csv", List.of("id", "schoolId", "dayOfWeek", "periodNo", "startTime", "endTime", "slotType"),
                        timeSlots, ts -> Arrays.asList(ts.getId(), ts.getSchoolId(), ts.getDayOfWeek(), ts.getPeriodNo(), ts.getStartTime(), ts.getEndTime(), ts.getSlotType()));
                writeCsvEntry(zos, "subjects.csv", List.of("id", "schoolId", "code", "nameEn", "nameSi", "nameTa", "isReligion", "isPractical"),
                        subjects, s -> Arrays.asList(s.getId(), s.getSchoolId(), s.getCode(), s.getNameEn(), s.getNameSi(), s.getNameTa(), s.getIsReligion(), s.getIsPractical()));
                writeCsvEntry(zos, "rooms.csv", List.of("id", "schoolId", "name", "type", "capacity"),
                        rooms, r -> Arrays.asList(r.getId(), r.getSchoolId(), r.getName(), r.getType(), r.getCapacity()));
                writeCsvEntry(zos, "teachers.csv", List.of("id", "schoolId", "staffNo", "fullName", "shortCode", "email", "phone", "maxPeriodsWeek", "maxPeriodsDay", "active"),
                        teachers, t -> Arrays.asList(t.getId(), t.getSchoolId(), t.getStaffNo(), t.getFullName(), t.getShortCode(), t.getEmail(), t.getPhone(), t.getMaxPeriodsWeek(), t.getMaxPeriodsDay(), t.getActive()));
                writeCsvEntry(zos, "class_groups.csv", List.of("id", "schoolId", "academicYearId", "gradeId", "mediumId", "streamId", "name", "classTeacherId", "studentCount"),
                        classGroups, cg -> Arrays.asList(cg.getId(), cg.getSchoolId(), cg.getAcademicYearId(), cg.getGradeId(), cg.getMediumId(), cg.getStreamId(), cg.getName(), cg.getClassTeacherId(), cg.getStudentCount()));
                writeCsvEntry(zos, "lessons.csv", List.of("id", "schoolId", "academicYearId", "subjectId", "teacherId", "lessonGroupId", "requiredRoomType", "fixedRoomId", "periodsPerWeek", "blockSize", "maxPerDay"),
                        lessons, l -> Arrays.asList(l.getId(), l.getSchoolId(), l.getAcademicYearId(), l.getSubjectId(), l.getTeacherId(), l.getLessonGroupId(), l.getRequiredRoomType(), l.getFixedRoomId(), l.getPeriodsPerWeek(), l.getBlockSize(), l.getMaxPerDay()));
                writeCsvEntry(zos, "lesson_classes.csv", List.of("lessonId", "classGroupId"),
                        lessonClasses, lc -> Arrays.asList(lc.lessonId(), lc.classGroupId()));
                writeCsvEntry(zos, "timetable_versions.csv", List.of("id", "schoolId", "termId", "solveJobId", "name", "status", "hardScore", "softScore", "createdBy", "createdAt", "publishedAt"),
                        versions, v -> Arrays.asList(v.getId(), v.getSchoolId(), v.getTermId(), v.getSolveJobId(), v.getName(), v.getStatus(), v.getHardScore(), v.getSoftScore(), v.getCreatedBy(), v.getCreatedAt(), v.getPublishedAt()));
                writeCsvEntry(zos, "timetable_entries.csv", List.of("id", "schoolId", "versionId", "lessonId", "timeSlotId", "roomId", "isPinned"),
                        entries, e -> Arrays.asList(e.getId(), e.getSchoolId(), e.getVersionId(), e.getLessonId(), e.getTimeSlotId(), e.getRoomId(), e.getIsPinned()));
                writeCsvEntry(zos, "subscriptions.csv", List.of("id", "schoolId", "planId", "status", "startsAt", "expiresAt", "autoRenew", "createdAt"),
                        subscriptions, sub -> Arrays.asList(sub.getId(), sub.getSchoolId(), sub.getPlanId(), sub.getStatus(), sub.getStartsAt(), sub.getExpiresAt(), sub.getAutoRenew(), sub.getCreatedAt()));
                writeCsvEntry(zos, "invoices.csv", List.of("id", "schoolId", "subscriptionId", "invoiceNo", "amountLkr", "periodStart", "periodEnd", "status", "provider", "providerReference", "dueDate", "createdAt", "paidAt"),
                        invoices, inv -> Arrays.asList(inv.getId(), inv.getSchoolId(), inv.getSubscriptionId(), inv.getInvoiceNo(), inv.getAmountLkr(), inv.getPeriodStart(), inv.getPeriodEnd(), inv.getStatus(), inv.getProvider(), inv.getProviderReference(), inv.getDueDate(), inv.getCreatedAt(), inv.getPaidAt()));
                writeCsvEntry(zos, "audit_logs.csv", List.of("id", "schoolId", "userId", "action", "entity", "entityId", "detail", "createdAt"),
                        auditLogs, a -> Arrays.asList(a.getId(), a.getSchoolId(), a.getUserId(), a.getAction(), a.getEntity(), a.getEntityId(), a.getDetail(), a.getCreatedAt()));
            }
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to generate PDPA ZIP export for school " + schoolId, ex);
        }

        return baos.toByteArray();
    }

    @Override
    public PlatformSchoolResponse softDeleteSchool(Long schoolId, String reason) {
        OffsetDateTime now = OffsetDateTime.now();
        OffsetDateTime purgeAfter = now.plusDays(Math.max(1, retentionDays));

        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        School updated = tx.execute(status -> {
            School school = schoolRepository.findById(schoolId)
                    .orElseThrow(() -> new ResourceNotFoundException("School", schoolId));
            if (school.getDeletedAt() != null) {
                throw new BadRequestException("School " + schoolId + " is already scheduled for deletion");
            }
            school.setActive(false);
            if (school.getDeactivatedAt() == null) {
                school.setDeactivatedAt(now);
            }
            school.setDeletedAt(now);
            school.setPurgeAfter(purgeAfter);
            return schoolRepository.save(school);
        });

        revokeActiveSharesForSchool(schoolId, tx);

        auditLogService.logCurrent("SCHOOL_SOFT_DELETED", "school", schoolId, Map.of(
                "purgeAfter", purgeAfter.toString(),
                "reason", reason != null ? reason : "PDPA deletion request"
        ));

        return new PlatformSchoolResponse(
                updated.getId(),
                updated.getCensusNo(),
                updated.getName(),
                updated.getType(),
                updated.getProvince(),
                updated.getZone(),
                updated.getDistrict(),
                updated.getTimezone(),
                updated.getActive(),
                updated.getDeactivatedAt(),
                updated.getDeletedAt(),
                updated.getPurgeAfter(),
                updated.getCreatedAt(),
                0L, 0L, null, null, null
        );
    }

    @Override
    @Transactional
    public PlatformSchoolResponse restoreSchool(Long schoolId) {
        School school = schoolRepository.findById(schoolId)
                .orElseThrow(() -> new ResourceNotFoundException("School", schoolId));
        if (school.getDeletedAt() == null) {
            throw new BadRequestException("School " + schoolId + " is not soft-deleted");
        }
        school.setDeletedAt(null);
        school.setPurgeAfter(null);
        school.setActive(true);
        school.setDeactivatedAt(null);
        schoolRepository.save(school);

        auditLogService.logCurrent("SCHOOL_RESTORED", "school", schoolId, Map.of("restored", true));
        return platformAdminService.getSchool(schoolId);
    }

    @Override
    @Scheduled(cron = "0 30 2 * * *")
    public int purgeExpiredSchools() {
        List<School> expired = schoolRepository.findByDeletedAtIsNotNullAndPurgeAfterBefore(OffsetDateTime.now());
        if (expired.isEmpty()) {
            return 0;
        }

        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        int purgedCount = 0;
        for (School school : expired) {
            try {
                // Record a platform-level audit entry before school rows (including tenant audit_log) are purged
                auditLogService.log(null, null, "SCHOOL_PERMANENTLY_PURGED", "school", school.getId(), Map.of(
                        "purgedSchoolId", school.getId(),
                        "censusNo", school.getCensusNo() != null ? school.getCensusNo() : "",
                        "deletedAt", school.getDeletedAt().toString(),
                        "purgeAfter", school.getPurgeAfter().toString()
                ));

                tx.executeWithoutResult(status -> schoolRepository.purgeSchoolData(school.getId()));
                purgedCount++;
                log.info("PDPA permanent purge completed for schoolId={}", school.getId());
            } catch (Exception ex) {
                log.error("Failed PDPA permanent purge for schoolId={}: {}", school.getId(), ex.getMessage(), ex);
            }
        }
        return purgedCount;
    }

    @Override
    @Transactional(readOnly = true)
    public Page<AuditLogResponse> listSchoolAuditLogs(Long schoolId, Pageable pageable) {
        return auditLogRepository.findBySchoolIdOrderByCreatedAtDesc(schoolId, pageable)
                .map(this::toAuditResponse);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<AuditLogResponse> listPlatformAuditLogs(Long schoolId, Pageable pageable) {
        Page<AuditLog> page = (schoolId != null)
                ? auditLogRepository.findBySchoolIdOrderByCreatedAtDesc(schoolId, pageable)
                : auditLogRepository.findAllByOrderByCreatedAtDesc(pageable);
        return page.map(this::toAuditResponse);
    }

    private void revokeActiveSharesForSchool(Long schoolId, TransactionTemplate tx) {
        Long prevSchool = TenantContext.getSchoolId();
        boolean prevPlatform = TenantContext.isPlatformAdmin();
        try {
            TenantContext.setPlatformAdmin(false);
            TenantContext.setSchoolId(schoolId);
            tx.executeWithoutResult(status -> {
                OffsetDateTime now = OffsetDateTime.now();
                List<TimetableShare> shares = shareRepository.findBySchoolIdAndActiveTrue(schoolId);
                for (TimetableShare share : shares) {
                    share.setActive(false);
                    share.setRevokedAt(now);
                }
                if (!shares.isEmpty()) {
                    shareRepository.saveAll(shares);
                }
            });
        } finally {
            TenantContext.setSchoolId(prevSchool);
            TenantContext.setPlatformAdmin(prevPlatform);
        }
    }

    private AuditLogResponse toAuditResponse(AuditLog logEntry) {
        return new AuditLogResponse(
                logEntry.getId(),
                logEntry.getSchoolId(),
                logEntry.getUserId(),
                logEntry.getAction(),
                logEntry.getEntity(),
                logEntry.getEntityId(),
                logEntry.getDetail(),
                logEntry.getCreatedAt()
        );
    }

    private void writeJsonEntry(ZipOutputStream zos, String name, Object payload) throws IOException {
        zos.putNextEntry(new ZipEntry(name));
        byte[] jsonBytes = objectMapper.writerWithDefaultPrettyPrinter().writeValueAsBytes(payload);
        zos.write(jsonBytes);
        zos.closeEntry();
    }

    private <T> void writeCsvEntry(
            ZipOutputStream zos,
            String name,
            List<String> headers,
            List<T> rows,
            RowMapper<T> rowMapper) throws IOException {
        StringBuilder sb = new StringBuilder();
        sb.append(formatCsvRow(headers)).append('\n');
        for (T row : rows) {
            sb.append(formatCsvRow(rowMapper.map(row))).append('\n');
        }
        zos.putNextEntry(new ZipEntry(name));
        zos.write(sb.toString().getBytes(StandardCharsets.UTF_8));
        zos.closeEntry();
    }

    private static String formatCsvRow(List<?> values) {
        return values.stream()
                .map(SchoolDataLifecycleServiceImpl::escapeCsvValue)
                .collect(java.util.stream.Collectors.joining(","));
    }

    private static String escapeCsvValue(Object value) {
        if (value == null) {
            return "";
        }
        String str = value.toString();
        if (str.contains(",") || str.contains("\"") || str.contains("\n") || str.contains("\r")) {
            return "\"" + str.replace("\"", "\"\"") + "\"";
        }
        return str;
    }

    @FunctionalInterface
    private interface RowMapper<T> {
        List<Object> map(T item);
    }

    private record UserExportView(
            Long id,
            Long schoolId,
            Long teacherId,
            String email,
            String fullName,
            String role,
            Boolean active,
            OffsetDateTime lastLoginAt,
            OffsetDateTime createdAt
    ) {}

    private record LessonClassExportView(Long lessonId, Long classGroupId) {}
}
