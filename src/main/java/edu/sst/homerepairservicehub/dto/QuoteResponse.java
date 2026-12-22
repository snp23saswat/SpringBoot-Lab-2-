package edu.sst.homerepairservicehub.dto;

import edu.sst.homerepairservicehub.entity.QuoteStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

public record QuoteResponse(
        Long id,
        Long repairRequestId,
        Long providerId,
        String providerName,
        BigDecimal price,
        LocalDate proposedDate,
        String notes,
        QuoteStatus status,
        Instant createdAt,
        Instant updatedAt
) {
}
