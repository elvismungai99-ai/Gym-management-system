package com.gym.repository;

import com.gym.entity.MemberSubscription;
import com.gym.entity.SubscriptionStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface MemberSubscriptionRepository extends JpaRepository<MemberSubscription, UUID> {
    List<MemberSubscription> findByMemberProfileIdOrderByCreatedAtDesc(UUID memberProfileId);
    Optional<MemberSubscription> findTopByMemberProfileIdOrderByEndDateDesc(UUID memberProfileId);
    List<MemberSubscription> findByStatus(SubscriptionStatus status);
    long countByStatus(SubscriptionStatus status);
    List<MemberSubscription> findByAutoRenewTrueAndStatusAndEndDateLessThanEqual(SubscriptionStatus status, java.time.LocalDate date);
    List<MemberSubscription> findByStatusAndEndDateLessThan(SubscriptionStatus status, java.time.LocalDate date);
    List<MemberSubscription> findByStatusAndFreezeEndDateLessThanEqual(SubscriptionStatus status, java.time.LocalDate date);
    List<MemberSubscription> findByStatusAndEndDate(SubscriptionStatus status, java.time.LocalDate date);
}
