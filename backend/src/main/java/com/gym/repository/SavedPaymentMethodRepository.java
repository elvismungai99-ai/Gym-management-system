package com.gym.repository;

import com.gym.entity.SavedPaymentMethod;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface SavedPaymentMethodRepository extends JpaRepository<SavedPaymentMethod, UUID> {
    List<SavedPaymentMethod> findByMemberProfileIdOrderByCreatedAtDesc(UUID memberProfileId);
    Optional<SavedPaymentMethod> findByMemberProfileIdAndIsDefaultTrue(UUID memberProfileId);
    Optional<SavedPaymentMethod> findByPaymentMethodToken(String token);
}

