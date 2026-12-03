package me.nilushan.timetables_be.security;

import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;
import me.nilushan.timetables_be.exception.TooManyRequestsException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Tracks failed login attempts by email and client IP.
 * Uses Redis when connected and falls back transparently to an in-memory sliding window
 * so tests and single-node deployments remain protected even if Redis is unavailable.
 */
@Slf4j
@Service
public class LoginAttemptService {

    private static final String FAIL_EMAIL_PREFIX = "auth:login:fail:email:";
    private static final String LOCK_EMAIL_PREFIX = "auth:login:lock:email:";
    private static final String FAIL_IP_PREFIX = "auth:login:fail:ip:";

    private final ObjectProvider<StringRedisTemplate> redisProvider;
    private final ObjectProvider<MeterRegistry> meterProvider;
    private final int maxEmailAttempts;
    private final int maxIpAttempts;
    private final int lockoutMinutes;
    private final int windowMinutes;

    private final ConcurrentHashMap<String, CounterWindow> memoryCounters = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Instant> memoryLocks = new ConcurrentHashMap<>();

    public LoginAttemptService(
            ObjectProvider<StringRedisTemplate> redisProvider,
            ObjectProvider<MeterRegistry> meterProvider,
            @Value("${app.security.login.max-attempts:5}") int maxEmailAttempts,
            @Value("${app.security.login.ip-max-attempts:25}") int maxIpAttempts,
            @Value("${app.security.login.lockout-minutes:15}") int lockoutMinutes,
            @Value("${app.security.login.window-minutes:15}") int windowMinutes) {
        this.redisProvider = redisProvider;
        this.meterProvider = meterProvider;
        this.maxEmailAttempts = Math.max(1, maxEmailAttempts);
        this.maxIpAttempts = Math.max(5, maxIpAttempts);
        this.lockoutMinutes = Math.max(1, lockoutMinutes);
        this.windowMinutes = Math.max(1, windowMinutes);
    }

    public void checkAllowed(String email, String clientIp) {
        String normalizedEmail = normalizeEmail(email);
        String normalizedIp = normalizeIp(clientIp);

        long emailLockRemaining = getLockRemainingSeconds(normalizedEmail);
        if (emailLockRemaining > 0) {
            incrementMetric("auth.login.blocked", "reason", "account_locked");
            throw new TooManyRequestsException(
                    "Too many failed login attempts. Account temporarily locked for "
                            + Math.max(1, (emailLockRemaining + 59) / 60) + " minute(s).",
                    emailLockRemaining);
        }

        if (getCount(FAIL_IP_PREFIX + normalizedIp) >= maxIpAttempts) {
            incrementMetric("auth.login.blocked", "reason", "ip_rate_limit");
            throw new TooManyRequestsException(
                    "Too many login requests from this network address. Please try again shortly.",
                    windowMinutes * 60L);
        }
    }

    /**
     * Records a failed login attempt and returns true if the account crossed the lockout threshold.
     */
    public boolean recordFailure(String email, String clientIp) {
        String normalizedEmail = normalizeEmail(email);
        String normalizedIp = normalizeIp(clientIp);

        incrementMetric("auth.login.failures", "type", "bad_credentials");
        incrementWindowCounter(FAIL_IP_PREFIX + normalizedIp, Duration.ofMinutes(windowMinutes));
        int attempts = incrementWindowCounter(FAIL_EMAIL_PREFIX + normalizedEmail, Duration.ofMinutes(windowMinutes));

        if (attempts >= maxEmailAttempts) {
            lockAccount(normalizedEmail, Duration.ofMinutes(lockoutMinutes));
            incrementMetric("auth.login.lockouts", "reason", "threshold_reached");
            log.warn("Account {} locked for {} minutes after {} consecutive failed login attempts (ip={})",
                    normalizedEmail, lockoutMinutes, attempts, normalizedIp);
            return true;
        }
        return false;
    }

