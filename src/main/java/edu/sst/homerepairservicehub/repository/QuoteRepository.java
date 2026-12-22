package edu.sst.homerepairservicehub.repository;

import edu.sst.homerepairservicehub.entity.Quote;
import edu.sst.homerepairservicehub.entity.QuoteStatus;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface QuoteRepository extends JpaRepository<Quote, Long> {

    boolean existsByRepairRequestIdAndProviderIdAndStatus(
            Long repairRequestId,
            Long providerId,
            QuoteStatus status
    );

    List<Quote> findByRepairRequestIdOrderByCreatedAtDesc(Long repairRequestId);

    List<Quote> findByProviderIdOrderByCreatedAtDesc(Long providerId);

    List<Quote> findByRepairRequestIdAndStatus(Long repairRequestId, QuoteStatus status);
}
