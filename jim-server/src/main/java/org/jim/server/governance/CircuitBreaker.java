package org.jim.server.governance;

/**
 * 轻量三态熔断器（CLOSED / OPEN / HALF_OPEN），不引入外部依赖。
 *
 * <p>时间由调用方传入，便于单元测试；生产由 {@link Governance} 传入 System.currentTimeMillis()。</p>
 */
public class CircuitBreaker {

    public enum State {
        CLOSED, OPEN, HALF_OPEN
    }

    private final int failureThreshold;
    private final long openDurationMs;
    private volatile State state = State.CLOSED;
    private volatile int failures;
    private volatile long openedAt;
    private int halfOpenSuccesses;

    public CircuitBreaker(int failureThreshold, long openDurationMs) {
        this.failureThreshold = failureThreshold > 0 ? failureThreshold : 1;
        this.openDurationMs = openDurationMs > 0 ? openDurationMs : 1000L;
    }

    /** 是否允许本次调用；OPEN 超过冷却时间后自动进入 HALF_OPEN 放行探测请求。 */
    public boolean allow(long now) {
        if (state == State.CLOSED) {
            return true;
        }
        if (state == State.OPEN) {
            if (now - openedAt >= openDurationMs) {
                state = State.HALF_OPEN;
                halfOpenSuccesses = 0;
                return true;
            }
            return false;
        }
        return true;
    }

    public void onSuccess() {
        if (state == State.HALF_OPEN) {
            if (++halfOpenSuccesses >= 1) {
                reset();
            }
            return;
        }
        failures = 0;
    }

    public void onFailure(long now) {
        if (state == State.HALF_OPEN) {
            open(now);
            return;
        }
        if (++failures >= failureThreshold) {
            open(now);
        }
    }

    public void reset() {
        state = State.CLOSED;
        failures = 0;
        openedAt = 0L;
        halfOpenSuccesses = 0;
    }

    public State state() {
        return state;
    }

    public int failures() {
        return failures;
    }

    private void open(long now) {
        state = State.OPEN;
        openedAt = now;
    }
}
