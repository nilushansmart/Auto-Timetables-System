package me.nilushan.timetables_be.service;

import me.nilushan.timetables_be.dto.substitution.NotificationResponse;
import me.nilushan.timetables_be.model.entity.Teacher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface NotificationService {
    void notifyTeacher(Long schoolId, Teacher teacher, String type, String title, String message,
                       String referenceEntity, Long referenceId);
    Page<NotificationResponse> getMyNotifications(boolean unreadOnly, Pageable pageable);
    long getMyUnreadCount();
    NotificationResponse markAsRead(Long notificationId);
    int markAllAsRead();
}
