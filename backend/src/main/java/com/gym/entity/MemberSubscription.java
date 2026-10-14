package com.gym.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "member_subscriptions")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MemberSubscription {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "member_profile_id", nullable = false)
    private MemberProfile memberProfile;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "plan_id", nullable = false)
    private MembershipPlan plan;

    @Column(nullable = false)
    private LocalDate startDate;

    @Column(nullable = false)
    private LocalDate endDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    @Builder.Default
    private SubscriptionStatus status = SubscriptionStatus.ACTIVE;

    @Column(nullable = false)
    @Builder.Default
    private Boolean autoRenew = true;

    @Column(nullable = false)
    @Builder.Default
    private String billingCycle = "MONTHLY";

    private LocalDate currentPeriodStart;
    private LocalDate currentPeriodEnd;

    private LocalDate freezeStartDate;
    private LocalDate freezeEndDate;
    private String freezeReason;

    @Column(nullable = false)
    @Builder.Default
    private Boolean cancelAtPeriodEnd = false;

    private LocalDateTime cancelledAt;
    private String cancellationReason;

    private String gatewayCustomerId;
    private String gatewaySubscriptionId;
    private String paymentMethodToken;

    @CreationTimestamp
    @Column(updatable = false)
    private LocalDateTime createdAt;

    public boolean isCurrentlyActive() {
        LocalDate today = LocalDate.now();
        return status == SubscriptionStatus.ACTIVE && !today.isBefore(startDate) && !today.isAfter(endDate);
    }

    public boolean isFrozen() {
        return status == SubscriptionStatus.FROZEN;
    }
}
