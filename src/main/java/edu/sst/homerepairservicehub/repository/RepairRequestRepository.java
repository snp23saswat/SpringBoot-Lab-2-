package edu.sst.homerepairservicehub.repository;

import edu.sst.homerepairservicehub.entity.RepairRequest;
import edu.sst.homerepairservicehub.entity.RequestStatus;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RepairRequestRepository extends JpaRepository<RepairRequest, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM RepairRequest r WHERE r.id = :id")
    Optional<RepairRequest> findByIdForUpdate(@Param("id") Long id);

    @Query("""
            SELECT r FROM RepairRequest r
            WHERE r.status = :status
              AND (:category IS NULL OR LOWER(r.category) = LOWER(:category))
              AND (:area IS NULL OR LOWER(r.area) = LOWER(:area))
            ORDER BY r.createdAt DESC
            """)
    List<RepairRequest> findByStatusAndFilters(
            @Param("status") RequestStatus status,
            @Param("category") String category,
            @Param("area") String area
    );

    List<RepairRequest> findByCustomerIdOrderByCreatedAtDesc(Long customerId);
}
