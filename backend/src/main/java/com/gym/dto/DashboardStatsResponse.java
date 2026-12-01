package com.gym.dto;

import lombok.*;

import java.math.BigDecimal;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DashboardStatsResponse {
    private long totalMembers;
    private long activeSubscriptions;
    private long todayCheckIns;
    private BigDecimal monthlyRevenue;
    private long expiringSoonCount;
    private long currentFloorOccupancy;
    private long atRiskMembersCount;
}
