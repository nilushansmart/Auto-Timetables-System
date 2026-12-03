package me.nilushan.timetables_be.service.impl;

import lombok.RequiredArgsConstructor;
import me.nilushan.timetables_be.dto.auth.*;
import me.nilushan.timetables_be.exception.BadRequestException;
import me.nilushan.timetables_be.exception.ResourceNotFoundException;
import me.nilushan.timetables_be.exception.UnauthorizedException;
import me.nilushan.timetables_be.model.entity.AppUser;
import me.nilushan.timetables_be.model.entity.PasswordSetupToken;
import me.nilushan.timetables_be.model.entity.RefreshToken;
import me.nilushan.timetables_be.model.entity.School;
import me.nilushan.timetables_be.repository.AppUserRepository;
import me.nilushan.timetables_be.repository.PasswordSetupTokenRepository;
import me.nilushan.timetables_be.repository.RefreshTokenRepository;
import me.nilushan.timetables_be.repository.SchoolRepository;
import me.nilushan.timetables_be.security.CustomUserDetails;
import me.nilushan.timetables_be.security.JwtTokenProvider;
import me.nilushan.timetables_be.security.LoginAttemptService;
import me.nilushan.timetables_be.service.AuditLogService;
import me.nilushan.timetables_be.service.AuthService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Profile;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;

