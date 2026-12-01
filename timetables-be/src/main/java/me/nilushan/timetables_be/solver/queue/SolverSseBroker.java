package me.nilushan.timetables_be.solver.queue;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import me.nilushan.timetables_be.solver.config.SolverProperties;
import me.nilushan.timetables_be.solver.dto.SolveJobEvent;
import org.springframework.context.annotation.Profile;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

@Slf4j
@Component
@Profile("!worker")
@RequiredArgsConstructor
public class SolverSseBroker {

    private final RedisMessageListenerContainer listenerContainer;
    private final ObjectMapper objectMapper;
    private final SolverProperties properties;

    private final Map<Long, JobChannelSubscription> subscriptions = new ConcurrentHashMap<>();

    public SseEmitter subscribe(Long jobId, SolveJobEvent initialSnapshot) {
        long timeoutMs = (properties.getMaxTimeLimitSeconds() + 60L) * 1000L;
        SseEmitter emitter = new SseEmitter(timeoutMs);

        sendEvent(emitter, initialSnapshot);
        if (initialSnapshot.isTerminal()) {
            emitter.complete();
            return emitter;
        }

        JobChannelSubscription sub = subscriptions.computeIfAbsent(jobId, this::createSubscription);
        sub.emitters().add(emitter);

        Runnable cleanup = () -> removeEmitter(jobId, emitter);
        emitter.onCompletion(cleanup);
        emitter.onTimeout(cleanup);
        emitter.onError(ex -> cleanup.run());

        return emitter;
    }

    private JobChannelSubscription createSubscription(Long jobId) {
        CopyOnWriteArrayList<SseEmitter> emitters = new CopyOnWriteArrayList<>();
        ChannelTopic topic = new ChannelTopic(properties.eventChannel(jobId));
        MessageListener listener = (message, pattern) -> {
            String raw = new String(message.getBody(), StandardCharsets.UTF_8);
            try {
                SolveJobEvent event = objectMapper.readValue(raw, SolveJobEvent.class);
                dispatchToEmitters(jobId, event);
            } catch (Exception e) {
                log.warn("Failed to parse SSE event for job {}: {}", jobId, e.getMessage());
            }
        };
        listenerContainer.addMessageListener(listener, topic);
        return new JobChannelSubscription(topic, listener, emitters);
    }

    private void dispatchToEmitters(Long jobId, SolveJobEvent event) {
        JobChannelSubscription sub = subscriptions.get(jobId);
        if (sub == null) {
            return;
        }
        for (SseEmitter emitter : sub.emitters()) {
            boolean sent = sendEvent(emitter, event);
            if (!sent) {
                removeEmitter(jobId, emitter);
            } else if (event.isTerminal()) {
                try {
                    emitter.complete();
                } catch (Exception ignored) {
                }
                removeEmitter(jobId, emitter);
            }
        }
    }

    private boolean sendEvent(SseEmitter emitter, SolveJobEvent event) {
        try {
            emitter.send(SseEmitter.event()
                    .name(event.eventType())
                    .data(event));
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private void removeEmitter(Long jobId, SseEmitter emitter) {
        subscriptions.computeIfPresent(jobId, (id, sub) -> {
            sub.emitters().remove(emitter);
            if (sub.emitters().isEmpty()) {
                listenerContainer.removeMessageListener(sub.listener(), sub.topic());
                return null;
            }
            return sub;
        });
    }

    private record JobChannelSubscription(
            ChannelTopic topic,
            MessageListener listener,
            CopyOnWriteArrayList<SseEmitter> emitters
    ) {}
}
