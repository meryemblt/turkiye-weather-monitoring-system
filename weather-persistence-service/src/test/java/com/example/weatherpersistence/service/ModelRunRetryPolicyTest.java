package com.example.weatherpersistence.service;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelRunRetryPolicyTest {

    @Test
    void retryDelaysFollowExistingBackoffAndCapAtFifteenMinutes() {
        assertEquals(Duration.ofMinutes(1), ModelRunRetryPolicy.retryDelay(0));
        assertEquals(Duration.ofMinutes(2), ModelRunRetryPolicy.retryDelay(1));
        assertEquals(Duration.ofMinutes(4), ModelRunRetryPolicy.retryDelay(2));
        assertEquals(Duration.ofMinutes(8), ModelRunRetryPolicy.retryDelay(3));
        assertEquals(Duration.ofMinutes(15), ModelRunRetryPolicy.retryDelay(4));
        assertEquals(Duration.ofMinutes(15), ModelRunRetryPolicy.retryDelay(5));
    }

    @Test
    void fifthFailedAttemptReachesTheConfiguredMaximum() {
        assertEquals(5, ModelRunRetryPolicy.MAX_FAILED_ATTEMPTS);
        assertFalse(ModelRunRetryPolicy.isFailedAttemptLimitReached(0));
        assertFalse(ModelRunRetryPolicy.isFailedAttemptLimitReached(1));
        assertFalse(ModelRunRetryPolicy.isFailedAttemptLimitReached(2));
        assertFalse(ModelRunRetryPolicy.isFailedAttemptLimitReached(3));
        assertTrue(ModelRunRetryPolicy.isFailedAttemptLimitReached(4));
        assertTrue(ModelRunRetryPolicy.isFailedAttemptLimitReached(5));
    }
}
