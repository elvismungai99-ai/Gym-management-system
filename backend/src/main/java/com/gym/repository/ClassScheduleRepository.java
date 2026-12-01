package com.gym.repository;

import com.gym.entity.ClassSchedule;
import com.gym.entity.ClassStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Repository
public interface ClassScheduleRepository extends JpaRepository<ClassSchedule, UUID> {

    @Query("SELECT s FROM ClassSchedule s JOIN FETCH s.gymClass JOIN FETCH s.trainer " +
           "WHERE s.startTime >= :from AND s.startTime <= :to AND s.status != :cancelledStatus " +
           "ORDER BY s.startTime ASC")
    List<ClassSchedule> findUpcomingSchedules(
            @Param("from") LocalDateTime from,
            @Param("to") LocalDateTime to,
            @Param("cancelledStatus") ClassStatus cancelledStatus
    );

    @Query("SELECT s FROM ClassSchedule s JOIN FETCH s.gymClass JOIN FETCH s.trainer " +
           "WHERE s.trainer.id = :trainerId AND s.startTime >= :from ORDER BY s.startTime ASC")
    List<ClassSchedule> findByTrainerUpcoming(
            @Param("trainerId") UUID trainerId,
            @Param("from") LocalDateTime from
    );
}

