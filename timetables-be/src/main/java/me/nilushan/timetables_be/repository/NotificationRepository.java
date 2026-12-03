package me.nilushan.timetables_be.repository;

import me.nilushan.timetables_be.model.entity.Notification;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface NotificationRepository extends JpaRepository<Notification, Long> {

    Page<Notification> findBySchoolIdAndRecipientUserIdOrderByCreatedAtDesc(
            Long schoolId, Long recipientUserId, Pageable pageable);

    Page<Notification> findBySchoolIdAndRecipientUserIdAndIsReadFalseOrderByCreatedAtDesc(
            Long schoolId, Long recipientUserId, Pageable pageable);

    Page<Notification> findBySchoolIdAndRecipientTeacherIdOrderByCreatedAtDesc(
            Long schoolId, Long recipientTeacherId, Pageable pageable);

    Page<Notification> findBySchoolIdAndRecipientTeacherIdAndIsReadFalseOrderByCreatedAtDesc(
            Long schoolId, Long recipientTeacherId, Pageable pageable);

    long countBySchoolIdAndRecipientUserIdAndIsReadFalse(Long schoolId, Long recipientUserId);

    long countBySchoolIdAndRecipientTeacherIdAndIsReadFalse(Long schoolId, Long recipientTeacherId);

    List<Notification> findBySchoolIdAndRecipientUserIdAndIsReadFalse(Long schoolId, Long recipientUserId);

    List<Notification> findBySchoolIdAndRecipientTeacherIdAndIsReadFalse(Long schoolId, Long recipientTeacherId);

    Optional<Notification> findBySchoolIdAndId(Long schoolId, Long id);
}
