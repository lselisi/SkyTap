package io.github.lselisi.skytap;

final class CHoldGate {
    static final int NONE = 0;
    static final int WAIT = 1;
    static final int PROBE = 2;
    static final int DONE = 3;
    static final int FAILED = 4;

    static final int RESULT_STALE = 0;
    static final int RESULT_TRIGGER = 1;
    static final int RESULT_DENY = 2;

    private int state = NONE;
    private int pointer = -1;
    private long generation = 0L;

    int state() {
        return state;
    }

    int pointer() {
        return pointer;
    }

    long generation() {
        return generation;
    }

    boolean isWaiting() {
        return state == WAIT;
    }

    boolean isTracking() {
        return state == WAIT || state == PROBE;
    }

    boolean begin(int pid) {
        if (pointer != -1) return false;
        pointer = pid;
        state = WAIT;
        generation++;
        return true;
    }

    boolean startProbe(int pid, long gen) {
        if (state != WAIT || pointer != pid || generation != gen) return false;
        state = PROBE;
        return true;
    }

    int onProbeResult(int pid, long gen, boolean pass) {
        if (state != PROBE || pointer != pid || generation != gen) return RESULT_STALE;
        state = pass ? DONE : FAILED;
        return pass ? RESULT_TRIGGER : RESULT_DENY;
    }

    boolean release(int pid) {
        if (pid == -1 || pid != pointer) return false;
        reset();
        return true;
    }

    void cancel() {
        reset();
    }

    private void reset() {
        pointer = -1;
        state = NONE;
        generation++;
    }
}
