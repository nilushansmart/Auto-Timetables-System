package me.nilushan.timetables_be.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import me.nilushan.timetables_be.model.entity.AuditLog;
import me.nilushan.timetables_be.repository.AuditLogRepository;
import me.nilushan.timetables_be.security.CustomUserDetails;
import me.nilushan.timetables_be.security.TenantContext;
import me.nilushan.timetables_be.service.AuditLogService;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuditLogServiceImpl implements AuditLogService {

    private final AuditLogRepository auditLogRepository;
    private final ObjectMapper objectMapper;

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void log(Long schoolId, Long userId, String action, String entity, Long entityId, Map<String, Object> detail) {
        try {
            Long prevSchool = TenantContext.getSchoolId();
            boolean prevPlatform = TenantContext.isPlatformAdmin();
            if (schoolId == null && !prevPlatform) {
                TenantContext.setPlatformAdmin(true);
            } else if (schoolId != null && prevSchool == null && !prevPlatform) {
                TenantContext.setSchoolId(schoolId);
            }
            try {
                String jsonDetail = detail != null ? objectMapper.writeValueAsString(detail) : null;
                auditLogRepository.save(AuditLog.builder()
                        .schoolId(schoolId)
                        .userId(userId)
                        .action(action)
                        .entity(entity)
                        .entityId(entityId)
                        .detail(jsonDetail)
                        .build());
            } finally {
                if (prevSchool != null) {
                    TenantContext.setSchoolId(prevSchool);
                } else {
                    TenantContext.setSchoolId(null);
                }
                TenantContext.setPlatformAdmin(prevPlatform);
            }
        } catch (Exception ex) {
            log.warn("Failed to persist audit log action={} entity={}: {}", action, entity, ex.getMessage());
        }
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void logCurrent(String action, String entity, Long entityId, Map<String, Object> detail) {
        Long schoolId = TenantContext.getSchoolId();
        Long userId = null;
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof CustomUserDetails cud) {
            userId = cud.getId();
            if (schoolId == null) {
                schoolId = cud.getSchoolId();
            }
        }
        log(schoolId, userId, action, entity, entityId, detail);
    }
}
