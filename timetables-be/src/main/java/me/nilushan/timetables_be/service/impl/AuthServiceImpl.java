package me.nilushan.timetables_be.service.impl;

import lombok.RequiredArgsConstructor;
import me.nilushan.timetables_be.dto.auth.*;
import me.nilushan.timetables_be.exception.BadRequestException;
import me.nilushan.timetables_be.exception.ResourceNotFoundException;
import me.nilushan.timetables_be.model.entity.AppUser;
import me.nilushan.timetables_be.model.entity.PasswordSetupToken;
import me.nilushan.timetables_be.model.entity.School;
import me.nilushan.timetables_be.repository.AppUserRepository;
import me.nilushan.timetables_be.repository.PasswordSetupTokenRepository;
import me.nilushan.timetables_be.repository.SchoolRepository;
import me.nilushan.timetables_be.security.CustomUserDetails;
import me.nilushan.timetables_be.security.JwtTokenProvider;
import me.nilushan.timetables_be.service.AuditLogService;
import me.nilushan.timetables_be.service.AuthService;
import org.springframework.context.annotation.Profile;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.Map;

@Service
@Profile("!worker")
@RequiredArgsConstructor
public class AuthServiceImpl implements AuthService {

    private final AuthenticationManager authenticationManager;
    private final JwtTokenProvider tokenProvider;
    private final AppUserRepository userRepository;
    private final PasswordSetupTokenRepository setupTokenRepository;
    private final SchoolRepository schoolRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuditLogService auditLogService;

    @Override
    @Transactional
    public LoginResponse login(LoginRequest request) {
        Authentication authentication = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(request.email(), request.password())
        );

        CustomUserDetails userDetails = (CustomUserDetails) authentication.getPrincipal();
        String token = tokenProvider.generateToken(userDetails);

        userRepository.findById(userDetails.getId()).ifPresent(user -> {
            user.setLastLoginAt(OffsetDateTime.now());
            userRepository.save(user);
        });

        auditLogService.log(userDetails.getSchoolId(), userDetails.getId(), "USER_LOGIN", "app_user",
                userDetails.getId(), Map.of("role", userDetails.getRole().name()));

        UserResponse userResponse = new UserResponse(
                userDetails.getId(),
                userDetails.getSchoolId(),
                userDetails.getEmail(),
                userDetails.getFullName(),
                userDetails.getRole()
        );

        return new LoginResponse(token, "Bearer", 86400, userResponse);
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
}
