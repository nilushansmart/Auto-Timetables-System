package me.nilushan.timetables_be.service.notification;

public record NotificationMessage(
        Long schoolId,
        Long recipientTeacherId,
        Long recipientUserId,
        String recipientEmail,
        String recipientPhone,
        String type,
        String title,
        String body,
        String referenceEntity,
        Long referenceId
) {}
