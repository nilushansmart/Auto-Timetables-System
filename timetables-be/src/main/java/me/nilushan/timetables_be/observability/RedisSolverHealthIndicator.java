package me.nilushan.timetables_be.observability;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.context.annotation.Profile;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * Verifies Redis queue & pub/sub connectivity for readiness probes.
 */
@Component("solverQueueRedis")
@Profile("!worker")
public class RedisSolverHealthIndicator implements HealthIndicator {

    private final ObjectProvider<StringRedisTemplate> redisProvider;

    public RedisSolverHealthIndicator(ObjectProvider<StringRedisTemplate> redisProvider) {
        this.redisProvider = redisProvider;
    }

    @Override
    public Health health() {
        StringRedisTemplate redis = redisProvider.getIfAvailable();
        if (redis == null || redis.getConnectionFactory() == null) {
            return Health.unknown().withDetail("reason", "StringRedisTemplate not configured").build();
        }
        try (RedisConnection conn = redis.getConnectionFactory().getConnection()) {
            String pong = conn.ping();
            if ("PONG".equalsIgnoreCase(pong)) {
                return Health.up().withDetail("redis", "PONG").build();
            }
            return Health.down().withDetail("redis", String.valueOf(pong)).build();
        } catch (Exception e) {
            return Health.down(e).build();
        }
    }
}
