package com.example.weatherpersistence.service;

import java.time.Duration;

public final class ModelRunRetryPolicy {

    public static final int MAX_FAILED_ATTEMPTS = 5;

    private static final long[] RETRY_DELAY_MINUTES = { 1, 2, 4, 8, 15 };

    private ModelRunRetryPolicy() {
    }

    public static Duration retryDelay(int attemptCount) {
        int retryIndex = Math.min(Math.max(attemptCount, 0), RETRY_DELAY_MINUTES.length - 1);
        return Duration.ofMinutes(RETRY_DELAY_MINUTES[retryIndex]);
    }

    public static boolean isFailedAttemptLimitReached(int attemptCount) {
        return attemptCount + 1 >= MAX_FAILED_ATTEMPTS;
    }
}
