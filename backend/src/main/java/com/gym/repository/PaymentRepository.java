package com.gym.repository;

import com.gym.entity.Payment;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Repository
public interface PaymentRepository extends JpaRepository<Payment, UUID> {
    List<Payment> findByMemberProfileIdOrderByPaymentDateDesc(UUID memberProfileId);
    boolean existsByPaymentMethodAndTransactionIdIgnoreCase(com.gym.entity.PaymentMethod paymentMethod, String transactionId);
    List<Payment> findAllByOrderByPaymentDateDesc();
    Page<Payment> findAllByOrderByPaymentDateDesc(Pageable pageable);

    @Query(value = "SELECT p FROM Payment p JOIN FETCH p.memberProfile mp JOIN FETCH mp.user u " +
           "WHERE LOWER(p.invoiceNumber) LIKE LOWER(CONCAT('%', :query, '%')) " +
           "OR LOWER(mp.memberCode) LIKE LOWER(CONCAT('%', :query, '%')) " +
           "OR LOWER(u.firstName) LIKE LOWER(CONCAT('%', :query, '%')) " +
           "OR LOWER(u.lastName) LIKE LOWER(CONCAT('%', :query, '%')) " +
           "ORDER BY p.paymentDate DESC",
           countQuery = "SELECT COUNT(p) FROM Payment p JOIN p.memberProfile mp JOIN mp.user u " +
           "WHERE LOWER(p.invoiceNumber) LIKE LOWER(CONCAT('%', :query, '%')) " +
           "OR LOWER(mp.memberCode) LIKE LOWER(CONCAT('%', :query, '%')) " +
           "OR LOWER(u.firstName) LIKE LOWER(CONCAT('%', :query, '%')) " +
           "OR LOWER(u.lastName) LIKE LOWER(CONCAT('%', :query, '%'))")
    Page<Payment> searchPaymentsPaged(@Param("query") String query, Pageable pageable);

    @Query("SELECT SUM(p.amount) FROM Payment p WHERE p.paymentDate >= :since")
    BigDecimal sumRevenueSince(@Param("since") LocalDateTime since);

    @Query("SELECT p.paymentDate, p.amount FROM Payment p WHERE p.paymentDate >= :since ORDER BY p.paymentDate ASC")
    List<Object[]> findAmountsSince(@Param("since") LocalDateTime since);
}
