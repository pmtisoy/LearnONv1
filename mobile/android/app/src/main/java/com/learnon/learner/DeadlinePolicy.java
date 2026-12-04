package com.learnon.learner;

/** Device time is only a UI guard. The server alone decides whether submission is on time. */
public final class DeadlinePolicy {
    private DeadlinePolicy() {}
    public static long trustedNow(long serverAt, long elapsedAt, int bootAt, long wallAt,
                                  long elapsedNow, int bootNow, long wallNow) {
        if (serverAt <= 0 || bootAt != bootNow || elapsedNow < elapsedAt
                || Math.abs((wallNow - wallAt) - (elapsedNow - elapsedAt)) > 120_000) return -1;
        return serverAt + elapsedNow - elapsedAt;
    }
    public static boolean canEdit(long trustedNow, long dueAt, boolean submitted) {
        return trustedNow > 0 && trustedNow < dueAt && !submitted;
    }
}
