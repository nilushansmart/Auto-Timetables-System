package me.nilushan.timetables_be.service.impl;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import me.nilushan.timetables_be.dto.platform.*;
import me.nilushan.timetables_be.exception.BadRequestException;
import me.nilushan.timetables_be.exception.ConflictException;
import me.nilushan.timetables_be.exception.ResourceNotFoundException;
import me.nilushan.timetables_be.model.entity.*;
import me.nilushan.timetables_be.model.enums.*;
import me.nilushan.timetables_be.repository.*;
import me.nilushan.timetables_be.security.TenantContext;
import me.nilushan.timetables_be.service.AuditLogService;
import me.nilushan.timetables_be.service.PlatformAdminService;
import me.nilushan.timetables_be.service.SubscriptionService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class PlatformAdminServiceImpl implements PlatformAdminService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final int SETUP_TOKEN_TTL_HOURS = 48;

    private final SchoolRepository schoolRepository;
    private final SchoolTemplateRepository templateRepository;
    private final SubscriptionPlanRepository planRepository;
    private final SchoolSubscriptionRepository subscriptionRepository;
    private final AppUserRepository appUserRepository;
    private final PasswordSetupTokenRepository setupTokenRepository;
    private final AcademicYearRepository academicYearRepository;
    private final TermRepository termRepository;
    private final TimeSlotRepository timeSlotRepository;
    private final GradeRepository gradeRepository;
    private final StreamRepository streamRepository;
    private final MediumRepository mediumRepository;
    private final SubjectRepository subjectRepository;
    private final ConstraintConfigRepository constraintConfigRepository;
    private final TimetableShareRepository shareRepository;
    private final SubscriptionService subscriptionService;
    private final AuditLogService auditLogService;
    private final PasswordEncoder passwordEncoder;
    private final ObjectMapper objectMapper;
    private final PlatformTransactionManager transactionManager;

    @Override
    @Transactional(readOnly = true)
    public Page<PlatformSchoolResponse> listSchools(boolean includeDeleted, Pageable pageable) {
        Map<Long, SchoolRepository.PlatformSchoolUsageProjection> statsBySchool =
                schoolRepository.fetchPlatformSchoolUsageStats().stream()
                        .collect(Collectors.toMap(
                                SchoolRepository.PlatformSchoolUsageProjection::getSchoolId,
                                Function.identity(),
                                (a, b) -> a
                        ));

        Page<School> schools = includeDeleted
                ? schoolRepository.findAllByOrderByCreatedAtDesc(pageable)
                : schoolRepository.findByDeletedAtIsNullOrderByCreatedAtDesc(pageable);

        return schools.map(school -> toPlatformResponse(school, statsBySchool.get(school.getId())));
    }

    @Override
    @Transactional(readOnly = true)
    public PlatformSchoolResponse getSchool(Long schoolId) {
        School school = schoolRepository.findById(schoolId)
                .orElseThrow(() -> new ResourceNotFoundException("School", schoolId));

        SchoolRepository.PlatformSchoolUsageProjection stats =
                schoolRepository.fetchPlatformSchoolUsageStats().stream()
                        .filter(p -> p.getSchoolId().equals(schoolId))
                        .findFirst()
                        .orElse(null);

        return toPlatformResponse(school, stats);
    }

    @Override
    @Transactional(readOnly = true)
    public List<PlatformSchoolUserSummaryResponse> listSchoolUsers(Long schoolId) {
        schoolRepository.findById(schoolId)
                .orElseThrow(() -> new ResourceNotFoundException("School", schoolId));

        List<AppUser> users = appUserRepository.findBySchoolId(schoolId, Pageable.unpaged()).getContent();
        if (users.isEmpty()) {
            return List.of();
        }
        Set<Long> pendingUserIds = setupTokenRepository
                .findByUserIdInAndUsedAtIsNull(users.stream().map(AppUser::getId).toList())
                .stream()
                .map(PasswordSetupToken::getUserId)
                .collect(Collectors.toSet());

        return users.stream()
                .map(u -> new PlatformSchoolUserSummaryResponse(
                        u.getId(),
                        u.getRole(),
                        u.getActive(),
                        pendingUserIds.contains(u.getId()),
                        u.getLastLoginAt(),
                        u.getCreatedAt()
                ))
                .toList();
    }

    @Override
    public CreateSchoolResponse createSchool(CreateSchoolRequest request) {
        String normalizedEmail = request.adminEmail().trim().toLowerCase(Locale.ROOT);
        String normalizedCensus = request.censusNo() != null && !request.censusNo().isBlank()
                ? request.censusNo().trim()
                : null;

        if (normalizedCensus != null && schoolRepository.findByCensusNo(normalizedCensus).isPresent()) {
            throw new ConflictException("A school with census number '" + normalizedCensus + "' already exists");
        }
        if (appUserRepository.existsByEmail(normalizedEmail)) {
            throw new ConflictException("Email already registered: " + normalizedEmail);
        }

        SchoolTemplate template = resolveTemplate(request.templateCode(), request.type());
        String planCode = (request.planCode() == null || request.planCode().isBlank())
                ? "FREE_TRIAL"
                : request.planCode().trim().toUpperCase(Locale.ROOT);
        SubscriptionPlan plan = planRepository.findByCode(planCode)
                .orElseThrow(() -> new ResourceNotFoundException("SubscriptionPlan code=" + planCode));

        OffsetDateTime now = OffsetDateTime.now();
        String rawToken = generateSecureToken();
        OffsetDateTime tokenExpiresAt = now.plusHours(SETUP_TOKEN_TTL_HOURS);
        int trialDays = request.trialDays() != null && request.trialDays() > 0 ? request.trialDays() : 30;
        OffsetDateTime subExpiresAt = plan.getBillingCycle() == BillingCycle.ANNUAL && !"FREE_TRIAL".equals(plan.getCode())
                ? now.plusYears(1)
                : now.plusDays(trialDays);
        SubscriptionStatus initialSubStatus = "FREE_TRIAL".equals(plan.getCode())
                ? SubscriptionStatus.TRIAL
                : SubscriptionStatus.ACTIVE;

        TransactionTemplate tx = new TransactionTemplate(transactionManager);

        // Phase A: Create school, initial SCHOOL_ADMIN with one-time setup token, and subscription
        OnboardingCoreResult core = tx.execute(status -> {
            School savedSchool = schoolRepository.save(School.builder()
                    .censusNo(normalizedCensus)
                    .name(request.name().trim())
                    .type(request.type())
                    .province(trimOrNull(request.province()))
                    .zone(trimOrNull(request.zone()))
                    .district(trimOrNull(request.district()))
                    .timezone(request.timezone() != null && !request.timezone().isBlank()
                            ? request.timezone().trim()
                            : "Asia/Colombo")
                    .active(true)
                    .build());

            AppUser savedAdmin = appUserRepository.save(AppUser.builder()
                    .schoolId(savedSchool.getId())
                    .email(normalizedEmail)
                    .passwordHash(passwordEncoder.encode(UUID.randomUUID().toString()))
                    .fullName(request.adminFullName().trim())
                    .role(UserRole.SCHOOL_ADMIN)
                    .active(true)
                    .build());

            setupTokenRepository.save(PasswordSetupToken.builder()
                    .userId(savedAdmin.getId())
                    .token(rawToken)
                    .expiresAt(tokenExpiresAt)
                    .build());

            SchoolSubscription savedSub = subscriptionRepository.save(SchoolSubscription.builder()
                    .schoolId(savedSchool.getId())
                    .planId(plan.getId())
                    .status(initialSubStatus)
                    .startsAt(now)
                    .expiresAt(subExpiresAt)
                    .autoRenew(false)
                    .build());

            return new OnboardingCoreResult(savedSchool, savedAdmin, savedSub);
        });

        // Phase B: Provision tenant-scoped data under explicit school TenantContext for PostgreSQL RLS
        TemplateCounts counts;
        try {
            counts = provisionTemplateInTenantContext(core.school().getId(), template);
        } catch (RuntimeException ex) {
            log.error("Failed provisioning template {} for school {}: {}", template.getCode(), core.school().getId(), ex.getMessage());
            cleanupPartialSchool(core.school().getId(), tx);
            throw ex;
        }

        auditLogService.log(
                core.school().getId(),
                null,
                "SCHOOL_ONBOARDED",
                "school",
                core.school().getId(),
                Map.of(
                        "templateCode", template.getCode(),
                        "planCode", plan.getCode(),
                        "adminUserId", core.admin().getId()
                )
        );

        SchoolSubscriptionResponse subResp = new SchoolSubscriptionResponse(
                core.subscription().getId(),
                core.school().getId(),
                plan.getId(),
                plan.getCode(),
                plan.getName(),
                core.subscription().getStatus(),
                core.subscription().getStartsAt(),
                core.subscription().getExpiresAt(),
                core.subscription().getAutoRenew(),
                false
        );

        PlatformSchoolResponse schoolResp = toPlatformResponse(core.school(), null, subResp);

        return new CreateSchoolResponse(
                schoolResp,
                core.admin().getId(),
                core.admin().getEmail(),
                rawToken,
                "/setup-password?token=" + rawToken,
                tokenExpiresAt,
                template.getCode(),
                counts.timeSlots(),
                counts.grades(),
                counts.streams(),
                counts.subjects(),
                counts.constraintConfigs(),
                subResp
        );
    }

    @Override
    @Transactional
    public PlatformSchoolResponse updateSchool(Long schoolId, UpdateSchoolRequest request) {
        School school = schoolRepository.findById(schoolId)
                .filter(s -> s.getDeletedAt() == null)
                .orElseThrow(() -> new ResourceNotFoundException("School", schoolId));

        String normalizedCensus = trimOrNull(request.censusNo());
        if (normalizedCensus != null) {
            schoolRepository.findByCensusNo(normalizedCensus)
                    .filter(other -> !other.getId().equals(schoolId))
                    .ifPresent(other -> {
                        throw new ConflictException("Census number already in use by school id=" + other.getId());
                    });
        }

        school.setCensusNo(normalizedCensus);
        school.setName(request.name().trim());
        school.setType(request.type());
        school.setProvince(trimOrNull(request.province()));
        school.setZone(trimOrNull(request.zone()));
        school.setDistrict(trimOrNull(request.district()));
        if (request.timezone() != null && !request.timezone().isBlank()) {
            school.setTimezone(request.timezone().trim());
        }

        School saved = schoolRepository.save(school);
        auditLogService.logCurrent("SCHOOL_UPDATED", "school", saved.getId(), Map.of(
                "name", saved.getName(),
                "type", saved.getType().name()
        ));
        return getSchool(saved.getId());
    }

    @Override
    @Transactional
    public PlatformSchoolResponse activateSchool(Long schoolId) {
        School school = schoolRepository.findById(schoolId)
                .orElseThrow(() -> new ResourceNotFoundException("School", schoolId));
        if (school.getDeletedAt() != null) {
            throw new BadRequestException("Cannot activate a soft-deleted school directly; restore it first");
        }
        school.setActive(true);
        school.setDeactivatedAt(null);
        School saved = schoolRepository.save(school);
        auditLogService.logCurrent("SCHOOL_ACTIVATED", "school", saved.getId(), Map.of("active", true));
        return getSchool(saved.getId());
    }

    @Override
    public PlatformSchoolResponse deactivateSchool(Long schoolId) {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.executeWithoutResult(status -> {
            School school = schoolRepository.findById(schoolId)
                    .filter(s -> s.getDeletedAt() == null)
                    .orElseThrow(() -> new ResourceNotFoundException("School", schoolId));
            school.setActive(false);
            school.setDeactivatedAt(OffsetDateTime.now());
            schoolRepository.save(school);
        });

        // Revoke active public timetable share tokens inside the tenant's RLS context
        revokeActiveSharesForSchool(schoolId, tx);

        auditLogService.logCurrent("SCHOOL_DEACTIVATED", "school", schoolId, Map.of("active", false));
        return getSchool(schoolId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<SchoolTemplateResponse> listTemplates() {
        return templateRepository.findByActiveTrueOrderByIdAsc().stream()
                .map(t -> {
                    List<TemplateTimeSlot> grid = readJson(t.getTimeGridJson(), new TypeReference<>() {});
                    int teachingPeriods = (int) grid.stream()
                            .filter(s -> s.slotType() == SlotType.TEACHING)
                            .count();
                    List<TemplateGrade> grades = readJson(t.getGradesJson(), new TypeReference<>() {});
                    String gradesSummary = grades.isEmpty()
                            ? "Custom"
                            : "Grades " + grades.stream().mapToInt(TemplateGrade::gradeNo).min().orElse(1)
                            + "–" + grades.stream().mapToInt(TemplateGrade::gradeNo).max().orElse(13);
                    List<String> streams = readJson(t.getStreamsJson(), new TypeReference<>() {});
                    List<String> mediums = readJson(t.getMediumsJson(), new TypeReference<>() {});
                    List<TemplateSubject> subjects = readJson(t.getSubjectsJson(), new TypeReference<>() {});
                    return new SchoolTemplateResponse(
                            t.getId(),
                            t.getCode(),
                            t.getName(),
                            t.getSchoolType(),
                            t.getDescription(),
                            teachingPeriods,
                            gradesSummary,
                            streams,
                            mediums,
                            subjects.size(),
                            t.getCreatedAt()
                    );
                })
                .toList();
    }

    private TemplateCounts provisionTemplateInTenantContext(Long schoolId, SchoolTemplate template) {
        Long prevSchool = TenantContext.getSchoolId();
        boolean prevPlatform = TenantContext.isPlatformAdmin();
        TransactionTemplate tx = new TransactionTemplate(transactionManager);

        try {
            TenantContext.setPlatformAdmin(false);
            TenantContext.setSchoolId(schoolId);

            return tx.execute(status -> {
                short year = (short) LocalDate.now().getYear();
                AcademicYear ay = academicYearRepository.save(AcademicYear.builder()
                        .schoolId(schoolId)
                        .year(year)
                        .build());

                termRepository.save(Term.builder()
                        .schoolId(schoolId)
                        .academicYearId(ay.getId())
                        .termNo((short) 1)
                        .startDate(LocalDate.of(year, 1, 1))
                        .endDate(LocalDate.of(year, 4, 30))
                        .build());

                // Validate medium codes referenced in the template exist in the reference table
                List<String> mediums = readJson(template.getMediumsJson(), new TypeReference<>() {});
                for (String code : mediums) {
                    mediumRepository.findByCode(code)
                            .orElseThrow(() -> new BadRequestException("Unknown medium code in template: " + code));
                }

                List<TemplateTimeSlot> grid = readJson(template.getTimeGridJson(), new TypeReference<>() {});
                int slotsCreated = 0;
                for (short day = 1; day <= 5; day++) {
                    for (TemplateTimeSlot entry : grid) {
                        timeSlotRepository.save(TimeSlot.builder()
                                .schoolId(schoolId)
                                .dayOfWeek(day)
                                .periodNo(entry.periodNo())
                                .startTime(LocalTime.parse(entry.startTime()))
                                .endTime(LocalTime.parse(entry.endTime()))
                                .slotType(entry.slotType())
                                .build());
                        slotsCreated++;
                    }
                }

                List<TemplateGrade> grades = readJson(template.getGradesJson(), new TypeReference<>() {});
                for (TemplateGrade g : grades) {
                    gradeRepository.save(Grade.builder()
                            .schoolId(schoolId)
                            .gradeNo(g.gradeNo())
                            .level(g.level())
                            .build());
                }

                List<String> streams = readJson(template.getStreamsJson(), new TypeReference<>() {});
                for (String streamName : streams) {
                    streamRepository.save(Stream.builder()
                            .schoolId(schoolId)
                            .name(streamName)
                            .build());
                }

                List<TemplateSubject> subjects = readJson(template.getSubjectsJson(), new TypeReference<>() {});
                for (TemplateSubject s : subjects) {
                    subjectRepository.save(Subject.builder()
                            .schoolId(schoolId)
                            .code(s.code())
                            .nameEn(s.nameEn())
                            .nameSi(s.nameSi())
                            .nameTa(s.nameTa())
                            .isReligion(Boolean.TRUE.equals(s.isReligion()))
                            .isPractical(Boolean.TRUE.equals(s.isPractical()))
                            .build());
                }

                List<TemplateConstraint> constraints = readJson(template.getConstraintWeightsJson(), new TypeReference<>() {});
                for (TemplateConstraint c : constraints) {
                    constraintConfigRepository.save(ConstraintConfig.builder()
                            .schoolId(schoolId)
                            .constraintCode(c.constraintCode())
                            .isHard(Boolean.TRUE.equals(c.isHard()))
                            .weight(c.weight() != null ? c.weight() : 1)
                            .enabled(c.enabled() == null || c.enabled())
                            .build());
                }

                return new TemplateCounts(slotsCreated, grades.size(), streams.size(), subjects.size(), constraints.size());
            });
        } finally {
            TenantContext.setSchoolId(prevSchool);
            TenantContext.setPlatformAdmin(prevPlatform);
        }
    }

    private void revokeActiveSharesForSchool(Long schoolId, TransactionTemplate tx) {
        Long prevSchool = TenantContext.getSchoolId();
        boolean prevPlatform = TenantContext.isPlatformAdmin();
        try {
            TenantContext.setPlatformAdmin(false);
            TenantContext.setSchoolId(schoolId);
            tx.executeWithoutResult(status -> {
                OffsetDateTime now = OffsetDateTime.now();
                List<TimetableShare> activeShares = shareRepository.findBySchoolIdAndActiveTrue(schoolId);
                for (TimetableShare share : activeShares) {
                    share.setActive(false);
                    share.setRevokedAt(now);
                }
                if (!activeShares.isEmpty()) {
                    shareRepository.saveAll(activeShares);
                }
            });
        } finally {
            TenantContext.setSchoolId(prevSchool);
            TenantContext.setPlatformAdmin(prevPlatform);
        }
    }

    private void cleanupPartialSchool(Long schoolId, TransactionTemplate tx) {
        try {
            tx.executeWithoutResult(status -> schoolRepository.purgeSchoolData(schoolId));
        } catch (Exception cleanupEx) {
            log.error("Failed partial school cleanup for school {}: {}", schoolId, cleanupEx.getMessage());
        }
    }

    private SchoolTemplate resolveTemplate(String templateCode, SchoolType schoolType) {
        if (templateCode != null && !templateCode.isBlank()) {
            return templateRepository.findByCode(templateCode.trim().toUpperCase(Locale.ROOT))
                    .orElseThrow(() -> new ResourceNotFoundException("SchoolTemplate code=" + templateCode));
        }
        return templateRepository.findFirstBySchoolTypeAndActiveTrue(schoolType)
                .or(() -> templateRepository.findByCode("GOV_1AB_STANDARD"))
                .orElseThrow(() -> new ResourceNotFoundException("No active school template found for " + schoolType));
    }

    private PlatformSchoolResponse toPlatformResponse(
            School school,
            SchoolRepository.PlatformSchoolUsageProjection stats) {
        SchoolSubscriptionResponse sub = null;
        try {
            sub = subscriptionService.getSchoolSubscription(school.getId());
        } catch (ResourceNotFoundException ignored) {
            // School has no subscription yet
        }
        return toPlatformResponse(school, stats, sub);
    }

    private PlatformSchoolResponse toPlatformResponse(
            School school,
            SchoolRepository.PlatformSchoolUsageProjection stats,
            SchoolSubscriptionResponse sub) {
        return new PlatformSchoolResponse(
                school.getId(),
                school.getCensusNo(),
                school.getName(),
                school.getType(),
                school.getProvince(),
                school.getZone(),
                school.getDistrict(),
                school.getTimezone(),
                school.getActive(),
                school.getDeactivatedAt(),
                school.getDeletedAt(),
                school.getPurgeAfter(),
                school.getCreatedAt(),
                stats != null && stats.getTeacherCount() != null ? stats.getTeacherCount() : 0L,
                stats != null && stats.getClassCount() != null ? stats.getClassCount() : 0L,
                stats != null ? toOffsetDateTime(stats.getLastLoginAt()) : null,
                stats != null ? toOffsetDateTime(stats.getLastTimetableGeneratedAt()) : null,
                sub
        );
    }

    private <T> T readJson(String json, TypeReference<T> ref) {
        try {
            return objectMapper.readValue(json, ref);
        } catch (Exception ex) {
            throw new IllegalStateException("Malformed template JSON: " + ex.getMessage(), ex);
        }
    }

    private static OffsetDateTime toOffsetDateTime(Instant instant) {
        return instant != null ? instant.atOffset(ZoneOffset.UTC) : null;
    }

    private static String trimOrNull(String value) {
        return (value == null || value.isBlank()) ? null : value.trim();
    }

    private static String generateSecureToken() {
        byte[] bytes = new byte[32];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private record OnboardingCoreResult(School school, AppUser admin, SchoolSubscription subscription) {}

    private record TemplateCounts(int timeSlots, int grades, int streams, int subjects, int constraintConfigs) {}

    private record TemplateTimeSlot(short periodNo, String startTime, String endTime, SlotType slotType) {}

    private record TemplateGrade(short gradeNo, GradeLevel level) {}

    private record TemplateSubject(String code, String nameEn, String nameSi, String nameTa, Boolean isReligion, Boolean isPractical) {}

    private record TemplateConstraint(String constraintCode, Boolean isHard, Integer weight, Boolean enabled) {}
}
