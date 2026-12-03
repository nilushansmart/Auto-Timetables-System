package me.nilushan.timetables_be.service;

import me.nilushan.timetables_be.dto.auth.LoginRequest;
import me.nilushan.timetables_be.dto.auth.LoginResponse;
import me.nilushan.timetables_be.dto.auth.PasswordSetupValidationResponse;
import me.nilushan.timetables_be.dto.auth.RefreshTokenRequest;
import me.nilushan.timetables_be.dto.auth.SetupPasswordRequest;

public interface AuthService {
    LoginResponse login(LoginRequest request, String clientIp);

    default LoginResponse login(LoginRequest request) {
        return login(request, "unknown");
    }

    LoginResponse refresh(RefreshTokenRequest request);
    void logout(RefreshTokenRequest request);
    PasswordSetupValidationResponse validatePasswordSetupToken(String token);
    void completePasswordSetup(SetupPasswordRequest request);
}
