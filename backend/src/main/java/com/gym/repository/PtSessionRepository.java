package com.gym.repository;

import com.gym.entity.PtSession;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface PtSessionRepository extends JpaRepository<PtSession, UUID> {

    @Query("SELECT s FROM PtSession s JOIN FETCH s.ptPackage JOIN FETCH s.memberProfile mp JOIN FETCH mp.user JOIN FETCH s.trainer " +
           "WHERE mp.id = :memberProfileId ORDER BY s.scheduledAt DESC")
    List<PtSession> findByMemberProfileId(@Param("memberProfileId") UUID memberProfileId);

    @Query("SELECT s FROM PtSession s JOIN FETCH s.ptPackage JOIN FETCH s.memberProfile mp JOIN FETCH mp.user JOIN FETCH s.trainer " +
           "WHERE s.trainer.id = :trainerId ORDER BY s.scheduledAt ASC")
    List<PtSession> findByTrainerId(@Param("trainerId") UUID trainerId);

    @Query("SELECT s FROM PtSession s JOIN FETCH s.ptPackage JOIN FETCH s.memberProfile mp JOIN FETCH mp.user JOIN FETCH s.trainer " +
           "ORDER BY s.scheduledAt DESC")
    List<PtSession> findRecentAll(org.springframework.data.domain.Pageable pageable);
}
