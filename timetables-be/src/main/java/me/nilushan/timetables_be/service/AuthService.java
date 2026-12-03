package me.nilushan.timetables_be.service;

import me.nilushan.timetables_be.dto.auth.LoginRequest;
import me.nilushan.timetables_be.dto.auth.LoginResponse;
import me.nilushan.timetables_be.dto.auth.PasswordSetupValidationResponse;
import me.nilushan.timetables_be.dto.auth.SetupPasswordRequest;

public interface AuthService {
    LoginResponse login(LoginRequest request);
    PasswordSetupValidationResponse validatePasswordSetupToken(String token);
    void completePasswordSetup(SetupPasswordRequest request);
}
