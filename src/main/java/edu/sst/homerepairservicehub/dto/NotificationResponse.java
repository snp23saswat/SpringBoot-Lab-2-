package edu.sst.homerepairservicehub.dto;

import edu.sst.homerepairservicehub.entity.NotificationType;
import java.time.Instant;

public record NotificationResponse(
        Long id,
        NotificationType type,
        String message,
        Long referenceId,
        boolean read,
        Instant createdAt
) {
}
