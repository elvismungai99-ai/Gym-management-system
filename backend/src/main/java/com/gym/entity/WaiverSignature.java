package com.gym.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(
    name = "waiver_signatures",
    uniqueConstraints = @UniqueConstraint(name = "uq_waiver_member_version", columnNames = {"member_profile_id", "waiver_version"})
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class WaiverSignature {

    public static final String CURRENT_VERSION = "2026-v1";

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "member_profile_id", nullable = false)
    private MemberProfile memberProfile;

    @Column(name = "waiver_version", nullable = false, length = 30)
    @Builder.Default
    private String waiverVersion = CURRENT_VERSION;

    @Column(name = "signed_full_name", nullable = false, length = 200)
    private String signedFullName;

    @Column(name = "emergency_contact_name", length = 100)
    private String emergencyContactName;

    @Column(name = "emergency_contact_phone", length = 50)
    private String emergencyContactPhone;

    @Column(name = "medical_conditions", columnDefinition = "TEXT")
    private String medicalConditions;

    @Column(name = "parq_cleared", nullable = false)
    @Builder.Default
    private boolean parqCleared = true;

    @Column(name = "accepted_terms", nullable = false)
    @Builder.Default
    private boolean acceptedTerms = true;

    @Column(name = "ip_address", length = 64)
    private String ipAddress;

    @CreationTimestamp
    @Column(name = "signed_at", nullable = false, updatable = false)
    private LocalDateTime signedAt;
}
