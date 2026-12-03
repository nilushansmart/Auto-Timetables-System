package me.nilushan.timetables_be.service.notification;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Stub implementation of {@link NotificationChannel} for SMS delivery.
 * Logs intended dispatches; replace with SMS gateway integration when enabled.
 */
@Slf4j
@Component
public class SmsNotificationChannelStub implements NotificationChannel {

    @Override
    public String channelName() {
        return "SMS";
    }

    @Override
    public void send(NotificationMessage message) {
        if (message.recipientPhone() == null || message.recipientPhone().isBlank()) {
            return;
        }
        log.debug("[SMS-STUB] schoolId={} to={} body='{}'",
                message.schoolId(), message.recipientPhone(), message.body());
    }
}
