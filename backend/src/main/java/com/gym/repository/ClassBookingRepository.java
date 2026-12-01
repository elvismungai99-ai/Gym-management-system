package com.gym.repository;

import com.gym.entity.BookingStatus;
import com.gym.entity.ClassBooking;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface ClassBookingRepository extends JpaRepository<ClassBooking, UUID> {

    @Query("SELECT COUNT(b) FROM ClassBooking b WHERE b.schedule.id = :scheduleId AND b.status = :status")
    long countByScheduleIdAndStatus(@Param("scheduleId") UUID scheduleId, @Param("status") BookingStatus status);

    @Query("SELECT COUNT(b) FROM ClassBooking b WHERE b.schedule.id = :scheduleId AND b.status IN (:statuses)")
    long countByScheduleIdAndStatusIn(@Param("scheduleId") UUID scheduleId, @Param("statuses") Collection<BookingStatus> statuses);

    Optional<ClassBooking> findByScheduleIdAndMemberProfileId(UUID scheduleId, UUID memberProfileId);

    @Query("SELECT b.schedule.id, b.status, COUNT(b) FROM ClassBooking b WHERE b.schedule.id IN :scheduleIds GROUP BY b.schedule.id, b.status")
    List<Object[]> countByScheduleIdsGroupedByStatus(@Param("scheduleIds") Collection<UUID> scheduleIds);

    @Query("SELECT b FROM ClassBooking b WHERE b.schedule.id IN :scheduleIds AND b.memberProfile.id = :memberProfileId")
    List<ClassBooking> findByScheduleIdsAndMemberProfileId(@Param("scheduleIds") Collection<UUID> scheduleIds, @Param("memberProfileId") UUID memberProfileId);

    @Query("SELECT b FROM ClassBooking b JOIN FETCH b.memberProfile mp JOIN FETCH mp.user " +
           "WHERE b.schedule.id = :scheduleId AND b.status IN (:statuses) " +
           "ORDER BY b.bookedAt ASC")
    List<ClassBooking> findByScheduleIdAndStatusIn(
            @Param("scheduleId") UUID scheduleId,
            @Param("statuses") Collection<BookingStatus> statuses
    );

    @Query("SELECT b FROM ClassBooking b JOIN FETCH b.schedule s JOIN FETCH s.gymClass JOIN FETCH s.trainer " +
           "WHERE b.memberProfile.id = :memberProfileId AND b.status IN (:statuses) " +
           "ORDER BY s.startTime ASC")
    List<ClassBooking> findActiveByMemberProfileId(
            @Param("memberProfileId") UUID memberProfileId,
            @Param("statuses") List<BookingStatus> statuses
    );

    @Query("SELECT b FROM ClassBooking b JOIN FETCH b.memberProfile mp JOIN FETCH mp.user " +
           "WHERE b.schedule.id = :scheduleId AND b.status = :status " +
           "ORDER BY b.bookedAt ASC")
    List<ClassBooking> findConfirmedByScheduleId(
            @Param("scheduleId") UUID scheduleId,
            @Param("status") BookingStatus status
    );

    @Query("SELECT b FROM ClassBooking b JOIN FETCH b.memberProfile mp JOIN FETCH mp.user " +
           "WHERE b.schedule.id = :scheduleId AND b.status = :status " +
           "ORDER BY b.waitlistPosition ASC")
    List<ClassBooking> findWaitlistedByScheduleId(
            @Param("scheduleId") UUID scheduleId,
            @Param("status") BookingStatus status
    );

    @Query("SELECT COALESCE(MAX(b.waitlistPosition), 0) FROM ClassBooking b " +
           "WHERE b.schedule.id = :scheduleId AND b.status = 'WAITLISTED'")
    int findMaxWaitlistPosition(@Param("scheduleId") UUID scheduleId);

    @Query("SELECT b FROM ClassBooking b WHERE b.schedule.id = :scheduleId AND b.status = 'WAITLISTED' " +
           "ORDER BY b.waitlistPosition ASC LIMIT 1")
    Optional<ClassBooking> findFirstWaitlisted(@Param("scheduleId") UUID scheduleId);

    @Query("SELECT b FROM ClassBooking b WHERE b.schedule.id = :scheduleId AND b.status = 'WAITLISTED' AND b.waitlistPosition > :pos " +
           "ORDER BY b.waitlistPosition ASC")
    List<ClassBooking> findWaitlistedAfterPosition(@Param("scheduleId") UUID scheduleId, @Param("pos") int pos);
}