@Service
@Profile("!worker")
public class AuthServiceImpl implements AuthService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final AuthenticationManager authenticationManager;
    private final JwtTokenProvider tokenProvider;
    private final LoginAttemptService loginAttemptService;
    private final AppUserRepository userRepository;
    private final PasswordSetupTokenRepository setupTokenRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final SchoolRepository schoolRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuditLogService auditLogService;

    @Autowired
    public AuthServiceImpl(
            AuthenticationManager authenticationManager,
            JwtTokenProvider tokenProvider,
            LoginAttemptService loginAttemptService,
            AppUserRepository userRepository,
            PasswordSetupTokenRepository setupTokenRepository,
            RefreshTokenRepository refreshTokenRepository,
            SchoolRepository schoolRepository,
            PasswordEncoder passwordEncoder,
            AuditLogService auditLogService) {
        this.authenticationManager = authenticationManager;
        this.tokenProvider = tokenProvider;
        this.loginAttemptService = loginAttemptService;
        this.userRepository = userRepository;
        this.setupTokenRepository = setupTokenRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.schoolRepository = schoolRepository;
        this.passwordEncoder = passwordEncoder;
        this.auditLogService = auditLogService;
    }

    public AuthServiceImpl(
            AuthenticationManager authenticationManager,
            JwtTokenProvider tokenProvider,
            AppUserRepository userRepository,
            PasswordSetupTokenRepository setupTokenRepository,
            SchoolRepository schoolRepository,
            PasswordEncoder passwordEncoder,
            AuditLogService auditLogService) {
        this(authenticationManager, tokenProvider, null, userRepository, setupTokenRepository,
                null, schoolRepository, passwordEncoder, auditLogService);
    }

    @Override
    @Transactional(noRollbackFor = AuthenticationException.class)
    public LoginResponse login(LoginRequest request, String clientIp) {
        if (loginAttemptService != null) {
            loginAttemptService.checkAllowed(request.email(), clientIp);
        }

        Authentication authentication;
        try {
            authentication = authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(request.email(), request.password())
            );
        } catch (AuthenticationException ex) {
            if (loginAttemptService != null && loginAttemptService.recordFailure(request.email(), clientIp)) {
                auditLogService.log(null, null, "USER_ACCOUNT_LOCKED", "app_user",
                        null, Map.of("email", request.email(), "clientIp", safeIp(clientIp)));
            }
            throw ex;
        }

        if (loginAttemptService != null) {
            loginAttemptService.recordSuccess(request.email(), clientIp);
        }

        CustomUserDetails userDetails = (CustomUserDetails) authentication.getPrincipal();
        String token = tokenProvider.generateToken(userDetails);
        String rawRefreshToken = refreshTokenRepository != null
                ? issueRefreshToken(userDetails.getId(), userDetails.getSchoolId())
                : null;

        userRepository.findById(userDetails.getId()).ifPresent(user -> {
            user.setLastLoginAt(OffsetDateTime.now());
            userRepository.save(user);
        });

        auditLogService.log(userDetails.getSchoolId(), userDetails.getId(), "USER_LOGIN", "app_user",
                userDetails.getId(), Map.of("role", userDetails.getRole().name()));

        return new LoginResponse(
                token,
                rawRefreshToken,
                "Bearer",
                tokenProvider.getExpirationSeconds(),
                toUserResponse(userDetails)
        );
    }

    @Override
    @Transactional
    public LoginResponse refresh(RefreshTokenRequest request) {
        String tokenHash = sha256(request.refreshToken().trim());
        RefreshToken existing = refreshTokenRepository.findByTokenHash(tokenHash)
                .orElseThrow(() -> new UnauthorizedException("Invalid refresh token"));

        OffsetDateTime now = OffsetDateTime.now();
        if (existing.getRevokedAt() != null) {
            // Replay/reuse of a rotated refresh token revokes all active tokens for that user.
            refreshTokenRepository.revokeAllActiveForUser(existing.getUserId(), now);
            auditLogService.log(existing.getSchoolId(), existing.getUserId(), "REFRESH_TOKEN_REUSE_DETECTED",
                    "refresh_token", existing.getId(), Map.of());
            throw new UnauthorizedException("Refresh token has already been rotated or revoked");
        }

        if (existing.getExpiresAt().isBefore(now)) {
            existing.setRevokedAt(now);
            refreshTokenRepository.save(existing);
            throw new UnauthorizedException("Refresh token has expired");
        }

        AppUser user = userRepository.findById(existing.getUserId())
                .orElseThrow(() -> new UnauthorizedException("Account not found"));
        if (!Boolean.TRUE.equals(user.getActive())) {
            existing.setRevokedAt(now);
            refreshTokenRepository.save(existing);
            throw new UnauthorizedException("Account is deactivated");
        }

        existing.setRevokedAt(now);
        refreshTokenRepository.save(existing);

        CustomUserDetails principal = CustomUserDetails.builder()
                .id(user.getId())
                .schoolId(user.getSchoolId())
                .email(user.getEmail())
                .password(user.getPasswordHash())
                .fullName(user.getFullName())
                .role(user.getRole())
                .active(Boolean.TRUE.equals(user.getActive()))
                .build();
        String nextAccessToken = tokenProvider.generateToken(principal);
        String nextRefreshToken = issueRefreshToken(user.getId(), user.getSchoolId());

        return new LoginResponse(
                nextAccessToken,
                nextRefreshToken,
                "Bearer",
                tokenProvider.getExpirationSeconds(),
                toUserResponse(principal)
        );
    }

    @Override
    @Transactional
    public void logout(RefreshTokenRequest request) {
        if (request == null || request.refreshToken() == null || request.refreshToken().isBlank()) {
            return;
        }
        String tokenHash = sha256(request.refreshToken().trim());
        refreshTokenRepository.findByTokenHash(tokenHash).ifPresent(token -> {
            if (token.getRevokedAt() == null) {
                token.setRevokedAt(OffsetDateTime.now());
                refreshTokenRepository.save(token);
            }
        });
    }

    @Override
    @Transactional(readOnly = true)
    public PasswordSetupValidationResponse validatePasswordSetupToken(String token) {
        if (token == null || token.isBlank()) {
            return new PasswordSetupValidationResponse(false, null, null, null, null);
        }
        PasswordSetupToken setupToken = setupTokenRepository.findByToken(token.trim()).orElse(null);
        if (setupToken == null || setupToken.getUsedAt() != null
                || setupToken.getExpiresAt().isBefore(OffsetDateTime.now())) {
            return new PasswordSetupValidationResponse(false, null, null, null, null);
        }
        AppUser user = userRepository.findById(setupToken.getUserId()).orElse(null);
        if (user == null || !Boolean.TRUE.equals(user.getActive())) {
            return new PasswordSetupValidationResponse(false, null, null, null, null);
        }
        String schoolName = user.getSchoolId() != null
                ? schoolRepository.findById(user.getSchoolId()).map(School::getName).orElse(null)
                : null;
        return new PasswordSetupValidationResponse(true, user.getEmail(), user.getFullName(), schoolName, setupToken.getExpiresAt());
    }

    @Override
    @Transactional
    public void completePasswordSetup(SetupPasswordRequest request) {
        PasswordSetupToken setupToken = setupTokenRepository.findByToken(request.token().trim())
                .orElseThrow(() -> new BadRequestException("Invalid password setup token"));
        if (setupToken.getUsedAt() != null) {
            throw new BadRequestException("This password setup link has already been used");
        }
        if (setupToken.getExpiresAt().isBefore(OffsetDateTime.now())) {
            throw new BadRequestException("This password setup link has expired");
        }

        AppUser user = userRepository.findById(setupToken.getUserId())
                .orElseThrow(() -> new ResourceNotFoundException("AppUser", setupToken.getUserId()));

        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        user.setActive(true);
        userRepository.save(user);

        setupToken.setUsedAt(OffsetDateTime.now());
        setupTokenRepository.save(setupToken);

        auditLogService.log(user.getSchoolId(), user.getId(), "PASSWORD_SETUP_COMPLETED", "app_user",
                user.getId(), Map.of("email", user.getEmail()));
    }

    private String issueRefreshToken(Long userId, Long schoolId) {
        byte[] bytes = new byte[48];
        SECURE_RANDOM.nextBytes(bytes);
        String raw = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);

        RefreshToken entity = RefreshToken.builder()
                .userId(userId)
                .schoolId(schoolId)
                .tokenHash(sha256(raw))
                .expiresAt(OffsetDateTime.now().plusSeconds(tokenProvider.getRefreshExpirationSeconds()))
                .build();
        refreshTokenRepository.save(entity);
        return raw;
    }

    private static UserResponse toUserResponse(CustomUserDetails userDetails) {
        return new UserResponse(
                userDetails.getId(),
                userDetails.getSchoolId(),
                userDetails.getEmail(),
                userDetails.getFullName(),
                userDetails.getRole()
        );
    }

    private static String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashed = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashed);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }

    private static String safeIp(String clientIp) {
        return clientIp == null ? "unknown" : clientIp;
    }
}
