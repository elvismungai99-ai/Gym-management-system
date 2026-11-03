package com.gym.repository;

import com.gym.entity.CheckIn;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface CheckInRepository extends JpaRepository<CheckIn, UUID> {
    List<CheckIn> findByMemberProfileIdOrderByCheckInTimeDesc(UUID memberProfileId);
    Optional<CheckIn> findTopByMemberProfileIdOrderByCheckInTimeDesc(UUID memberProfileId);
    List<CheckIn> findByCheckInTimeBetweenOrderByCheckInTimeDesc(LocalDateTime start, LocalDateTime end);
    long countByCheckInTimeBetween(LocalDateTime start, LocalDateTime end);
    long countByMemberProfileId(UUID memberProfileId);
    long countByMemberProfileIdAndCheckInTimeBetween(UUID memberProfileId, LocalDateTime start, LocalDateTime end);
    boolean existsByMemberProfileIdAndCheckInTimeAfter(UUID memberProfileId, LocalDateTime after);
}
