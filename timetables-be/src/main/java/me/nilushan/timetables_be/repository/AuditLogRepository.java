package me.nilushan.timetables_be.repository;

import me.nilushan.timetables_be.model.entity.AuditLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface AuditLogRepository extends JpaRepository<AuditLog, Long> {
    Page<AuditLog> findBySchoolIdOrderByCreatedAtDesc(Long schoolId, Pageable pageable);
    List<AuditLog> findBySchoolIdOrderByCreatedAtDesc(Long schoolId);
    Page<AuditLog> findAllByOrderByCreatedAtDesc(Pageable pageable);
}
