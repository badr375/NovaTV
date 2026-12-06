package io.github.badr375.novatv;

import android.os.Debug;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.view.FrameMetrics;
import android.view.Window;

import java.util.Arrays;

/**
 * Measures what the TV actually does: the duration of every frame NovaTV draws (Android's FrameMetrics, from input to
 * the GPU's swap) and the app's memory (PSS and graphics, from Debug). Frames exist only while something moves, so
 * an idle Home Screen adds nothing. With Rendering on Automatic, a run of slow frames switches Liquid Glass to its
 * optimized mode for the rest of the session. Results are shown in Settings › Glass › Performance.
 */
final class PerfMonitor {
    /** Frames of 25 ms and more count as slow (a 60 Hz frame is 16.7 ms; at 25 ms motion visibly stutters). */
    static final long SLOW_NS = 25_000_000L;
    private static final int RING = 600;
    private static final int WINDOW = 90;

    private final NovaActivity nova;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final long[] frames = new long[RING];
    private int count;
    private int next;
    private int recentSlow;
    private int recent;
    private HandlerThread thread;
    private Window.OnFrameMetricsAvailableListener listener;

    PerfMonitor(NovaActivity a) {
        nova = a;
    }

    void start(Window w) {
        if (listener != null) return;
        thread = new HandlerThread("nova-frames");
        thread.start();
        listener = new Window.OnFrameMetricsAvailableListener() {
            @Override
            public void onFrameMetricsAvailable(Window window, FrameMetrics m, int dropped) {
                record(m.getMetric(FrameMetrics.TOTAL_DURATION));
            }
        };
        try {
            w.addOnFrameMetricsAvailableListener(listener, new Handler(thread.getLooper()));
        } catch (RuntimeException e) {
            listener = null;
            thread.quitSafely();
            thread = null;
        }
    }

    void stop(Window w) {
        if (listener == null) return;
        try {
            w.removeOnFrameMetricsAvailableListener(listener);
        } catch (RuntimeException ignored) {
        }
        listener = null;
        if (thread != null) thread.quitSafely();
        thread = null;
    }

    private synchronized void record(long ns) {
        frames[next] = ns;
        next = (next + 1) % RING;
        if (count < RING) count++;
        recent++;
        if (ns >= SLOW_NS) recentSlow++;
        if (recent >= WINDOW) {
            // A quarter of a window of frames slow: lensing is too much for this moment on this TV.
            if (recentSlow * 4 >= recent && Glass.lensing() && !Glass.degraded()) {
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        if (Glass.lensing() && "auto".equals(Look.get().render)) {
                            Glass.setDegraded(true);
                            nova.glassDegraded();
                        }
                    }
                });
            }
            recent = 0;
            recentSlow = 0;
        }
    }

    synchronized void reset() {
        count = 0;
        next = 0;
        recent = 0;
        recentSlow = 0;
    }

    /** Measured frame statistics: {frames, median ms, 95th percentile ms, 99th percentile ms, slow %}. */
    synchronized float[] frames() {
        if (count == 0) return new float[]{0, 0, 0, 0, 0};
        return FrameStats.of(Arrays.copyOf(frames, count), SLOW_NS);
    }

    /** Measured memory in MB: {total PSS, graphics, Java heap}. */
    static float[] memory() {
        Debug.MemoryInfo mi = new Debug.MemoryInfo();
        Debug.getMemoryInfo(mi);
        float graphics = 0f;
        try {
            String g = mi.getMemoryStat("summary.graphics");
            if (g != null) graphics = Integer.parseInt(g) / 1024f;
        } catch (RuntimeException ignored) {
        }
        Runtime r = Runtime.getRuntime();
        return new float[]{mi.getTotalPss() / 1024f, graphics, (r.totalMemory() - r.freeMemory()) / (1024f * 1024f)};
    }
}
