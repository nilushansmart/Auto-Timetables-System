package me.nilushan.timetables_be.service.notification;

public interface NotificationChannel {
    String channelName();
    void send(NotificationMessage message);
}
