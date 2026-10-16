package com.gym.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Activates the @Scheduled jobs (membership expiry & renewal reminders, M-Pesa reconciliation, token and
 * rate-limit housekeeping). Without this annotation none of those jobs ever run.
 *
 * Set {@code app.scheduling.enabled=false} on secondary instances when running more than
 * one replica, so billing jobs execute exactly once.
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "app.scheduling.enabled", havingValue = "true", matchIfMissing = true)
public class SchedulingConfig {
}
