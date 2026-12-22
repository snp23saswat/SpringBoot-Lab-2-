package edu.sst.homerepairservicehub.dto;

import edu.sst.homerepairservicehub.entity.BookingStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

public record BookingResponse(
        Long id,
        Long repairRequestId,
        String repairRequestTitle,
        Long quoteId,
        Long customerId,
        String customerName,
        Long providerId,
        String providerName,
        String exactAddress,
        BigDecimal agreedPrice,
        LocalDate agreedDate,
        BookingStatus status,
        Instant createdAt,
        Instant updatedAt,
        Instant startedAt,
        Instant completedAt
) {
}
