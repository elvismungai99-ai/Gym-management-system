package com.gym.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "check_ins")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CheckIn {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "member_profile_id", nullable = false)
    private MemberProfile memberProfile;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private LocalDateTime checkInTime;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "checked_in_by_user_id")
    private User checkedInByUser;

    private String notes;

    /** True when a manager admitted a member whose membership did not grant access. */
    @Builder.Default
    @Column(name = "access_override", nullable = false)
    private boolean accessOverride = false;

    @Column(name = "override_reason")
    private String overrideReason;

    @Column(name = "check_out_time")
    private LocalDateTime checkOutTime;
}
