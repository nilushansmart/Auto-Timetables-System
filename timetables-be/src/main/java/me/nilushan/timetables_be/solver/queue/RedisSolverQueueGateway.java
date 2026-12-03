package me.nilushan.timetables_be.solver.queue;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import me.nilushan.timetables_be.solver.config.SolverProperties;
import me.nilushan.timetables_be.solver.dto.SolveJobEvent;
import me.nilushan.timetables_be.solver.dto.SolveJobMessage;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

@Slf4j
@Component
@RequiredArgsConstructor
public class RedisSolverQueueGateway implements SolverQueueGateway {

    private final String instanceId = UUID.randomUUID().toString();
    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final SolverProperties properties;

    @Override
    public void enqueue(SolveJobMessage message) {
        try {
            String payload = objectMapper.writeValueAsString(message);
            redisTemplate.opsForList().rightPush(properties.getQueueKey(), payload);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize solve job queue message", e);
        }
    }

    @Override
    public Optional<SolveJobMessage> popBlocking(Duration timeout) {
        String raw = redisTemplate.opsForList().leftPop(properties.getQueueKey(), timeout);
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        try {
            return Optional.of(objectMapper.readValue(raw, SolveJobMessage.class));
        } catch (JsonProcessingException e) {
            log.error("Discarding malformed queue message '{}': {}", raw, e.getMessage());
            return Optional.empty();
        }
    }

    @Override
    public void markCancelled(Long jobId) {
        redisTemplate.opsForValue().set(properties.cancelKey(jobId), "true", Duration.ofHours(1));
        redisTemplate.convertAndSend(properties.getCancelChannel(), String.valueOf(jobId));
    }

    @Override
    public boolean isCancelled(Long jobId) {
        return Boolean.TRUE.equals(redisTemplate.hasKey(properties.cancelKey(jobId)));
    }

    @Override
    public void clearCancelFlag(Long jobId) {
        redisTemplate.delete(properties.cancelKey(jobId));
    }

    @Override
    public void markAlive(Long jobId) {
        redisTemplate.opsForValue().set(
                properties.aliveKey(jobId),
                "1",
                Duration.ofSeconds(properties.getHeartbeatTtlSeconds())
        );
    }

    @Override
    public boolean isAlive(Long jobId) {
        return Boolean.TRUE.equals(redisTemplate.hasKey(properties.aliveKey(jobId)));
    }

    @Override
    public void clearAlive(Long jobId) {
        redisTemplate.delete(properties.aliveKey(jobId));
    }

    @Override
    public void publishEvent(SolveJobEvent event) {
        try {
            String json = objectMapper.writeValueAsString(event);
            redisTemplate.convertAndSend(properties.eventChannel(event.jobId()), json);
        } catch (JsonProcessingException e) {
            log.warn("Failed to publish solve job event for job {}: {}", event.jobId(), e.getMessage());
        }
    }

    @Override
    public boolean tryClaimJob(Long jobId) {
        String key = "solver:job:claim:" + jobId;
        Boolean acquired = redisTemplate.opsForValue().setIfAbsent(key, instanceId, Duration.ofMinutes(15));
        return Boolean.TRUE.equals(acquired);
    }

    @Override
    public void releaseJobClaim(Long jobId) {
        String key = "solver:job:claim:" + jobId;
        String owner = redisTemplate.opsForValue().get(key);
        if (instanceId.equals(owner)) {
            redisTemplate.delete(key);
        }
    }
}
