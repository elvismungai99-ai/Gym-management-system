package com.gym.repository;

import com.gym.entity.InvitationStatus;
import com.gym.entity.StaffInvitation;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface StaffInvitationRepository extends JpaRepository<StaffInvitation, UUID> {
    Optional<StaffInvitation> findByToken(String token);
    Optional<StaffInvitation> findByEmailAndStatus(String email, InvitationStatus status);
    List<StaffInvitation> findAllByOrderByCreatedAtDesc();
    Page<StaffInvitation> findAllByOrderByCreatedAtDesc(Pageable pageable);
    boolean existsByEmailAndStatus(String email, InvitationStatus status);
}