    public void recordSuccess(String email, String clientIp) {
        String normalizedEmail = normalizeEmail(email);
        String normalizedIp = normalizeIp(clientIp);
        incrementMetric("auth.login.success", "status", "ok");

        clearKey(FAIL_EMAIL_PREFIX + normalizedEmail);
        clearKey(LOCK_EMAIL_PREFIX + normalizedEmail);
        memoryLocks.remove(normalizedEmail);
        memoryCounters.remove(FAIL_EMAIL_PREFIX + normalizedEmail);
        memoryCounters.remove(FAIL_IP_PREFIX + normalizedIp);
    }

    private long getLockRemainingSeconds(String normalizedEmail) {
        StringRedisTemplate redis = redisProvider.getIfAvailable();
        if (redis != null) {
            try {
                Long ttl = redis.getExpire(LOCK_EMAIL_PREFIX + normalizedEmail);
                if (ttl != null && ttl > 0) {
                    return ttl;
                }
            } catch (Exception e) {
                log.debug("Redis lock lookup unavailable, using memory fallback: {}", e.getMessage());
            }
        }
        Instant lockedUntil = memoryLocks.get(normalizedEmail);
        if (lockedUntil != null) {
            long remaining = Duration.between(Instant.now(), lockedUntil).getSeconds();
            if (remaining > 0) {
                return remaining;
            }
            memoryLocks.remove(normalizedEmail);
        }
        return 0L;
    }

    private void lockAccount(String normalizedEmail, Duration ttl) {
        memoryLocks.put(normalizedEmail, Instant.now().plus(ttl));
        StringRedisTemplate redis = redisProvider.getIfAvailable();
        if (redis != null) {
            try {
                redis.opsForValue().set(LOCK_EMAIL_PREFIX + normalizedEmail, "1", ttl);
            } catch (Exception e) {
                log.debug("Redis lock write failed, enforced in memory: {}", e.getMessage());
            }
        }
    }

    private int incrementWindowCounter(String key, Duration window) {
        StringRedisTemplate redis = redisProvider.getIfAvailable();
        if (redis != null) {
            try {
                Long count = redis.opsForValue().increment(key);
                if (count != null && count == 1L) {
                    redis.expire(key, window);
                }
                return count != null ? count.intValue() : 1;
            } catch (Exception e) {
                log.debug("Redis rate counter failed, using memory fallback: {}", e.getMessage());
            }
        }
        Instant now = Instant.now();
        CounterWindow current = memoryCounters.compute(key, (k, existing) -> {
            if (existing == null || existing.expiresAt.isBefore(now)) {
                return new CounterWindow(now.plus(window), new AtomicInteger(1));
            }
            existing.count.incrementAndGet();
            return existing;
        });
        return current.count.get();
    }

    private int getCount(String key) {
        StringRedisTemplate redis = redisProvider.getIfAvailable();
        if (redis != null) {
            try {
                String raw = redis.opsForValue().get(key);
                if (raw != null) {
                    return Integer.parseInt(raw);
                }
            } catch (Exception e) {
                log.debug("Redis counter read failed, using memory fallback: {}", e.getMessage());
            }
        }
        CounterWindow window = memoryCounters.get(key);
        if (window == null || window.expiresAt.isBefore(Instant.now())) {
            memoryCounters.remove(key);
            return 0;
        }
        return window.count.get();
    }

    private void clearKey(String key) {
        StringRedisTemplate redis = redisProvider.getIfAvailable();
        if (redis != null) {
            try {
                redis.delete(key);
            } catch (Exception ignored) {
            }
        }
    }

    private void incrementMetric(String name, String tagKey, String tagVal) {
        MeterRegistry registry = meterProvider.getIfAvailable();
        if (registry != null) {
            registry.counter(name, tagKey, tagVal).increment();
        }
    }

    private static String normalizeEmail(String email) {
        return email == null ? "unknown" : email.trim().toLowerCase(Locale.ROOT);
    }

    private static String normalizeIp(String clientIp) {
        return (clientIp == null || clientIp.isBlank()) ? "unknown" : clientIp.trim();
    }

    private record CounterWindow(Instant expiresAt, AtomicInteger count) {}
}
