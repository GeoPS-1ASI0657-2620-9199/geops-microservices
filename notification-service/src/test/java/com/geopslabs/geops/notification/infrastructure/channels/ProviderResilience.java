package com.geopslabs.geops.notification.infrastructure.channels;

import io.github.resilience4j.bulkhead.Bulkhead;
import io.github.resilience4j.bulkhead.BulkheadConfig;
import io.github.resilience4j.bulkhead.BulkheadFullException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryConfig;

import java.time.Duration;

/**
 * Same values as resilience4j.circuitbreaker.configs.provider and resilience4j.retry.instances.fcm in application.yml:
 * five failures in ten seconds, and two attempts per push with a short wait so the tests stay fast.
 */
final class ProviderResilience {
    static final int FAILURES_THAT_OPEN = 5;
    static final int ATTEMPTS = 2;
    private static final Duration RETRY_WAIT = Duration.ofMillis(10);

    private ProviderResilience() {
    }

    static CircuitBreaker circuitBreaker(String name) {
        return CircuitBreaker.of(name, CircuitBreakerConfig.custom()
                .slidingWindowType(CircuitBreakerConfig.SlidingWindowType.TIME_BASED)
                .slidingWindowSize(10)
                .minimumNumberOfCalls(FAILURES_THAT_OPEN)
                .failureRateThreshold(100)
                .waitDurationInOpenState(Duration.ofSeconds(30))
                .permittedNumberOfCallsInHalfOpenState(1)
                .ignoreExceptions(BulkheadFullException.class)
                .build());
    }

    static Retry retry(String name) {
        return Retry.of(name, RetryConfig.custom()
                .maxAttempts(ATTEMPTS)
                .waitDuration(RETRY_WAIT)
                .ignoreExceptions(BulkheadFullException.class)
                .build());
    }

    /** One place only, so a test can fill it. */
    static Bulkhead singlePlaceBulkhead(String name) {
        return Bulkhead.of(name, BulkheadConfig.custom().maxConcurrentCalls(1).maxWaitDuration(Duration.ZERO).build());
    }
}
