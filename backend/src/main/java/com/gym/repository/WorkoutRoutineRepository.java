package com.gym.repository;

import com.gym.entity.WorkoutRoutine;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface WorkoutRoutineRepository extends JpaRepository<WorkoutRoutine, UUID> {
    List<WorkoutRoutine> findByMemberProfileIdAndIsActiveTrue(UUID memberProfileId);
    List<WorkoutRoutine> findByTrainerId(UUID trainerId);
}
