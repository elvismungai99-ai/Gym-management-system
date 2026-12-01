package com.gym.dto;

import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

public class AnalyticsDTOs {

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class MonthlyRevenuePoint {
        private String month;
        private BigDecimal membershipRevenue;
        private BigDecimal totalRevenue;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class PeakHourPoint {
        private int hour;
        private String label;
        private long checkIns;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class PlanBreakdownPoint {
        private String planName;
        private long activeCount;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class AtRiskMemberDto {
        private UUID memberProfileId;
        private String memberCode;
        private String fullName;
        private String email;
        private String phone;
        private String planName;
        private LocalDate planEndDate;
        private LocalDateTime lastCheckIn;
        private long daysInactive;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class DashboardAnalyticsResponse {
        private long currentFloorOccupancy;
        private long atRiskMembersCount;
        private List<MonthlyRevenuePoint> revenueTrend;
        private List<PeakHourPoint> peakHours;
        private List<PlanBreakdownPoint> planBreakdown;
        private List<AtRiskMemberDto> atRiskMembers;
    }
}
