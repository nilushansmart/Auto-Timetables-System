package me.nilushan.timetables_be.service.notification;

import lombok.RequiredArgsConstructor;
import me.nilushan.timetables_be.model.entity.Notification;
import me.nilushan.timetables_be.repository.NotificationRepository;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class InAppNotificationChannel implements NotificationChannel {

    private final NotificationRepository notificationRepository;

    @Override
    public String channelName() {
        return "IN_APP";
    }

    @Override
    public void send(NotificationMessage message) {
        Notification notification = Notification.builder()
                .schoolId(message.schoolId())
                .recipientUserId(message.recipientUserId())
                .recipientTeacherId(message.recipientTeacherId())
                .type(message.type())
                .channel(channelName())
                .title(message.title())
                .message(message.body())
                .referenceEntity(message.referenceEntity())
                .referenceId(message.referenceId())
                .isRead(false)
                .build();
        notificationRepository.save(notification);
    }
}
