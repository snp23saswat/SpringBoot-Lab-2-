package edu.sst.homerepairservicehub.dto;

import edu.sst.homerepairservicehub.entity.RequestStatus;
import java.time.Instant;
import java.time.LocalDate;

public record RepairRequestResponse(
        Long id,
        Long customerId,
        String customerName,
        String title,
        String description,
        String category,
        String area,
        String exactAddress,
        LocalDate preferredDate,
        String photoUrl,
        RequestStatus status,
        Instant createdAt,
        Instant updatedAt
) {
}
