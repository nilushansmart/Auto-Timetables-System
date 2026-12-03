package me.nilushan.timetables_be.service;

import java.util.Map;

public interface AuditLogService {
    void log(Long schoolId, Long userId, String action, String entity, Long entityId, Map<String, Object> detail);
    void logCurrent(String action, String entity, Long entityId, Map<String, Object> detail);
}
