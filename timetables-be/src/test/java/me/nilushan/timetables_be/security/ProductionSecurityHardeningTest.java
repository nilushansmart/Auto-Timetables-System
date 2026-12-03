package me.nilushan.timetables_be.security;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import me.nilushan.timetables_be.dto.auth.LoginResponse;
import me.nilushan.timetables_be.dto.auth.RefreshTokenRequest;
import me.nilushan.timetables_be.exception.TooManyRequestsException;
import me.nilushan.timetables_be.exception.UnauthorizedException;
import me.nilushan.timetables_be.model.entity.AppUser;
import me.nilushan.timetables_be.model.entity.RefreshToken;
import me.nilushan.timetables_be.model.enums.UserRole;
import me.nilushan.timetables_be.repository.AppUserRepository;
import me.nilushan.timetables_be.repository.PasswordSetupTokenRepository;
import me.nilushan.timetables_be.repository.RefreshTokenRepository;
import me.nilushan.timetables_be.repository.SchoolRepository;
import me.nilushan.timetables_be.service.AuditLogService;
import me.nilushan.timetables_be.service.impl.AuthServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.OffsetDateTime;
import java.util.HexFormat;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ProductionSecurityHardeningTest {

    @Mock
    private AuthenticationManager authenticationManager;
    @Mock
    private AppUserRepository userRepository;
    @Mock
    private PasswordSetupTokenRepository setupTokenRepository;
    @Mock
    private RefreshTokenRepository refreshTokenRepository;
    @Mock
    private SchoolRepository schoolRepository;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private AuditLogService auditLogService;

    @SuppressWarnings("unchecked")
    private LoginAttemptService createMemoryLoginAttemptService() {
        ObjectProvider<StringRedisTemplate> emptyRedis = mock(ObjectProvider.class);
        ObjectProvider<io.micrometer.core.instrument.MeterRegistry> meter = mock(ObjectProvider.class);
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        lenient().when(meter.getIfAvailable()).thenReturn(registry);
        return new LoginAttemptService(emptyRedis, meter, 3, 10, 15, 15);
    }

    @Test
    void strongPasswordPolicy_enforcesComplexityAndNoWhitespace() {
        assertThat(StrongPasswordValidator.isStrong("weak")).isFalse();
        assertThat(StrongPasswordValidator.isStrong("alllowercase1!")).isFalse();
        assertThat(StrongPasswordValidator.isStrong("ALLUPPERCASE1!")).isFalse();
        assertThat(StrongPasswordValidator.isStrong("NoDigitsHere!")).isFalse();
        assertThat(StrongPasswordValidator.isStrong("NoSpecial123")).isFalse();
        assertThat(StrongPasswordValidator.isStrong("Has Space123!")).isFalse();
        assertThat(StrongPasswordValidator.isStrong("StrongPass#2026")).isTrue();
    }

    @Test
    void loginAttemptService_locksAfterThresholdAndClearsOnSuccess() {
        LoginAttemptService limiter = createMemoryLoginAttemptService();

        assertThat(limiter.recordFailure("coord@school.lk", "10.0.0.1")).isFalse();
        assertThat(limiter.recordFailure("coord@school.lk", "10.0.0.1")).isFalse();
        assertThat(limiter.recordFailure("coord@school.lk", "10.0.0.1")).isTrue();

        assertThatThrownBy(() -> limiter.checkAllowed("coord@school.lk", "10.0.0.1"))
                .isInstanceOf(TooManyRequestsException.class);

        limiter.recordSuccess("coord@school.lk", "10.0.0.1");
        limiter.checkAllowed("coord@school.lk", "10.0.0.1");
    }

    @Test
    void refreshToken_rotatesTokenAndRevokesAllOnReplayAttack() throws Exception {
        JwtTokenProvider provider = new JwtTokenProvider(
                "404E635266556A586E3272357538782F413F4428472B4B6250645367566B5970",
                900_000L,
                604_800_000L
        );
        AuthServiceImpl authService = new AuthServiceImpl(
                authenticationManager,
                provider,
                createMemoryLoginAttemptService(),
                userRepository,
                setupTokenRepository,
                refreshTokenRepository,
                schoolRepository,
                passwordEncoder,
                auditLogService
        );

        String rawToken = "initial-raw-refresh-token";
        String hash = HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256").digest(rawToken.getBytes(StandardCharsets.UTF_8))
        );

        RefreshToken stored = RefreshToken.builder()
                .id(12L)
                .userId(42L)
                .schoolId(3L)
                .tokenHash(hash)
                .expiresAt(OffsetDateTime.now().plusDays(5))
                .build();

        AppUser user = AppUser.builder()
                .id(42L)
                .schoolId(3L)
                .email("admin@school.lk")
                .passwordHash("hash")
                .fullName("School Admin")
                .role(UserRole.SCHOOL_ADMIN)
                .active(true)
                .build();

        when(refreshTokenRepository.findByTokenHash(hash)).thenReturn(Optional.of(stored));
        when(userRepository.findById(42L)).thenReturn(Optional.of(user));
        when(refreshTokenRepository.save(any(RefreshToken.class))).thenAnswer(inv -> inv.getArgument(0));

        LoginResponse rotated = authService.refresh(new RefreshTokenRequest(rawToken));
        assertThat(rotated.token()).isNotBlank();
        assertThat(rotated.refreshToken()).isNotBlank().isNotEqualTo(rawToken);
        assertThat(rotated.expiresIn()).isEqualTo(900L);
        assertThat(stored.getRevokedAt()).isNotNull();

        // Replaying the now-revoked token must trigger full-session revocation
        assertThatThrownBy(() -> authService.refresh(new RefreshTokenRequest(rawToken)))
                .isInstanceOf(UnauthorizedException.class);
        verify(refreshTokenRepository).revokeAllActiveForUser(eq(42L), any(OffsetDateTime.class));
    }
}
