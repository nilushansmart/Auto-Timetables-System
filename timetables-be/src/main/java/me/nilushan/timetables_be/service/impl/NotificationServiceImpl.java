package me.nilushan.timetables_be.service.impl;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import me.nilushan.timetables_be.dto.substitution.NotificationResponse;
import me.nilushan.timetables_be.exception.ResourceNotFoundException;
import me.nilushan.timetables_be.exception.UnauthorizedException;
import me.nilushan.timetables_be.model.entity.AppUser;
import me.nilushan.timetables_be.model.entity.Notification;
import me.nilushan.timetables_be.model.entity.Teacher;
import me.nilushan.timetables_be.repository.AppUserRepository;
import me.nilushan.timetables_be.repository.NotificationRepository;
import me.nilushan.timetables_be.repository.TeacherRepository;
import me.nilushan.timetables_be.security.CustomUserDetails;
import me.nilushan.timetables_be.security.TenantContext;
import me.nilushan.timetables_be.service.NotificationService;
import me.nilushan.timetables_be.service.notification.NotificationChannel;
import me.nilushan.timetables_be.service.notification.NotificationMessage;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Objects;

@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationServiceImpl implements NotificationService {

    private final List<NotificationChannel> channels;
    private final NotificationRepository notificationRepository;
    private final AppUserRepository appUserRepository;
    private final TeacherRepository teacherRepository;

    @Override
    @Transactional
    public void notifyTeacher(Long schoolId, Teacher teacher, String type, String title, String message,
                              String referenceEntity, Long referenceId) {
        if (teacher == null) {
            return;
        }
        Long userId = appUserRepository.findFirstBySchoolIdAndTeacherIdAndActiveTrue(schoolId, teacher.getId())
                .map(AppUser::getId)
                .orElse(null);

        NotificationMessage payload = new NotificationMessage(
                schoolId,
                teacher.getId(),
                userId,
                teacher.getEmail(),
                teacher.getPhone(),
                type,
                title,
                message,
                referenceEntity,
                referenceId
        );

        for (NotificationChannel channel : channels) {
            try {
                channel.send(payload);
            } catch (Exception ex) {
                log.warn("Notification channel {} failed for teacherId={}: {}",
                        channel.channelName(), teacher.getId(), ex.getMessage());
            }
        }
    }

    @Override
    @Transactional(readOnly = true)
    public Page<NotificationResponse> getMyNotifications(boolean unreadOnly, Pageable pageable) {
        RecipientIdentity identity = resolveCurrentRecipient();
        Page<Notification> page;
        if (identity.teacherId() != null) {
            page = unreadOnly
                    ? notificationRepository.findBySchoolIdAndRecipientTeacherIdAndIsReadFalseOrderByCreatedAtDesc(
                            identity.schoolId(), identity.teacherId(), pageable)
                    : notificationRepository.findBySchoolIdAndRecipientTeacherIdOrderByCreatedAtDesc(
                            identity.schoolId(), identity.teacherId(), pageable);
        } else {
            page = unreadOnly
                    ? notificationRepository.findBySchoolIdAndRecipientUserIdAndIsReadFalseOrderByCreatedAtDesc(
                            identity.schoolId(), identity.userId(), pageable)
                    : notificationRepository.findBySchoolIdAndRecipientUserIdOrderByCreatedAtDesc(
                            identity.schoolId(), identity.userId(), pageable);
        }
        return page.map(this::toResponse);
    }

    @Override
    @Transactional(readOnly = true)
    public long getMyUnreadCount() {
        RecipientIdentity identity = resolveCurrentRecipient();
        if (identity.teacherId() != null) {
            return notificationRepository.countBySchoolIdAndRecipientTeacherIdAndIsReadFalse(
                    identity.schoolId(), identity.teacherId());
        }
        return notificationRepository.countBySchoolIdAndRecipientUserIdAndIsReadFalse(
                identity.schoolId(), identity.userId());
    }

    @Override
    @Transactional
    public NotificationResponse markAsRead(Long notificationId) {
        RecipientIdentity identity = resolveCurrentRecipient();
        Notification notification = notificationRepository.findBySchoolIdAndId(identity.schoolId(), notificationId)
                .orElseThrow(() -> new ResourceNotFoundException("Notification", notificationId));

        boolean belongsToUser = Objects.equals(notification.getRecipientUserId(), identity.userId())
                || (identity.teacherId() != null && Objects.equals(notification.getRecipientTeacherId(), identity.teacherId()));
        if (!belongsToUser) {
            throw new ResourceNotFoundException("Notification", notificationId);
        }

        if (!Boolean.TRUE.equals(notification.getIsRead())) {
            notification.setIsRead(true);
            notification.setReadAt(OffsetDateTime.now());
            notification = notificationRepository.save(notification);
        }
        return toResponse(notification);
    }

    @Override
    @Transactional
    public int markAllAsRead() {
        RecipientIdentity identity = resolveCurrentRecipient();
        List<Notification> unread = identity.teacherId() != null
                ? notificationRepository.findBySchoolIdAndRecipientTeacherIdAndIsReadFalse(
                        identity.schoolId(), identity.teacherId())
                : notificationRepository.findBySchoolIdAndRecipientUserIdAndIsReadFalse(
                        identity.schoolId(), identity.userId());

        if (unread.isEmpty()) {
            return 0;
        }
        OffsetDateTime now = OffsetDateTime.now();
        for (Notification n : unread) {
            n.setIsRead(true);
            n.setReadAt(now);
        }
        notificationRepository.saveAll(unread);
        return unread.size();
    }

    private RecipientIdentity resolveCurrentRecipient() {
        Long schoolId = TenantContext.getSchoolId();
        if (schoolId == null) {
            throw new UnauthorizedException("Tenant context required");
        }
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof CustomUserDetails details)) {
            throw new UnauthorizedException("Authenticated user required");
        }

        AppUser user = appUserRepository.findById(details.getId())
                .orElseThrow(() -> new UnauthorizedException("User account not found"));

        Long teacherId = user.getTeacherId();
        if (teacherId == null && user.getEmail() != null) {
            teacherId = teacherRepository.findBySchoolIdAndEmailIgnoreCase(schoolId, user.getEmail())
                    .map(Teacher::getId)
                    .orElse(null);
        }
        return new RecipientIdentity(schoolId, user.getId(), teacherId);
    }

    private NotificationResponse toResponse(Notification n) {
        return new NotificationResponse(
                n.getId(),
                n.getSchoolId(),
                n.getRecipientUserId(),
                n.getRecipientTeacherId(),
                n.getType(),
                n.getChannel(),
                n.getTitle(),
                n.getMessage(),
                n.getReferenceEntity(),
                n.getReferenceId(),
                n.getIsRead(),
                n.getReadAt(),
                n.getCreatedAt()
        );
    }

    private record RecipientIdentity(Long schoolId, Long userId, Long teacherId) {}
}
