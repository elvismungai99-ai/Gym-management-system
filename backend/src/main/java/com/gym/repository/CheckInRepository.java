package com.gym.repository;

import com.gym.entity.CheckIn;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface CheckInRepository extends JpaRepository<CheckIn, UUID> {
    List<CheckIn> findByMemberProfileIdOrderByCheckInTimeDesc(UUID memberProfileId);
    Optional<CheckIn> findTopByMemberProfileIdOrderByCheckInTimeDesc(UUID memberProfileId);

    @Query("SELECT c FROM CheckIn c JOIN FETCH c.memberProfile mp JOIN FETCH mp.user LEFT JOIN FETCH c.checkedInByUser " +
           "WHERE c.checkInTime BETWEEN :start AND :end ORDER BY c.checkInTime DESC")
    List<CheckIn> findByCheckInTimeBetweenOrderByCheckInTimeDesc(@Param("start") LocalDateTime start, @Param("end") LocalDateTime end);

    long countByCheckInTimeBetween(LocalDateTime start, LocalDateTime end);
    long countByMemberProfileId(UUID memberProfileId);
    long countByMemberProfileIdAndCheckInTimeBetween(UUID memberProfileId, LocalDateTime start, LocalDateTime end);
    boolean existsByMemberProfileIdAndCheckInTimeAfter(UUID memberProfileId, LocalDateTime after);

    @Query("SELECT c.memberProfile.id, COUNT(c) FROM CheckIn c WHERE c.memberProfile.id IN :memberIds GROUP BY c.memberProfile.id")
    List<Object[]> countTotalByMemberIds(@Param("memberIds") Collection<UUID> memberIds);

    @Query("SELECT c.memberProfile.id, MAX(c.checkInTime) FROM CheckIn c WHERE c.memberProfile.id IN :memberIds GROUP BY c.memberProfile.id")
    List<Object[]> findLatestCheckInTimeByMemberIds(@Param("memberIds") Collection<UUID> memberIds);

    @Query("SELECT c.memberProfile.id, c.checkInTime FROM CheckIn c WHERE c.memberProfile.id IN :memberIds AND c.checkInTime >= :minStart")
    List<Object[]> findCheckInTimestampsForMembersSince(@Param("memberIds") Collection<UUID> memberIds, @Param("minStart") LocalDateTime minStart);

    @Query("SELECT c FROM CheckIn c JOIN FETCH c.memberProfile mp JOIN FETCH mp.user LEFT JOIN FETCH c.checkedInByUser " +
           "WHERE c.checkInTime >= :since AND c.checkOutTime IS NULL ORDER BY c.checkInTime DESC")
    List<CheckIn> findActiveOnFloor(@Param("since") LocalDateTime since);

    @Query("SELECT COUNT(c) FROM CheckIn c WHERE c.checkInTime >= :since AND c.checkOutTime IS NULL")
    long countActiveOnFloor(@Param("since") LocalDateTime since);

    @Query("SELECT c.checkInTime FROM CheckIn c WHERE c.checkInTime >= :since")
    List<LocalDateTime> findCheckInTimesSince(@Param("since") LocalDateTime since);
}
