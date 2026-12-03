package me.nilushan.timetables_be.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import me.nilushan.timetables_be.dto.auth.LoginRequest;
import me.nilushan.timetables_be.dto.auth.LoginResponse;
import me.nilushan.timetables_be.dto.auth.PasswordSetupValidationResponse;
import me.nilushan.timetables_be.dto.auth.RefreshTokenRequest;
import me.nilushan.timetables_be.dto.auth.SetupPasswordRequest;
import me.nilushan.timetables_be.service.AuthService;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@Profile("!worker")
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
@Tag(name = "Authentication", description = "Endpoints for user login, JWT refresh, logout, and one-time password setup")
public class AuthController {

    private final AuthService authService;

    @PostMapping("/login")
    @Operation(summary = "User Login", description = "Authenticate with email and password to receive short-lived JWT and refresh token")
    public ResponseEntity<LoginResponse> login(
            @Valid @RequestBody LoginRequest request,
            HttpServletRequest httpRequest) {
        return ResponseEntity.ok(authService.login(request, extractClientIp(httpRequest)));
    }

    @PostMapping("/refresh")
    @Operation(summary = "Refresh Access Token", description = "Exchange a valid refresh token for a rotated refresh token and new access JWT")
    public ResponseEntity<LoginResponse> refresh(@Valid @RequestBody RefreshTokenRequest request) {
        return ResponseEntity.ok(authService.refresh(request));
    }

    @PostMapping("/logout")
    @Operation(summary = "Logout", description = "Revoke the supplied refresh token")
    public ResponseEntity<Map<String, String>> logout(@RequestBody(required = false) RefreshTokenRequest request) {
        authService.logout(request);
        return ResponseEntity.ok(Map.of("message", "Logged out"));
    }

    @GetMapping("/setup-password/validate")
    @Operation(summary = "Validate one-time password setup token")
    public ResponseEntity<PasswordSetupValidationResponse> validateSetupToken(@RequestParam String token) {
        return ResponseEntity.ok(authService.validatePasswordSetupToken(token));
    }

    @PostMapping("/setup-password")
    @Operation(summary = "Complete first-time password setup using a one-time onboarding token")
    public ResponseEntity<Map<String, String>> setupPassword(@Valid @RequestBody SetupPasswordRequest request) {
        authService.completePasswordSetup(request);
        return ResponseEntity.ok(Map.of("message", "Password set successfully. You can now log in."));
    }

    private static String extractClientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}
