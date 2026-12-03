package me.nilushan.timetables_be.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import me.nilushan.timetables_be.dto.auth.PasswordSetupValidationResponse;
import me.nilushan.timetables_be.dto.auth.SetupPasswordRequest;
import me.nilushan.timetables_be.dto.platform.CreateSchoolRequest;
import me.nilushan.timetables_be.dto.platform.CreateSchoolResponse;
import me.nilushan.timetables_be.dto.platform.SchoolSubscriptionResponse;
import me.nilushan.timetables_be.exception.BadRequestException;
import me.nilushan.timetables_be.model.entity.*;
import me.nilushan.timetables_be.model.enums.*;
import me.nilushan.timetables_be.repository.*;
import me.nilushan.timetables_be.security.JwtTokenProvider;
import me.nilushan.timetables_be.security.TenantContext;
import me.nilushan.timetables_be.service.impl.AuthServiceImpl;
import me.nilushan.timetables_be.service.impl.PlatformAdminServiceImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.time.OffsetDateTime;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SchoolOnboardingServiceTest {

    @Mock private SchoolRepository schoolRepository;
    @Mock private SchoolTemplateRepository templateRepository;
    @Mock private SubscriptionPlanRepository planRepository;
    @Mock private SchoolSubscriptionRepository subscriptionRepository;
    @Mock private AppUserRepository appUserRepository;
    @Mock private PasswordSetupTokenRepository setupTokenRepository;
    @Mock private AcademicYearRepository academicYearRepository;
    @Mock private TermRepository termRepository;
    @Mock private TimeSlotRepository timeSlotRepository;
    @Mock private GradeRepository gradeRepository;
    @Mock private StreamRepository streamRepository;
    @Mock private MediumRepository mediumRepository;
    @Mock private SubjectRepository subjectRepository;
    @Mock private ConstraintConfigRepository constraintConfigRepository;
    @Mock private TimetableShareRepository shareRepository;
    @Mock private SubscriptionService subscriptionService;
    @Mock private AuditLogService auditLogService;
    @Mock private PlatformTransactionManager transactionManager;
    @Mock private AuthenticationManager authenticationManager;
    @Mock private JwtTokenProvider jwtTokenProvider;

    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder();
    private final ObjectMapper objectMapper = new ObjectMapper();

    private PlatformAdminServiceImpl platformAdminService;
    private AuthServiceImpl authService;

    @BeforeEach
    void setUp() {
        lenient().when(transactionManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        TenantContext.setPlatformAdmin(true);

        platformAdminService = new PlatformAdminServiceImpl(
                schoolRepository, templateRepository, planRepository, subscriptionRepository,
                appUserRepository, setupTokenRepository, academicYearRepository, termRepository,
                timeSlotRepository, gradeRepository, streamRepository, mediumRepository,
                subjectRepository, constraintConfigRepository, shareRepository,
                subscriptionService, auditLogService, passwordEncoder, objectMapper, transactionManager
        );

        authService = new AuthServiceImpl(
                authenticationManager, jwtTokenProvider, appUserRepository,
                setupTokenRepository, schoolRepository, passwordEncoder, auditLogService
        );
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @ParameterizedTest
    @CsvSource({
            "GOV_1AB_STANDARD, GOV_1AB, 45, 13, 4, 3",
            "GOV_1C_STANDARD, GOV_1C, 45, 13, 2, 3",
            "GOV_TYPE2_STANDARD, GOV_TYPE2, 45, 11, 0, 2",
            "GOV_TYPE3_PRIMARY, GOV_TYPE3, 35, 5, 0, 2",
            "PRIVATE_STANDARD, PRIVATE, 45, 13, 4, 3"
    })
    void createSchool_appliesEachTemplatePresetCorrectly(
            String templateCode,
            SchoolType schoolType,
            int expectedTimeSlots,
            int expectedGrades,
            int expectedStreams,
            int expectedSubjects) {

        SchoolTemplate template = buildTemplate(templateCode, schoolType, expectedTimeSlots / 5, expectedGrades, expectedStreams, expectedSubjects);
        SubscriptionPlan freePlan = SubscriptionPlan.builder()
                .id(1L).code("FREE_TRIAL").name("Trial Plan").billingCycle(BillingCycle.MONTHLY).build();

        when(schoolRepository.findByCensusNo(any())).thenReturn(Optional.empty());
        when(appUserRepository.existsByEmail(any())).thenReturn(false);
        when(templateRepository.findByCode(templateCode)).thenReturn(Optional.of(template));
        when(planRepository.findByCode("FREE_TRIAL")).thenReturn(Optional.of(freePlan));
        when(mediumRepository.findByCode(any())).thenAnswer(inv -> Optional.of(Medium.builder().id((short) 1).code(inv.getArgument(0)).build()));

        when(schoolRepository.save(any())).thenAnswer(inv -> {
            School s = inv.getArgument(0);
            s.setId(101L);
            return s;
        });
        when(appUserRepository.save(any())).thenAnswer(inv -> {
            AppUser u = inv.getArgument(0);
            u.setId(202L);
            return u;
        });
        when(subscriptionRepository.save(any())).thenAnswer(inv -> {
            SchoolSubscription sub = inv.getArgument(0);
            sub.setId(303L);
            return sub;
        });
        when(academicYearRepository.save(any())).thenAnswer(inv -> {
            AcademicYear ay = inv.getArgument(0);
            ay.setId(404L);
            return ay;
        });
        when(timeSlotRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(gradeRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(streamRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(subjectRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(constraintConfigRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        CreateSchoolRequest req = new CreateSchoolRequest(
                "C-" + templateCode,
                "Test " + templateCode + " Vidyalaya",
                schoolType,
                "Western",
                "Colombo",
                "Colombo",
                "Asia/Colombo",
                templateCode,
                "FREE_TRIAL",
                30,
                "admin+" + templateCode.toLowerCase(Locale.ROOT) + "@school.lk",
                "Principal Admin"
        );

        CreateSchoolResponse resp = platformAdminService.createSchool(req);

        assertThat(resp.templateCodeApplied()).isEqualTo(templateCode);
        assertThat(resp.timeSlotsCreated()).isEqualTo(expectedTimeSlots);
        assertThat(resp.gradesCreated()).isEqualTo(expectedGrades);
        assertThat(resp.streamsCreated()).isEqualTo(expectedStreams);
        assertThat(resp.subjectsCreated()).isEqualTo(expectedSubjects);
        assertThat(resp.constraintConfigsCreated()).isEqualTo(2);
        assertThat(resp.passwordSetupToken()).isNotBlank();
        assertThat(resp.passwordSetupUrl()).contains(resp.passwordSetupToken());
        assertThat(resp.subscription().status()).isEqualTo(SubscriptionStatus.TRIAL);

        // TenantContext must be cleanly restored back to PLATFORM_ADMIN after provisioning
        assertThat(TenantContext.isPlatformAdmin()).isTrue();
        assertThat(TenantContext.getSchoolId()).isNull();
    }

    @Test
    void passwordSetupToken_validatesAndConsumesOnceOnly() {
        AppUser admin = AppUser.builder()
                .id(55L).schoolId(10L).email("principal@new.lk").fullName("Principal New")
                .role(UserRole.SCHOOL_ADMIN).passwordHash("temp").active(true).build();
        School school = School.builder().id(10L).name("New National School").active(true).build();
        PasswordSetupToken tokenEntity = PasswordSetupToken.builder()
                .id(1L).userId(55L).token("one-time-token-xyz")
                .expiresAt(OffsetDateTime.now().plusHours(24)).build();

        when(setupTokenRepository.findByToken("one-time-token-xyz")).thenReturn(Optional.of(tokenEntity));
        when(appUserRepository.findById(55L)).thenReturn(Optional.of(admin));
        when(schoolRepository.findById(10L)).thenReturn(Optional.of(school));

        PasswordSetupValidationResponse validation = authService.validatePasswordSetupToken("one-time-token-xyz");
        assertThat(validation.valid()).isTrue();
        assertThat(validation.email()).isEqualTo("principal@new.lk");
        assertThat(validation.schoolName()).isEqualTo("New National School");

        authService.completePasswordSetup(new SetupPasswordRequest("one-time-token-xyz", "StrongPass!2026"));

        assertThat(passwordEncoder.matches("StrongPass!2026", admin.getPasswordHash())).isTrue();
        assertThat(tokenEntity.getUsedAt()).isNotNull();

        // Second redemption must fail
        assertThatThrownBy(() -> authService.completePasswordSetup(new SetupPasswordRequest("one-time-token-xyz", "AnotherPass!1")))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void deactivateSchool_revokesActivePublicSharesAndDeactivatesSchool() {
        School activeSchool = School.builder().id(7L).name("Model School").type(SchoolType.GOV_1AB).active(true).build();
        TimetableShare activeShare = TimetableShare.builder().id(9L).schoolId(7L).versionId(3L).token("abc").active(true).build();

        when(schoolRepository.findById(7L)).thenReturn(Optional.of(activeSchool));
        when(shareRepository.findBySchoolIdAndActiveTrue(7L)).thenReturn(List.of(activeShare));
        when(schoolRepository.fetchPlatformSchoolUsageStats()).thenReturn(List.of());
        when(subscriptionService.getSchoolSubscription(7L)).thenReturn(
                new SchoolSubscriptionResponse(1L, 7L, 2L, "STANDARD", "Standard", SubscriptionStatus.ACTIVE,
                        OffsetDateTime.now().minusDays(5), OffsetDateTime.now().plusDays(25), false, false)
        );

        platformAdminService.deactivateSchool(7L);

        assertThat(activeSchool.getActive()).isFalse();
        assertThat(activeSchool.getDeactivatedAt()).isNotNull();
        assertThat(activeShare.getActive()).isFalse();
        assertThat(activeShare.getRevokedAt()).isNotNull();
        verify(shareRepository).saveAll(any());
    }

    private SchoolTemplate buildTemplate(String code, SchoolType type, int periodsPerDay, int gradeCount, int streamCount, int subjectCount) {
        StringBuilder grid = new StringBuilder("[");
        for (int p = 1; p <= periodsPerDay; p++) {
            if (p > 1) grid.append(',');
            String slotType = (p == 4 && periodsPerDay > 5) ? "INTERVAL" : "TEACHING";
            grid.append(String.format("{\"periodNo\":%d,\"startTime\":\"0%d:00\",\"endTime\":\"0%d:40\",\"slotType\":\"%s\"}",
                    p, Math.min(9, 7 + p), Math.min(9, 7 + p), slotType));
        }
        grid.append(']');

        StringBuilder grades = new StringBuilder("[");
        for (int g = 1; g <= gradeCount; g++) {
            if (g > 1) grades.append(',');
            String lvl = g <= 5 ? "PRIMARY" : (g <= 9 ? "JUNIOR_SECONDARY" : (g <= 11 ? "OL" : "AL"));
            grades.append(String.format("{\"gradeNo\":%d,\"level\":\"%s\"}", g, lvl));
        }
        grades.append(']');

        List<String> streamNames = List.of("Science", "Commerce", "Arts", "Technology").subList(0, streamCount);
        String streamsJson = "[" + streamNames.stream().map(s -> "\"" + s + "\"").collect(java.util.stream.Collectors.joining(",")) + "]";

        String mediumsJson = type == SchoolType.GOV_TYPE2 || type == SchoolType.GOV_TYPE3
                ? "[\"SI\",\"TA\"]"
                : "[\"SI\",\"TA\",\"EN\"]";

        StringBuilder subjects = new StringBuilder("[");
        for (int i = 1; i <= subjectCount; i++) {
            if (i > 1) subjects.append(',');
            subjects.append(String.format(
                    "{\"code\":\"SUB%d\",\"nameEn\":\"Subject %d\",\"nameSi\":\"විෂය %d\",\"nameTa\":\"பாடம் %d\",\"isReligion\":false,\"isPractical\":false}",
                    i, i, i, i));
        }
        subjects.append(']');

        String weightsJson = "[{\"constraintCode\":\"SUBJECT_MAX_PER_DAY\",\"isHard\":false,\"weight\":10,\"enabled\":true},"
                + "{\"constraintCode\":\"TEACHER_MINIMIZE_GAPS\",\"isHard\":false,\"weight\":3,\"enabled\":true}]";

        return SchoolTemplate.builder()
                .id(1L)
                .code(code)
                .name(code)
                .schoolType(type)
                .timeGridJson(grid.toString())
                .gradesJson(grades.toString())
                .streamsJson(streamsJson)
                .mediumsJson(mediumsJson)
                .subjectsJson(subjects.toString())
                .constraintWeightsJson(weightsJson)
                .active(true)
                .build();
    }
}
