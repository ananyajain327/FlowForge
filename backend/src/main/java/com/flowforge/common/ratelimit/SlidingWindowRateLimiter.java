package com.flowforge.common.ratelimit;

/**
 * Minimal abstraction for rate limiting checks.
 * Current production implementation is single-instance in-memory only.
 * A distributed implementation (e.g., Redis-backed) can replace it for multi-instance deployments.
 */
public interface SlidingWindowRateLimiter {

    /**
     * @return 0 when allowed; otherwise positive seconds to wait before retry.
     */
    long tryAcquire(String key, int limitPerMinute);

    void clearAll();

    int trackedKeyCount();
}
