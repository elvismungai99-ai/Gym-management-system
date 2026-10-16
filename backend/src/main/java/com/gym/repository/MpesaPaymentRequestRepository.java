package com.gym.repository;

import com.gym.entity.MpesaPaymentRequest;
import com.gym.entity.MpesaPaymentStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface MpesaPaymentRequestRepository extends JpaRepository<MpesaPaymentRequest, UUID> {

    Optional<MpesaPaymentRequest> findByCheckoutRequestId(String checkoutRequestId);

    /** Row lock so a callback, a status poll and the reconciler can never fulfil twice. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM MpesaPaymentRequest r WHERE r.id = :id")
    Optional<MpesaPaymentRequest> findByIdForUpdate(@Param("id") UUID id);

    boolean existsByMemberProfileIdAndStatusAndCreatedAtAfter(UUID memberProfileId, MpesaPaymentStatus status, LocalDateTime after);

    boolean existsByMpesaReceiptIgnoreCase(String mpesaReceipt);

    List<MpesaPaymentRequest> findByStatusAndCreatedAtBefore(MpesaPaymentStatus status, LocalDateTime before);

    Page<MpesaPaymentRequest> findAllByOrderByCreatedAtDesc(Pageable pageable);
}
