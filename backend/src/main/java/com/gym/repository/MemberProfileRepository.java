package com.gym.repository;

import com.gym.entity.MemberProfile;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface MemberProfileRepository extends JpaRepository<MemberProfile, UUID> {
    Optional<MemberProfile> findByUserId(UUID userId);
    Optional<MemberProfile> findByMemberCode(String memberCode);
    List<MemberProfile> findByAssignedTrainerId(UUID trainerId);
    long countByAssignedTrainerId(UUID trainerId);

    @Query("SELECT m FROM MemberProfile m JOIN FETCH m.user u " +
           "WHERE LOWER(m.memberCode) LIKE LOWER(CONCAT('%', :query, '%')) " +
           "OR LOWER(u.firstName) LIKE LOWER(CONCAT('%', :query, '%')) " +
           "OR LOWER(u.lastName) LIKE LOWER(CONCAT('%', :query, '%')) " +
           "OR u.phone LIKE CONCAT('%', :query, '%') " +
           "OR LOWER(u.email) LIKE LOWER(CONCAT('%', :query, '%'))")
    List<MemberProfile> searchMembers(@Param("query") String query);

    @Query(value = "SELECT m FROM MemberProfile m JOIN FETCH m.user u LEFT JOIN FETCH m.assignedTrainer " +
           "WHERE LOWER(m.memberCode) LIKE LOWER(CONCAT('%', :query, '%')) " +
           "OR LOWER(u.firstName) LIKE LOWER(CONCAT('%', :query, '%')) " +
           "OR LOWER(u.lastName) LIKE LOWER(CONCAT('%', :query, '%')) " +
           "OR u.phone LIKE CONCAT('%', :query, '%') " +
           "OR LOWER(u.email) LIKE LOWER(CONCAT('%', :query, '%'))",
           countQuery = "SELECT COUNT(m) FROM MemberProfile m JOIN m.user u " +
           "WHERE LOWER(m.memberCode) LIKE LOWER(CONCAT('%', :query, '%')) " +
           "OR LOWER(u.firstName) LIKE LOWER(CONCAT('%', :query, '%')) " +
           "OR LOWER(u.lastName) LIKE LOWER(CONCAT('%', :query, '%')) " +
           "OR u.phone LIKE CONCAT('%', :query, '%') " +
           "OR LOWER(u.email) LIKE LOWER(CONCAT('%', :query, '%'))")
    Page<MemberProfile> searchMembersPaged(@Param("query") String query, Pageable pageable);

    @Query(value = "SELECT m FROM MemberProfile m JOIN FETCH m.user u LEFT JOIN FETCH m.assignedTrainer ORDER BY m.joinDate DESC",
           countQuery = "SELECT COUNT(m) FROM MemberProfile m")
    Page<MemberProfile> findAllPaged(Pageable pageable);
}
