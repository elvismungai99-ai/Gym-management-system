package com.gym.repository;

import com.gym.entity.PtPackage;
import com.gym.entity.PtPackageStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface PtPackageRepository extends JpaRepository<PtPackage, UUID> {

    @Query("SELECT p FROM PtPackage p JOIN FETCH p.memberProfile mp JOIN FETCH mp.user JOIN FETCH p.trainer " +
           "WHERE mp.id = :memberProfileId ORDER BY p.createdAt DESC")
    List<PtPackage> findByMemberProfileId(@Param("memberProfileId") UUID memberProfileId);

    @Query("SELECT p FROM PtPackage p JOIN FETCH p.memberProfile mp JOIN FETCH mp.user JOIN FETCH p.trainer " +
           "WHERE p.trainer.id = :trainerId AND p.status = :status ORDER BY p.createdAt DESC")
    List<PtPackage> findByTrainerIdAndStatus(@Param("trainerId") UUID trainerId, @Param("status") PtPackageStatus status);

    @Query(value = "SELECT p FROM PtPackage p JOIN FETCH p.memberProfile mp JOIN FETCH mp.user JOIN FETCH p.trainer ORDER BY p.createdAt DESC",
           countQuery = "SELECT COUNT(p) FROM PtPackage p")
    Page<PtPackage> findAllPaged(Pageable pageable);
}
