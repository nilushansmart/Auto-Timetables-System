package me.nilushan.timetables_be.service.impl;

import lombok.RequiredArgsConstructor;
import me.nilushan.timetables_be.dto.timeslot.TimeSlotResponse;
import me.nilushan.timetables_be.dto.timetable.PublicTimetableResponse;
import me.nilushan.timetables_be.dto.timetable.ShareLinkResponse;
import me.nilushan.timetables_be.dto.timetable.TimetableEntryResponse;
import me.nilushan.timetables_be.exception.BadRequestException;
import me.nilushan.timetables_be.exception.ResourceNotFoundException;
import me.nilushan.timetables_be.exception.UnauthorizedException;
import me.nilushan.timetables_be.model.entity.*;
import me.nilushan.timetables_be.model.enums.VersionStatus;
import me.nilushan.timetables_be.repository.*;
import me.nilushan.timetables_be.security.CustomUserDetails;
import me.nilushan.timetables_be.security.TenantContext;
import me.nilushan.timetables_be.service.TimetableService;
import me.nilushan.timetables_be.service.TimetableShareService;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.List;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class TimetableShareServiceImpl implements TimetableShareService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final TimetableShareRepository shareRepository;
    private final TimetableVersionRepository versionRepository;
    private final SchoolRepository schoolRepository;
    private final TermRepository termRepository;
    private final AcademicYearRepository academicYearRepository;
    private final TimeSlotRepository timeSlotRepository;
    private final TimetableService timetableService;
    private final PlatformTransactionManager transactionManager;

    private Long requireSchoolId() {
        Long schoolId = TenantContext.getSchoolId();
        if (schoolId == null) {
            throw new UnauthorizedException("Tenant context required");
        }
        return schoolId;
    }

    private Long getCurrentUserId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof CustomUserDetails details) {
            return details.getId();
        }
        return null;
    }

    private String generateRandomToken() {
        byte[] bytes = new byte[24];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    @Override
    @Transactional
    public ShareLinkResponse createOrGetShareLink(Long versionId) {
        Long schoolId = requireSchoolId();
        TimetableVersion version = versionRepository.findBySchoolIdAndId(schoolId, versionId)
                .orElseThrow(() -> new ResourceNotFoundException("TimetableVersion", versionId));

        if (version.getStatus() != VersionStatus.PUBLISHED) {
            throw new BadRequestException("Only a PUBLISHED timetable version can have a public share link.");
        }

        return shareRepository.findFirstBySchoolIdAndVersionIdAndActiveTrueOrderByCreatedAtDesc(schoolId, versionId)
                .map(this::toResponse)
                .orElseGet(() -> {
                    TimetableShare created = shareRepository.save(TimetableShare.builder()
                            .schoolId(schoolId)
                            .versionId(versionId)
                            .token(generateRandomToken())
                            .active(true)
                            .createdBy(getCurrentUserId())
                            .createdAt(OffsetDateTime.now())
                            .build());
                    return toResponse(created);
                });
    }

    @Override
    @Transactional(readOnly = true)
    public ShareLinkResponse getActiveShareLink(Long versionId) {
        Long schoolId = requireSchoolId();
        versionRepository.findBySchoolIdAndId(schoolId, versionId)
                .orElseThrow(() -> new ResourceNotFoundException("TimetableVersion", versionId));

        return shareRepository.findFirstBySchoolIdAndVersionIdAndActiveTrueOrderByCreatedAtDesc(schoolId, versionId)
                .map(this::toResponse)
                .orElse(null);
    }

    @Override
    @Transactional
    public void revokeShareLink(Long versionId) {
        Long schoolId = requireSchoolId();
        versionRepository.findBySchoolIdAndId(schoolId, versionId)
                .orElseThrow(() -> new ResourceNotFoundException("TimetableVersion", versionId));

        List<TimetableShare> activeLinks = shareRepository
                .findBySchoolIdAndVersionIdAndActiveTrueOrderByCreatedAtDesc(schoolId, versionId);
        OffsetDateTime now = OffsetDateTime.now();
        for (TimetableShare share : activeLinks) {
            share.setActive(false);
            share.setRevokedAt(now);
        }
        shareRepository.saveAll(activeLinks);
    }

    @Override
    public PublicTimetableResponse getPublicTimetable(String token) {
        if (token == null || token.isBlank()) {
            throw new ResourceNotFoundException("Share link not found");
        }

        TransactionTemplate resolveTx = new TransactionTemplate(transactionManager);
        resolveTx.setReadOnly(true);
        TimetableShareRepository.ResolvedShareProjection resolved = resolveTx.execute(status ->
                shareRepository.resolveActiveShare(token.trim()).orElse(null)
        );
        if (resolved == null) {
            throw new ResourceNotFoundException("Share link is invalid, revoked, or no longer published");
        }

        Long schoolId = resolved.getSchoolId();
        Long versionId = resolved.getVersionId();

        Long previousSchoolId = TenantContext.getSchoolId();
        try {
            TenantContext.setSchoolId(schoolId);
            TransactionTemplate readTx = new TransactionTemplate(transactionManager);
            readTx.setReadOnly(true);
            readTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

            return readTx.execute(status -> {
                School school = schoolRepository.findById(schoolId)
                        .orElseThrow(() -> new ResourceNotFoundException("School", schoolId));
                TimetableVersion version = versionRepository.findBySchoolIdAndId(schoolId, versionId)
                        .orElseThrow(() -> new ResourceNotFoundException("TimetableVersion", versionId));
                if (version.getStatus() != VersionStatus.PUBLISHED) {
                    throw new ResourceNotFoundException("Shared timetable version is no longer published");
                }

                Term term = termRepository.findBySchoolIdAndId(schoolId, version.getTermId()).orElse(null);
                AcademicYear ay = term != null
                        ? academicYearRepository.findBySchoolIdAndId(schoolId, term.getAcademicYearId()).orElse(null)
                        : null;

                List<TimeSlotResponse> slots = timeSlotRepository
                        .findBySchoolIdOrderByDayOfWeekAscPeriodNoAsc(schoolId).stream()
                        .map(s -> new TimeSlotResponse(
                                s.getId(), s.getSchoolId(), s.getDayOfWeek(),
                                s.getPeriodNo(), s.getStartTime(), s.getEndTime(), s.getSlotType()
                        ))
                        .toList();

                List<TimetableEntryResponse> entries = timetableService.getAllEntries(versionId);

                List<String> classNames = entries.stream()
                        .flatMap(e -> (e.classNames() != null ? e.classNames() : List.<String>of()).stream())
                        .filter(Objects::nonNull)
                        .distinct()
                        .sorted(String.CASE_INSENSITIVE_ORDER)
                        .toList();

                List<String> teacherNames = entries.stream()
                        .map(TimetableEntryResponse::teacherFullName)
                        .filter(Objects::nonNull)
                        .distinct()
                        .sorted(String.CASE_INSENSITIVE_ORDER)
                        .toList();

                return new PublicTimetableResponse(
                        school.getName(),
                        version.getName(),
                        ay != null ? Integer.valueOf(ay.getYear()) : null,
                        term != null ? Integer.valueOf(term.getTermNo()) : null,
                        version.getPublishedAt(),
                        slots,
                        classNames,
                        teacherNames,
                        entries
                );
            });
        } finally {
            if (previousSchoolId != null) {
                TenantContext.setSchoolId(previousSchoolId);
            } else {
                TenantContext.clear();
            }
        }
    }

    private ShareLinkResponse toResponse(TimetableShare s) {
        return new ShareLinkResponse(
                s.getId(),
                s.getVersionId(),
                s.getToken(),
                Boolean.TRUE.equals(s.getActive()),
                s.getCreatedAt(),
                s.getRevokedAt()
        );
    }
}
