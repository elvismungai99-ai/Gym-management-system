package com.gym.repository;

import com.gym.entity.WorkoutLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Repository
public interface WorkoutLogRepository extends JpaRepository<WorkoutLog, UUID> {
    List<WorkoutLog> findByMemberProfileIdOrderByLoggedDateDesc(UUID memberProfileId);
    List<WorkoutLog> findByMemberProfileIdAndLoggedDateBetweenOrderByLoggedDateAsc(UUID memberProfileId, LocalDate start, LocalDate end);
}
