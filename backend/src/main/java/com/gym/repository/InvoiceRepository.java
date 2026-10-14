package com.gym.repository;

import com.gym.entity.Invoice;
import com.gym.entity.InvoiceStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface InvoiceRepository extends JpaRepository<Invoice, UUID> {
    Optional<Invoice> findByInvoiceNumber(String invoiceNumber);

    List<Invoice> findByMemberProfileIdOrderByIssueDateDesc(UUID memberProfileId);

    Page<Invoice> findByMemberProfileIdOrderByIssueDateDesc(UUID memberProfileId, Pageable pageable);

    Page<Invoice> findAllByOrderByIssueDateDesc(Pageable pageable);

    List<Invoice> findByStatus(InvoiceStatus status);

    @Query("SELECT i FROM Invoice i WHERE " +
           "LOWER(i.invoiceNumber) LIKE LOWER(CONCAT('%', :search, '%')) OR " +
           "LOWER(i.memberProfile.user.firstName) LIKE LOWER(CONCAT('%', :search, '%')) OR " +
           "LOWER(i.memberProfile.user.lastName) LIKE LOWER(CONCAT('%', :search, '%')) OR " +
           "LOWER(i.memberProfile.memberCode) LIKE LOWER(CONCAT('%', :search, '%')) " +
           "ORDER BY i.issueDate DESC")
    Page<Invoice> searchInvoicesPaged(@Param("search") String search, Pageable pageable);
}

