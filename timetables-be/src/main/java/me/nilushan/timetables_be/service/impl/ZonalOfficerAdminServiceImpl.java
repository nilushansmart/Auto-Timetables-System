package me.nilushan.timetables_be.service.impl;

import lombok.RequiredArgsConstructor;
import me.nilushan.timetables_be.config.CacheConfig;
import me.nilushan.timetables_be.dto.zonal.CreateZonalOfficerRequest;
import me.nilushan.timetables_be.dto.zonal.RegionScopeRequest;
import me.nilushan.timetables_be.dto.zonal.UpdateOfficerAssignmentsRequest;
import me.nilushan.timetables_be.dto.zonal.ZonalOfficerResponse;
import me.nilushan.timetables_be.exception.BadRequestException;
import me.nilushan.timetables_be.exception.ConflictException;
import me.nilushan.timetables_be.exception.ResourceNotFoundException;
import me.nilushan.timetables_be.model.entity.*;
import me.nilushan.timetables_be.model.enums.UserRole;
import me.nilushan.timetables_be.repository.*;
import me.nilushan.timetables_be.service.AuditLogService;
import me.nilushan.timetables_be.service.ZonalOfficerAdminService;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.util.*;

@Service
@RequiredArgsConstructor
public class ZonalOfficerAdminServiceImpl implements ZonalOfficerAdminService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final AppUserRepository appUserRepository;
    private final SchoolRepository schoolRepository;
    private final OfficerSchoolAssignmentRepository schoolAssignmentRepository;
    private final OfficerRegionAssignmentRepository regionAssignmentRepository;
    private final PasswordSetupTokenRepository setupTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuditLogService auditLogService;

    @Override
    @Transactional
    @CacheEvict(cacheNames = {
            CacheConfig.CACHE_ZONAL_DASHBOARD,
            CacheConfig.CACHE_ZONAL_SCHOOLS,
            CacheConfig.CACHE_ZONAL_SCHOOL_DETAIL,
            CacheConfig.CACHE_ZONAL_COMPARE
    }, allEntries = true)
    public ZonalOfficerResponse createOfficer(CreateZonalOfficerRequest request) {
        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
        if (appUserRepository.existsByEmail(normalizedEmail)) {
            throw new ConflictException("Email already registered: " + normalizedEmail);
        }

        boolean hasPassword = request.password() != null && !request.password().isBlank();
        String rawPassword = hasPassword ? request.password() : UUID.randomUUID().toString();

        AppUser savedUser = appUserRepository.save(AppUser.builder()
                .schoolId(null)
                .teacherId(null)
                .email(normalizedEmail)
                .passwordHash(passwordEncoder.encode(rawPassword))
                .fullName(request.fullName().trim())
                .role(UserRole.ZONAL_OFFICER)
                .active(true)
                .build());

        String rawToken = null;
        OffsetDateTime tokenExpiresAt = null;
        if (!hasPassword) {
            byte[] bytes = new byte[32];
            SECURE_RANDOM.nextBytes(bytes);
            rawToken = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
            tokenExpiresAt = OffsetDateTime.now().plusHours(48);
            setupTokenRepository.save(PasswordSetupToken.builder()
                    .userId(savedUser.getId())
                    .token(rawToken)
                    .expiresAt(tokenExpiresAt)
                    .build());
        }

        AssignmentResult assignments = replaceOfficerAssignments(
                savedUser.getId(), request.schoolIds(), request.regions());

        auditLogService.logCurrent("OFFICER_CREATED", "app_user", savedUser.getId(), Map.of(
                "assignedSchoolIdsCount", assignments.schoolIds().size(),
                "assignedRegionsCount", assignments.regions().size()
        ));

        return new ZonalOfficerResponse(
                savedUser.getId(),
                savedUser.getEmail(),
                savedUser.getFullName(),
                savedUser.getActive(),
                assignments.schoolIds(),
                assignments.regions(),
                rawToken,
                tokenExpiresAt,
                savedUser.getCreatedAt()
        );
    }

    @Override
    @Transactional(readOnly = true)
    public List<ZonalOfficerResponse> listOfficers() {
        return appUserRepository.findByRoleOrderByCreatedAtDesc(UserRole.ZONAL_OFFICER).stream()
                .map(user -> {
                    List<Long> schoolIds = schoolAssignmentRepository.findByUserId(user.getId()).stream()
                            .map(OfficerSchoolAssignment::getSchoolId)
                            .sorted()
                            .toList();
                    List<ZonalOfficerResponse.RegionScopeResponse> regions = regionAssignmentRepository
                            .findByUserId(user.getId()).stream()
                            .map(r -> new ZonalOfficerResponse.RegionScopeResponse(r.getId(), r.getProvince(), r.getZone()))
                            .toList();
                    return new ZonalOfficerResponse(
                            user.getId(),
                            user.getEmail(),
                            user.getFullName(),
                            user.getActive(),
                            schoolIds,
                            regions,
                            null,
                            null,
                            user.getCreatedAt()
                    );
                })
                .toList();
    }

    @Override
    @Transactional
    @CacheEvict(cacheNames = {
            CacheConfig.CACHE_ZONAL_DASHBOARD,
            CacheConfig.CACHE_ZONAL_SCHOOLS,
            CacheConfig.CACHE_ZONAL_SCHOOL_DETAIL,
            CacheConfig.CACHE_ZONAL_COMPARE
    }, allEntries = true)
    public ZonalOfficerResponse updateAssignments(Long userId, UpdateOfficerAssignmentsRequest request) {
        AppUser user = appUserRepository.findById(userId)
                .filter(u -> u.getRole() == UserRole.ZONAL_OFFICER)
                .orElseThrow(() -> new ResourceNotFoundException("ZONAL_OFFICER user", userId));

        AssignmentResult assignments = replaceOfficerAssignments(
                user.getId(), request.schoolIds(), request.regions());

        auditLogService.logCurrent("OFFICER_ASSIGNMENTS_UPDATED", "app_user", user.getId(), Map.of(
                "assignedSchoolIdsCount", assignments.schoolIds().size(),
                "assignedRegionsCount", assignments.regions().size()
        ));

        return new ZonalOfficerResponse(
                user.getId(),
                user.getEmail(),
                user.getFullName(),
                user.getActive(),
                assignments.schoolIds(),
                assignments.regions(),
                null,
                null,
                user.getCreatedAt()
        );
    }

    private AssignmentResult replaceOfficerAssignments(
            Long userId,
            List<Long> rawSchoolIds,
            List<RegionScopeRequest> rawRegions) {

        schoolAssignmentRepository.deleteByUserId(userId);
        regionAssignmentRepository.deleteByUserId(userId);

        List<Long> savedSchoolIds = new ArrayList<>();
        if (rawSchoolIds != null) {
            Set<Long> uniqueIds = new LinkedHashSet<>(rawSchoolIds);
            for (Long schoolId : uniqueIds) {
                if (schoolId == null) continue;
                School school = schoolRepository.findById(schoolId)
                        .filter(s -> s.getDeletedAt() == null)
                        .orElseThrow(() -> new ResourceNotFoundException("School", schoolId));
                schoolAssignmentRepository.save(OfficerSchoolAssignment.builder()
                        .userId(userId)
                        .schoolId(school.getId())
                        .build());
                savedSchoolIds.add(school.getId());
            }
        }

        List<ZonalOfficerResponse.RegionScopeResponse> savedRegions = new ArrayList<>();
        if (rawRegions != null) {
            Set<String> seenKeys = new HashSet<>();
            for (RegionScopeRequest r : rawRegions) {
                if (r == null) continue;
                String prov = trimOrNull(r.province());
                String zone = trimOrNull(r.zone());
                if (prov == null && zone == null) {
                    throw new BadRequestException("Each region scope must specify at least province or zone");
                }
                String dedupKey = (prov != null ? prov.toLowerCase(Locale.ROOT) : "") + "|"
                        + (zone != null ? zone.toLowerCase(Locale.ROOT) : "");
                if (!seenKeys.add(dedupKey)) {
                    continue;
                }
                OfficerRegionAssignment saved = regionAssignmentRepository.save(OfficerRegionAssignment.builder()
                        .userId(userId)
                        .province(prov)
                        .zone(zone)
                        .build());
                savedRegions.add(new ZonalOfficerResponse.RegionScopeResponse(
                        saved.getId(), saved.getProvince(), saved.getZone()));
            }
        }

        return new AssignmentResult(savedSchoolIds, savedRegions);
    }

    private static String trimOrNull(String value) {
        return (value == null || value.isBlank()) ? null : value.trim();
    }

    private record AssignmentResult(
            List<Long> schoolIds,
            List<ZonalOfficerResponse.RegionScopeResponse> regions) {}
}
