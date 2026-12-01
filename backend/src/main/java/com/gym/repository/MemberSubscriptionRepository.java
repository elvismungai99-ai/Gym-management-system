package com.gym.repository;

import com.gym.entity.MemberSubscription;
import com.gym.entity.SubscriptionStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface MemberSubscriptionRepository extends JpaRepository<MemberSubscription, UUID> {
    List<MemberSubscription> findByMemberProfileIdOrderByCreatedAtDesc(UUID memberProfileId);
    Optional<MemberSubscription> findTopByMemberProfileIdOrderByEndDateDesc(UUID memberProfileId);
    List<MemberSubscription> findByStatus(SubscriptionStatus status);
    long countByStatus(SubscriptionStatus status);
    List<MemberSubscription> findByAutoRenewTrueAndStatusAndEndDateLessThanEqual(SubscriptionStatus status, LocalDate date);
    List<MemberSubscription> findByStatusAndEndDateLessThan(SubscriptionStatus status, LocalDate date);
    List<MemberSubscription> findByStatusAndFreezeEndDateLessThanEqual(SubscriptionStatus status, LocalDate date);
    List<MemberSubscription> findByStatusAndEndDate(SubscriptionStatus status, LocalDate date);

    @Query("SELECT COUNT(s) FROM MemberSubscription s WHERE s.status = :status AND s.endDate BETWEEN :start AND :end")
    long countByStatusAndEndDateBetween(@Param("status") SubscriptionStatus status, @Param("start") LocalDate start, @Param("end") LocalDate end);

    @Query("SELECT s FROM MemberSubscription s JOIN FETCH s.plan WHERE s.memberProfile.id IN :memberIds ORDER BY s.createdAt DESC")
    List<MemberSubscription> findByMemberProfileIdsWithPlan(@Param("memberIds") Collection<UUID> memberIds);

    @Query("SELECT s.plan.name, COUNT(s) FROM MemberSubscription s WHERE s.status = 'ACTIVE' AND s.endDate >= :today GROUP BY s.plan.name ORDER BY COUNT(s) DESC")
    List<Object[]> countActiveSubscriptionsByPlan(@Param("today") LocalDate today);

    @Query("SELECT s FROM MemberSubscription s JOIN FETCH s.memberProfile mp JOIN FETCH mp.user u JOIN FETCH s.plan p " +
           "WHERE s.status = 'ACTIVE' AND s.startDate <= :today AND s.endDate >= :today " +
           "AND NOT EXISTS (SELECT 1 FROM CheckIn c WHERE c.memberProfile.id = mp.id AND c.checkInTime >= :inactiveSince) " +
           "ORDER BY s.endDate ASC")
    List<MemberSubscription> findAtRiskActiveSubscriptions(
            @Param("today") LocalDate today,
            @Param("inactiveSince") LocalDateTime inactiveSince,
            org.springframework.data.domain.Pageable pageable
    );

    @Query("SELECT COUNT(s) FROM MemberSubscription s " +
           "WHERE s.status = 'ACTIVE' AND s.startDate <= :today AND s.endDate >= :today " +
           "AND NOT EXISTS (SELECT 1 FROM CheckIn c WHERE c.memberProfile.id = s.memberProfile.id AND c.checkInTime >= :inactiveSince)")
    long countAtRiskActiveSubscriptions(@Param("today") LocalDate today, @Param("inactiveSince") LocalDateTime inactiveSince);
}
