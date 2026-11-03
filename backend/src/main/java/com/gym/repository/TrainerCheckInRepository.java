package com.gym.repository;

import com.gym.entity.TrainerCheckIn;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface TrainerCheckInRepository extends JpaRepository<TrainerCheckIn, UUID> {
    Optional<TrainerCheckIn> findByTrainerIdAndCheckInDate(UUID trainerId, LocalDate checkInDate);
    List<TrainerCheckIn> findByCheckInDateOrderByCheckInTimeDesc(LocalDate checkInDate);
    long countByTrainerIdAndCheckInDateBetween(UUID trainerId, LocalDate startDate, LocalDate endDate);
}

