package com.gym.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Slf4j
@Service
public class RateLimiterService {

    @Value("${app.rate-limiting.enabled:true}")
    private boolean enabled;

    @Value("${app.rate-limiting.auth-limit:10}")
    private int authLimit;

    @Value("${app.rate-limiting.auth-window-seconds:60}")
    private long authWindowSeconds;

    @Value("${app.rate-limiting.api-limit:100}")
    private int apiLimit;

    @Value("${app.rate-limiting.api-window-seconds:60}")
    private long apiWindowSeconds;

    private final Map<String, Deque<Long>> authBuckets = new ConcurrentHashMap<>();
    private final Map<String, Deque<Long>> apiBuckets = new ConcurrentHashMap<>();

    public boolean isEnabled() {
        return enabled;
    }

    public boolean tryAcquireAuth(String clientIp) {
        if (!enabled || clientIp == null) {
            return true;
        }
        return tryAcquire(authBuckets, clientIp, authLimit, authWindowSeconds * 1000L);
    }

    public boolean tryAcquireApi(String clientIp) {
        if (!enabled || clientIp == null) {
            return true;
        }
        return tryAcquire(apiBuckets, clientIp, apiLimit, apiWindowSeconds * 1000L);
    }

    private boolean tryAcquire(Map<String, Deque<Long>> buckets, String key, int limit, long windowMs) {
        long now = System.currentTimeMillis();
        long cutoff = now - windowMs;

        Deque<Long> timestamps = buckets.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (timestamps) {
            while (!timestamps.isEmpty() && timestamps.peekFirst() <= cutoff) {
                timestamps.pollFirst();
            }

            if (timestamps.size() < limit) {
                timestamps.addLast(now);
                return true;
            } else {
                return false;
            }
        }
    }

    public long getRetryAfterSeconds(String clientIp, boolean isAuthRoute) {
        long now = System.currentTimeMillis();
        long windowMs = (isAuthRoute ? authWindowSeconds : apiWindowSeconds) * 1000L;
        Map<String, Deque<Long>> buckets = isAuthRoute ? authBuckets : apiBuckets;

        Deque<Long> timestamps = buckets.get(clientIp);
        if (timestamps == null) {
            return 1L;
        }

        synchronized (timestamps) {
            Long oldest = timestamps.peekFirst();
            if (oldest == null) {
                return 1L;
            }
            long elapsed = now - oldest;
            long remainingMs = windowMs - elapsed;
            return Math.max(1L, (remainingMs + 999L) / 1000L);
        }
    }

    /**
     * Periodically evicts idle buckets so the limiter's memory stays bounded.
     */
    @Scheduled(fixedDelayString = "${app.rate-limiting.cleanup-interval-ms:300000}")
    public void cleanupStaleBuckets() {
        long now = System.currentTimeMillis();
        cleanupMap(authBuckets, now - (authWindowSeconds * 1000L * 2));
        cleanupMap(apiBuckets, now - (apiWindowSeconds * 1000L * 2));
    }

    private void cleanupMap(Map<String, Deque<Long>> map, long cutoff) {
        map.entrySet().removeIf(entry -> {
            Deque<Long> deque = entry.getValue();
            synchronized (deque) {
                while (!deque.isEmpty() && deque.peekFirst() <= cutoff) {
                    deque.pollFirst();
                }
                return deque.isEmpty();
            }
        });
    }
}

