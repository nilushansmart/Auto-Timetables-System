package me.nilushan.timetables_be.observability;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;
import me.nilushan.timetables_be.security.TenantContext;
import org.slf4j.MDC;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

@Slf4j
@Service
public class LoggingWebhookErrorTracker implements ErrorTracker {

    private final ObjectProvider<MeterRegistry> meterProvider;
    private final ObjectMapper objectMapper;
    private final String webhookUrl;
    private final HttpClient httpClient;

    public LoggingWebhookErrorTracker(
            ObjectProvider<MeterRegistry> meterProvider,
            ObjectMapper objectMapper,
            @Value("${app.observability.error-webhook-url:}") String webhookUrl) {
        this.meterProvider = meterProvider;
        this.objectMapper = objectMapper;
        this.webhookUrl = webhookUrl == null ? "" : webhookUrl.trim();
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(3))
                .build();
    }

    @Override
    public void captureException(String component, Throwable throwable, Map<String, Object> context) {
        MeterRegistry registry = meterProvider.getIfAvailable();
        if (registry != null) {
            registry.counter(
                    "app.errors.captured",
                    "component", component == null ? "unknown" : component,
                    "exception", throwable == null ? "none" : throwable.getClass().getSimpleName()
            ).increment();
        }

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("timestamp", OffsetDateTime.now().toString());
        payload.put("component", component);
        payload.put("requestId", MDC.get("requestId"));
        payload.put("schoolId", TenantContext.getSchoolId());
        payload.put("exceptionType", throwable != null ? throwable.getClass().getName() : "Unknown");
        payload.put("message", throwable != null ? throwable.getMessage() : "No message");
        if (context != null && !context.isEmpty()) {
            payload.put("context", context);
        }

        log.error("[ERROR_TRACKER] component={} requestId={} schoolId={} exception={}",
                component, MDC.get("requestId"), TenantContext.getSchoolId(),
                throwable != null ? throwable.getMessage() : "unknown", throwable);

        if (!webhookUrl.isEmpty()) {
            CompletableFuture.runAsync(() -> dispatchWebhook(payload));
        }
    }

    private void dispatchWebhook(Map<String, Object> payload) {
        try {
            String json = objectMapper.writeValueAsString(payload);
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(webhookUrl))
                    .timeout(Duration.ofSeconds(3))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json))
                    .build();
            httpClient.send(req, HttpResponse.BodyHandlers.discarding());
        } catch (Exception e) {
            log.warn("Error tracker webhook delivery failed: {}", e.getMessage());
        }
    }
}
