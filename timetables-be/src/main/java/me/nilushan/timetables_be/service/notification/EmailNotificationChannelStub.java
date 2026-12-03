package me.nilushan.timetables_be.service.notification;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Stub implementation of {@link NotificationChannel} for Email delivery.
 * Logs intended dispatches; replace with JavaMail/SMTP integration when enabled.
 */
@Slf4j
@Component
public class EmailNotificationChannelStub implements NotificationChannel {

    @Override
    public String channelName() {
        return "EMAIL";
    }

    @Override
    public void send(NotificationMessage message) {
        if (message.recipientEmail() == null || message.recipientEmail().isBlank()) {
            return;
        }
        log.debug("[EMAIL-STUB] schoolId={} to={} title='{}'",
                message.schoolId(), message.recipientEmail(), message.title());
    }
}
