package com.gym.service;

import com.gym.dto.AnalyticsDTOs.*;
import com.gym.dto.DashboardStatsResponse;
import com.gym.entity.MemberSubscription;
import com.gym.entity.SubscriptionStatus;
import com.gym.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.*;

@Service
@RequiredArgsConstructor
public class DashboardService {

    private static final DateTimeFormatter MONTH_LABEL = DateTimeFormatter.ofPattern("MMM yy");

    private final MemberProfileRepository memberProfileRepository;
    private final MemberSubscriptionRepository subscriptionRepository;
    private final CheckInRepository checkInRepository;
    private final PaymentRepository paymentRepository;

    @Transactional(readOnly = true)
    public DashboardStatsResponse getStats() {
        long totalMembers = memberProfileRepository.count();
        long activeSubscriptions = subscriptionRepository.countByStatus(SubscriptionStatus.ACTIVE);

        LocalDate today = LocalDate.now();
        LocalDateTime startOfDay = today.atStartOfDay();
        LocalDateTime endOfDay = today.atTime(LocalTime.MAX);
        long todayCheckIns = checkInRepository.countByCheckInTimeBetween(startOfDay, endOfDay);
        long currentOccupancy = checkInRepository.countActiveOnFloor(startOfDay);

        LocalDateTime startOfMonth = today.with(TemporalAdjusters.firstDayOfMonth()).atStartOfDay();
        BigDecimal monthlyRevenue = paymentRepository.sumRevenueSince(startOfMonth);
        if (monthlyRevenue == null) monthlyRevenue = BigDecimal.ZERO;

        long expiringSoon = subscriptionRepository.countByStatusAndEndDateBetween(
                SubscriptionStatus.ACTIVE, today, today.plusDays(7));

        LocalDateTime inactiveSince = today.minusDays(14).atStartOfDay();
        long atRiskCount = subscriptionRepository.countAtRiskActiveSubscriptions(today, inactiveSince);

        return DashboardStatsResponse.builder()
                .totalMembers(totalMembers)
                .activeSubscriptions(activeSubscriptions)
                .todayCheckIns(todayCheckIns)
                .monthlyRevenue(monthlyRevenue)
                .expiringSoonCount(expiringSoon)
                .currentFloorOccupancy(currentOccupancy)
                .atRiskMembersCount(atRiskCount)
                .build();
    }

    @Transactional(readOnly = true)
    public DashboardAnalyticsResponse getAnalytics() {
        LocalDate today = LocalDate.now();
        LocalDateTime startOfDay = today.atStartOfDay();
        LocalDateTime inactiveSince = today.minusDays(14).atStartOfDay();

        long currentOccupancy = checkInRepository.countActiveOnFloor(startOfDay);
        long atRiskCount = subscriptionRepository.countAtRiskActiveSubscriptions(today, inactiveSince);

        // 1. 6-month membership revenue trend
        YearMonth currentYm = YearMonth.from(today);
        Map<YearMonth, BigDecimal> membershipByMonth = new LinkedHashMap<>();
        for (int i = 5; i >= 0; i--) {
            membershipByMonth.put(currentYm.minusMonths(i), BigDecimal.ZERO);
        }

        LocalDateTime sixMonthsAgo = currentYm.minusMonths(5).atDay(1).atStartOfDay();
        for (Object[] row : paymentRepository.findAmountsSince(sixMonthsAgo)) {
            LocalDateTime dt = (LocalDateTime) row[0];
            BigDecimal amt = (BigDecimal) row[1];
            YearMonth ym = YearMonth.from(dt);
            membershipByMonth.computeIfPresent(ym, (k, v) -> v.add(amt));
        }

        List<MonthlyRevenuePoint> revenueTrend = new ArrayList<>();
        for (YearMonth ym : membershipByMonth.keySet()) {
            BigDecimal mRev = membershipByMonth.get(ym);
            revenueTrend.add(MonthlyRevenuePoint.builder()
                    .month(ym.format(MONTH_LABEL))
                    .membershipRevenue(mRev)
                    .totalRevenue(mRev)
                    .build());
        }

        // 2. Peak check-in hours over last 30 days (05:00 - 22:00)
        long[] hourBuckets = new long[24];
        for (LocalDateTime ts : checkInRepository.findCheckInTimesSince(today.minusDays(30).atStartOfDay())) {
            hourBuckets[ts.getHour()]++;
        }
        List<PeakHourPoint> peakHours = new ArrayList<>();
        for (int h = 5; h <= 22; h++) {
            peakHours.add(PeakHourPoint.builder()
                    .hour(h)
                    .label(String.format("%02d:00", h))
                    .checkIns(hourBuckets[h])
                    .build());
        }

        // 3. Active plan breakdown
        List<PlanBreakdownPoint> planBreakdown = new ArrayList<>();
        for (Object[] row : subscriptionRepository.countActiveSubscriptionsByPlan(today)) {
            planBreakdown.add(PlanBreakdownPoint.builder()
                    .planName((String) row[0])
                    .activeCount((Long) row[1])
                    .build());
        }

        // 4. Top 25 at-risk members (active plan covering today, 0 check-ins in 14+ days)
        List<MemberSubscription> atRiskSubs = subscriptionRepository.findAtRiskActiveSubscriptions(
                today, inactiveSince, PageRequest.of(0, 25));
        List<UUID> atRiskMemberIds = atRiskSubs.stream().map(s -> s.getMemberProfile().getId()).toList();
        Map<UUID, LocalDateTime> lastCheckIns = new HashMap<>();
        if (!atRiskMemberIds.isEmpty()) {
            for (Object[] row : checkInRepository.findLatestCheckInTimeByMemberIds(atRiskMemberIds)) {
                lastCheckIns.put((UUID) row[0], (LocalDateTime) row[1]);
            }
        }

        List<AtRiskMemberDto> atRiskMembers = new ArrayList<>();
        for (MemberSubscription s : atRiskSubs) {
            UUID mpId = s.getMemberProfile().getId();
            LocalDateTime lastCi = lastCheckIns.get(mpId);
            long daysInactive = lastCi != null
                    ? ChronoUnit.DAYS.between(lastCi.toLocalDate(), today)
                    : ChronoUnit.DAYS.between(s.getStartDate(), today);
            atRiskMembers.add(AtRiskMemberDto.builder()
                    .memberProfileId(mpId)
                    .memberCode(s.getMemberProfile().getMemberCode())
                    .fullName(s.getMemberProfile().getUser().getFullName())
                    .email(s.getMemberProfile().getUser().getEmail())
                    .phone(s.getMemberProfile().getUser().getPhone())
                    .planName(s.getPlan().getName())
                    .planEndDate(s.getEndDate())
                    .lastCheckIn(lastCi)
                    .daysInactive(Math.max(0, daysInactive))
                    .build());
        }

        return DashboardAnalyticsResponse.builder()
                .currentFloorOccupancy(currentOccupancy)
                .atRiskMembersCount(atRiskCount)
                .revenueTrend(revenueTrend)
                .peakHours(peakHours)
                .planBreakdown(planBreakdown)
                .atRiskMembers(atRiskMembers)
                .build();
    }
}
