package io.github.badr375.novatv;

import java.util.Arrays;

/** Frame-time statistics, pure Java and unit-tested: {frames, median ms, 95th ms, 99th ms, slow %}. */
final class FrameStats {
    private FrameStats() {
    }

    static float[] of(long[] nanos, long slowNs) {
        if (nanos.length == 0) return new float[]{0, 0, 0, 0, 0};
        long[] a = nanos.clone();
        Arrays.sort(a);
        int slow = 0;
        for (long v : a) if (v >= slowNs) slow++;
        return new float[]{a.length, pct(a, 0.5f), pct(a, 0.95f), pct(a, 0.99f), 100f * slow / a.length};
    }

    private static float pct(long[] sorted, float p) {
        int i = Math.min(sorted.length - 1, Math.max(0, (int) Math.ceil(p * sorted.length) - 1));
        return sorted[i] / 1e6f;
    }
}
