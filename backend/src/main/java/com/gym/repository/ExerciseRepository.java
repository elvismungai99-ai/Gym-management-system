package com.gym.repository;

import com.gym.entity.Exercise;
import com.gym.entity.MuscleGroup;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface ExerciseRepository extends JpaRepository<Exercise, UUID> {
    List<Exercise> findByMuscleGroup(MuscleGroup muscleGroup);
}
