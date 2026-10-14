package com.gym.repository;

import com.gym.entity.DunningAttempt;
import com.gym.entity.DunningStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Repository
public interface DunningAttemptRepository extends JpaRepository<DunningAttempt, UUID> {
    List<DunningAttempt> findBySubscriptionIdOrderByAttemptNumberDesc(UUID subscriptionId);

    List<DunningAttempt> findByStatusAndNextRetryDateLessThanEqual(DunningStatus status, LocalDate date);

    List<DunningAttempt> findAllByOrderByCreatedAtDesc();

    Page<DunningAttempt> findAllByOrderByCreatedAtDesc(Pageable pageable);
}

