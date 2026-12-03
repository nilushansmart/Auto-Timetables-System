package me.nilushan.timetables_be.service.impl;

import lombok.RequiredArgsConstructor;
import me.nilushan.timetables_be.dto.auth.CreateSchoolUserRequest;
import me.nilushan.timetables_be.dto.auth.SchoolUserResponse;
import me.nilushan.timetables_be.exception.BadRequestException;
import me.nilushan.timetables_be.exception.ConflictException;
import me.nilushan.timetables_be.exception.ResourceNotFoundException;
import me.nilushan.timetables_be.exception.UnauthorizedException;
import me.nilushan.timetables_be.model.entity.AppUser;
import me.nilushan.timetables_be.model.entity.PasswordSetupToken;
import me.nilushan.timetables_be.model.enums.UserRole;
import me.nilushan.timetables_be.repository.AppUserRepository;
import me.nilushan.timetables_be.repository.PasswordSetupTokenRepository;
import me.nilushan.timetables_be.repository.TeacherRepository;
import me.nilushan.timetables_be.security.TenantContext;
import me.nilushan.timetables_be.service.AuditLogService;
import me.nilushan.timetables_be.service.SchoolUserService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class SchoolUserServiceImpl implements SchoolUserService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final AppUserRepository appUserRepository;
    private final TeacherRepository teacherRepository;
    private final PasswordSetupTokenRepository setupTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuditLogService auditLogService;

    @Override
    @Transactional
    public SchoolUserResponse createSchoolUser(CreateSchoolUserRequest request) {
        Long schoolId = TenantContext.getSchoolId();
        if (schoolId == null) {
            throw new UnauthorizedException("Tenant context required");
        }
        if (request.role() == UserRole.PLATFORM_ADMIN) {
            throw new BadRequestException("Cannot create PLATFORM_ADMIN user from a school account");
        }

        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
        if (appUserRepository.existsByEmail(normalizedEmail)) {
            throw new ConflictException("Email already registered: " + normalizedEmail);
        }

        if (request.teacherId() != null) {
            teacherRepository.findBySchoolIdAndId(schoolId, request.teacherId())
                    .orElseThrow(() -> new ResourceNotFoundException("Teacher", request.teacherId()));
        } else if (request.role() == UserRole.TEACHER) {
            throw new BadRequestException("teacherId is required when creating a TEACHER login account");
        }

        boolean hasPassword = request.password() != null && !request.password().isBlank();
        String rawPassword = hasPassword ? request.password() : UUID.randomUUID().toString();

        AppUser savedUser = appUserRepository.save(AppUser.builder()
                .schoolId(schoolId)
                .teacherId(request.teacherId())
                .email(normalizedEmail)
                .passwordHash(passwordEncoder.encode(rawPassword))
                .fullName(request.fullName().trim())
                .role(request.role())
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

        auditLogService.logCurrent("SCHOOL_USER_CREATED", "app_user", savedUser.getId(), Map.of(
                "role", savedUser.getRole().name(),
                "teacherId", savedUser.getTeacherId() != null ? savedUser.getTeacherId() : 0L
        ));

        return new SchoolUserResponse(
                savedUser.getId(),
                savedUser.getSchoolId(),
                savedUser.getTeacherId(),
                savedUser.getEmail(),
                savedUser.getFullName(),
                savedUser.getRole(),
                savedUser.getActive(),
                rawToken,
                tokenExpiresAt,
                savedUser.getCreatedAt()
        );
    }
}
