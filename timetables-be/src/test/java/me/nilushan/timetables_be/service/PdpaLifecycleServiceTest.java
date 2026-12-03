package me.nilushan.timetables_be.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import me.nilushan.timetables_be.dto.platform.PlatformSchoolResponse;
import me.nilushan.timetables_be.model.entity.*;
import me.nilushan.timetables_be.model.enums.SchoolType;
import me.nilushan.timetables_be.model.enums.UserRole;
import me.nilushan.timetables_be.repository.*;
import me.nilushan.timetables_be.security.TenantContext;
import me.nilushan.timetables_be.service.impl.SchoolDataLifecycleServiceImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PdpaLifecycleServiceTest {

    @Mock private SchoolRepository schoolRepository;
    @Mock private AppUserRepository appUserRepository;
    @Mock private AcademicYearRepository academicYearRepository;
    @Mock private TermRepository termRepository;
    @Mock private GradeRepository gradeRepository;
    @Mock private StreamRepository streamRepository;
    @Mock private TimeSlotRepository timeSlotRepository;
    @Mock private SubjectRepository subjectRepository;
    @Mock private RoomRepository roomRepository;
    @Mock private TeacherRepository teacherRepository;
    @Mock private ClassGroupRepository classGroupRepository;
    @Mock private LessonRepository lessonRepository;
    @Mock private LessonClassRepository lessonClassRepository;
    @Mock private TimetableVersionRepository versionRepository;
    @Mock private TimetableEntryRepository entryRepository;
    @Mock private TimetableShareRepository shareRepository;
    @Mock private SchoolSubscriptionRepository subscriptionRepository;
    @Mock private InvoiceRepository invoiceRepository;
    @Mock private AuditLogRepository auditLogRepository;
    @Mock private PlatformAdminService platformAdminService;
    @Mock private AuditLogService auditLogService;
    @Mock private PlatformTransactionManager transactionManager;

    private final ObjectMapper objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());
    private SchoolDataLifecycleServiceImpl lifecycleService;

    @BeforeEach
    void setUp() {
        lenient().when(transactionManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        lifecycleService = new SchoolDataLifecycleServiceImpl(
                schoolRepository, appUserRepository, academicYearRepository, termRepository,
                gradeRepository, streamRepository, timeSlotRepository, subjectRepository,
                roomRepository, teacherRepository, classGroupRepository, lessonRepository,
                lessonClassRepository, versionRepository, entryRepository, shareRepository,
                subscriptionRepository, invoiceRepository, auditLogRepository,
                platformAdminService, auditLogService, objectMapper, transactionManager
        );
        ReflectionTestUtils.setField(lifecycleService, "retentionDays", 30);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void exportSchoolDataZip_supportsJsonAndCsvWithoutPasswordHashes() throws Exception {
        School school = School.builder().id(1L).name("Kandy College").type(SchoolType.GOV_1AB).active(true).build();
        AppUser admin = AppUser.builder()
                .id(10L).schoolId(1L).email("admin@kandy.lk").fullName("Admin User")
                .passwordHash("$2a$10$SECRET_HASH_MUST_NOT_APPEAR")
                .role(UserRole.SCHOOL_ADMIN).active(true).build();
        Teacher teacher = Teacher.builder().id(20L).schoolId(1L).fullName("Nimal Perera").email("nimal@kandy.lk").build();

        when(schoolRepository.findById(1L)).thenReturn(Optional.of(school));
        when(appUserRepository.findBySchoolId(1L, Pageable.unpaged())).thenReturn(new PageImpl<>(List.of(admin)));
        when(academicYearRepository.findBySchoolId(1L, Pageable.unpaged())).thenReturn(new PageImpl<>(List.of()));
        when(termRepository.findBySchoolId(1L, Pageable.unpaged())).thenReturn(new PageImpl<>(List.of()));
        when(gradeRepository.findBySchoolIdOrderByGradeNoAsc(1L)).thenReturn(List.of());
        when(streamRepository.findBySchoolIdOrderByNameAsc(1L)).thenReturn(List.of());
        when(timeSlotRepository.findBySchoolIdOrderByDayOfWeekAscPeriodNoAsc(1L)).thenReturn(List.of());
        when(subjectRepository.findBySchoolIdOrderByCodeAsc(1L)).thenReturn(List.of());
        when(roomRepository.findBySchoolIdOrderByTypeAscNameAsc(1L)).thenReturn(List.of());
        when(teacherRepository.findBySchoolId(1L, Pageable.unpaged())).thenReturn(new PageImpl<>(List.of(teacher)));
        when(classGroupRepository.findBySchoolId(1L, Pageable.unpaged())).thenReturn(new PageImpl<>(List.of()));
        when(lessonRepository.findBySchoolId(1L, Pageable.unpaged())).thenReturn(new PageImpl<>(List.of()));
        when(versionRepository.findBySchoolId(1L, Pageable.unpaged())).thenReturn(new PageImpl<>(List.of()));
        when(subscriptionRepository.findBySchoolIdOrderByCreatedAtDesc(1L)).thenReturn(List.of());
        when(invoiceRepository.findBySchoolIdOrderByCreatedAtDesc(1L)).thenReturn(List.of());
        when(auditLogRepository.findBySchoolIdOrderByCreatedAtDesc(1L)).thenReturn(List.of());

        Map<String, String> jsonZip = unzip(lifecycleService.exportSchoolDataZip(1L, "json"));
        assertThat(jsonZip).containsKeys("manifest.json", "school.json", "users.json", "teachers.json", "audit_logs.json");
        assertThat(jsonZip.get("users.json")).doesNotContain("SECRET_HASH_MUST_NOT_APPEAR");
        assertThat(jsonZip.get("teachers.json")).contains("Nimal Perera");

        Map<String, String> csvZip = unzip(lifecycleService.exportSchoolDataZip(1L, "csv"));
        assertThat(csvZip).containsKeys("manifest.json", "school.csv", "users.csv", "teachers.csv", "audit_logs.csv");
        assertThat(csvZip.get("users.csv")).doesNotContain("SECRET_HASH_MUST_NOT_APPEAR");
        assertThat(csvZip.get("teachers.csv")).contains("Nimal Perera");
    }

    @Test
    void softDeleteAndPurgeExpiredSchools_enforceRetentionAndAuditLogging() {
        School school = School.builder().id(14L).censusNo("C014").name("Old School").type(SchoolType.GOV_TYPE2).active(true).build();
        when(schoolRepository.findById(14L)).thenReturn(Optional.of(school));
        when(schoolRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(shareRepository.findBySchoolIdAndActiveTrue(14L)).thenReturn(List.of());

        PlatformSchoolResponse deleted = lifecycleService.softDeleteSchool(14L, "School closed");

        assertThat(deleted.active()).isFalse();
        assertThat(deleted.deletedAt()).isNotNull();
        assertThat(deleted.purgeAfter()).isAfter(deleted.deletedAt().plusDays(29));
        verify(auditLogService).logCurrent(eq("SCHOOL_SOFT_DELETED"), eq("school"), eq(14L), any());

        School expiredSchool = School.builder()
                .id(14L).censusNo("C014").name("Old School").type(SchoolType.GOV_TYPE2)
                .active(false)
                .deletedAt(OffsetDateTime.now().minusDays(31))
                .purgeAfter(OffsetDateTime.now().minusDays(1))
                .build();
        when(schoolRepository.findByDeletedAtIsNotNullAndPurgeAfterBefore(any())).thenReturn(List.of(expiredSchool));

        int purged = lifecycleService.purgeExpiredSchools();

        assertThat(purged).isEqualTo(1);
        verify(auditLogService).log(isNull(), isNull(), eq("SCHOOL_PERMANENTLY_PURGED"), eq("school"), eq(14L), any());
        verify(schoolRepository).purgeSchoolData(14L);
    }

    private Map<String, String> unzip(byte[] zipBytes) throws Exception {
        Map<String, String> files = new LinkedHashMap<>();
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zipBytes), StandardCharsets.UTF_8)) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                files.put(entry.getName(), new String(zis.readAllBytes(), StandardCharsets.UTF_8));
                zis.closeEntry();
            }
        }
        return files;
    }
}
