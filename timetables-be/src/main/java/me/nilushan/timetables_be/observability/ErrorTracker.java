package me.nilushan.timetables_be.observability;

import java.util.Map;

/**
 * Pluggable error tracking hook (Sentry, Datadog, custom webhook, or structured logging).
 */
public interface ErrorTracker {
    void captureException(String component, Throwable throwable, Map<String, Object> context);
}
