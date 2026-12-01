package com.gym.repository;

import com.gym.entity.WaiverSignature;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface WaiverSignatureRepository extends JpaRepository<WaiverSignature, UUID> {
    Optional<WaiverSignature> findByMemberProfileIdAndWaiverVersion(UUID memberProfileId, String waiverVersion);
    boolean existsByMemberProfileIdAndWaiverVersion(UUID memberProfileId, String waiverVersion);

    @Query("SELECT w.memberProfile.id FROM WaiverSignature w WHERE w.memberProfile.id IN :memberIds AND w.waiverVersion = :version")
    List<UUID> findSignedMemberIds(@Param("memberIds") Collection<UUID> memberIds, @Param("version") String version);
}
