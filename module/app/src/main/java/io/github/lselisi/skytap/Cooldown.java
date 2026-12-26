package io.github.lselisi.skytap;

final class Cooldown {
    private long readyAtMs = Long.MIN_VALUE;

    boolean isActive(long nowMs) {
        return nowMs < readyAtMs;
    }

    void start(long nowMs, long durationMs) {
        readyAtMs = nowMs + durationMs;
    }
}
