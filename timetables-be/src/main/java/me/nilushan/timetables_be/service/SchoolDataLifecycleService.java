package me.nilushan.timetables_be.service;

import me.nilushan.timetables_be.dto.platform.AuditLogResponse;
import me.nilushan.timetables_be.dto.platform.PlatformSchoolResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface SchoolDataLifecycleService {
    byte[] exportSchoolDataZip(Long schoolId, String format);
    PlatformSchoolResponse softDeleteSchool(Long schoolId, String reason);
    PlatformSchoolResponse restoreSchool(Long schoolId);
    int purgeExpiredSchools();
    Page<AuditLogResponse> listSchoolAuditLogs(Long schoolId, Pageable pageable);
    default Page<AuditLogResponse> listPlatformAuditLogs(Pageable pageable) {
        return listPlatformAuditLogs(null, pageable);
    }
    Page<AuditLogResponse> listPlatformAuditLogs(Long schoolId, Pageable pageable);
}
