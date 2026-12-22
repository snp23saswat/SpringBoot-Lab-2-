package edu.sst.homerepairservicehub.service;

import edu.sst.homerepairservicehub.dto.NotificationResponse;
import edu.sst.homerepairservicehub.entity.Notification;
import edu.sst.homerepairservicehub.entity.NotificationType;
import edu.sst.homerepairservicehub.entity.User;
import edu.sst.homerepairservicehub.exception.ForbiddenException;
import edu.sst.homerepairservicehub.exception.NotFoundException;
import edu.sst.homerepairservicehub.repository.NotificationRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NotificationService {

    private final NotificationRepository notificationRepository;

    public NotificationService(NotificationRepository notificationRepository) {
        this.notificationRepository = notificationRepository;
    }

    @Transactional
    public void notify(User recipient, NotificationType type, String message, Long referenceId) {
        notificationRepository.save(new Notification(recipient, type, message, referenceId));
    }

    @Transactional(readOnly = true)
    public List<NotificationResponse> findMyNotifications(Long userId) {
        return notificationRepository.findByRecipientIdOrderByCreatedAtDesc(userId).stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional
    public NotificationResponse markAsRead(Long notificationId, Long userId) {
        Notification notification = notificationRepository.findById(notificationId)
                .orElseThrow(() -> new NotFoundException("Notification not found: " + notificationId));
        if (!notification.getRecipient().getId().equals(userId)) {
            throw new ForbiddenException("You can only mark your own notifications as read");
        }
        notification.setRead(true);
        return toResponse(notificationRepository.save(notification));
    }

    private NotificationResponse toResponse(Notification notification) {
        return new NotificationResponse(
                notification.getId(),
                notification.getType(),
                notification.getMessage(),
                notification.getReferenceId(),
                notification.isRead(),
                notification.getCreatedAt()
        );
    }
}
