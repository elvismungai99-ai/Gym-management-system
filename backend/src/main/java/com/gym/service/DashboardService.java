package com.gym.service;

import com.gym.dto.DashboardStatsResponse;
import com.gym.entity.SubscriptionStatus;
import com.gym.repository.CheckInRepository;
import com.gym.repository.MemberProfileRepository;
import com.gym.repository.MemberSubscriptionRepository;
import com.gym.repository.PaymentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.TemporalAdjusters;

@Service
@RequiredArgsConstructor
public class DashboardService {

    private final MemberProfileRepository memberProfileRepository;
    private final MemberSubscriptionRepository subscriptionRepository;
    private final CheckInRepository checkInRepository;
    private final PaymentRepository paymentRepository;

    @Transactional(readOnly = true)
    public DashboardStatsResponse getStats() {
        long totalMembers = memberProfileRepository.count();
        long activeSubscriptions = subscriptionRepository.countByStatus(SubscriptionStatus.ACTIVE);

        LocalDateTime startOfDay = LocalDate.now().atStartOfDay();
        LocalDateTime endOfDay = LocalDate.now().atTime(LocalTime.MAX);
        long todayCheckIns = checkInRepository.countByCheckInTimeBetween(startOfDay, endOfDay);

        LocalDateTime startOfMonth = LocalDate.now().with(TemporalAdjusters.firstDayOfMonth()).atStartOfDay();
        BigDecimal monthlyRevenue = paymentRepository.sumRevenueSince(startOfMonth);
        if (monthlyRevenue == null) {
            monthlyRevenue = BigDecimal.ZERO;
        }

        LocalDate today = LocalDate.now();
        LocalDate sevenDaysOut = today.plusDays(7);
        long expiringSoon = subscriptionRepository.findByStatus(SubscriptionStatus.ACTIVE).stream()
                .filter(s -> !s.getEndDate().isBefore(today) && !s.getEndDate().isAfter(sevenDaysOut))
                .count();

        return DashboardStatsResponse.builder()
                .totalMembers(totalMembers)
                .activeSubscriptions(activeSubscriptions)
                .todayCheckIns(todayCheckIns)
                .monthlyRevenue(monthlyRevenue)
                .expiringSoonCount(expiringSoon)
                .build();
    }
}
