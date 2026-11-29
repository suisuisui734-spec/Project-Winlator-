package com.winlator.cmod.maliforge.gx;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Stores the latest measured Winlator guest-frame session for diagnostics.
 * Only bounded numeric samples and a local timestamp are retained; no executable path,
 * container name, account identifier, or game data is written.
 */
public final class GXFramePacingSessionStore {
    private static final String PREFS = "maliforge_gx_frame_pacing_v1";
    private static final String KEY_VALID = "valid";
    private static final String KEY_COUNT = "sample_count";
    private static final String KEY_TARGET = "target_fps";
    private static final String KEY_TIMESTAMP = "measured_at";
    private static final String KEY_AVG_FPS = "average_fps";
    private static final String KEY_AVG_MS = "average_ms";
    private static final String KEY_P50 = "p50_ms";
    private static final String KEY_P95 = "p95_ms";
    private static final String KEY_P99 = "p99_ms";
    private static final String KEY_MIN = "min_ms";
    private static final String KEY_MAX = "max_ms";
    private static final String KEY_STDDEV = "stddev_ms";
    private static final String KEY_STUTTER_COUNT = "stutter_count";
    private static final String KEY_STUTTER_RATE = "stutter_rate";
    private static final String KEY_SPIKES = "spike_count";
    private static final String KEY_STALLS = "stall_count";

    private GXFramePacingSessionStore() {}

    public static boolean save(Context context, GXFramePacingMonitor.Snapshot sample, int targetFps) {
        if (context == null || sample == null || !sample.hasSamples()
                || sample.sampleCount < 2 || targetFps < 1 || targetFps > 240
                || !validPositive(sample.averageFps) || !validPositive(sample.averageFrameTimeMs)
                || !validPositive(sample.p95FrameTimeMs)) {
            return false;
        }

        SharedPreferences preferences = context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        return preferences.edit()
                .putBoolean(KEY_VALID, true)
                .putInt(KEY_COUNT, sample.sampleCount)
                .putInt(KEY_TARGET, targetFps)
                .putLong(KEY_TIMESTAMP, System.currentTimeMillis())
                .putFloat(KEY_AVG_FPS, (float) sample.averageFps)
                .putFloat(KEY_AVG_MS, (float) sample.averageFrameTimeMs)
                .putFloat(KEY_P50, (float) sample.p50FrameTimeMs)
                .putFloat(KEY_P95, (float) sample.p95FrameTimeMs)
                .putFloat(KEY_P99, (float) sample.p99FrameTimeMs)
                .putFloat(KEY_MIN, (float) sample.minFrameTimeMs)
                .putFloat(KEY_MAX, (float) sample.maxFrameTimeMs)
                .putFloat(KEY_STDDEV, (float) sample.frameTimeStdDevMs)
                .putInt(KEY_STUTTER_COUNT, sample.stutterCount)
                .putFloat(KEY_STUTTER_RATE, (float) sample.stutterRate)
                .putInt(KEY_SPIKES, sample.spikeCount)
                .putInt(KEY_STALLS, sample.renderingStallCount)
                .commit();
    }

    public static Report loadLatest(Context context) {
        if (context == null) return null;
        SharedPreferences preferences = context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (!preferences.getBoolean(KEY_VALID, false)) return null;

        int sampleCount = preferences.getInt(KEY_COUNT, 0);
        int targetFps = preferences.getInt(KEY_TARGET, 0);
        long measuredAt = preferences.getLong(KEY_TIMESTAMP, 0L);
        float averageFps = preferences.getFloat(KEY_AVG_FPS, 0f);
        float averageMs = preferences.getFloat(KEY_AVG_MS, 0f);
        float p50 = preferences.getFloat(KEY_P50, 0f);
        float p95 = preferences.getFloat(KEY_P95, 0f);
        float p99 = preferences.getFloat(KEY_P99, 0f);
        float min = preferences.getFloat(KEY_MIN, 0f);
        float max = preferences.getFloat(KEY_MAX, 0f);
        float stddev = preferences.getFloat(KEY_STDDEV, 0f);
        float stutterRate = preferences.getFloat(KEY_STUTTER_RATE, 0f);

        if (sampleCount < 2 || targetFps < 1 || targetFps > 240 || measuredAt <= 0L
                || !validPositive(averageFps) || !validPositive(averageMs)
                || !validPositive(p95) || !validNonNegative(p50) || !validNonNegative(p99)
                || !validNonNegative(min) || !validNonNegative(max)
                || !validNonNegative(stddev) || !validFraction(stutterRate)) {
            return null;
        }

        return new Report(sampleCount, targetFps, measuredAt, averageFps, averageMs,
                p50, p95, p99, min, max, stddev,
                preferences.getInt(KEY_STUTTER_COUNT, 0), stutterRate,
                preferences.getInt(KEY_SPIKES, 0), preferences.getInt(KEY_STALLS, 0));
    }

    private static boolean validPositive(double value) {
        return value > 0 && !Double.isNaN(value) && !Double.isInfinite(value);
    }

    private static boolean validNonNegative(double value) {
        return value >= 0 && !Double.isNaN(value) && !Double.isInfinite(value);
    }

    private static boolean validFraction(double value) {
        return value >= 0 && value <= 1 && !Double.isNaN(value) && !Double.isInfinite(value);
    }

    public static final class Report {
        public final int sampleCount;
        public final int targetFps;
        public final long measuredAtMillis;
        public final float averageFps;
        public final float averageFrameTimeMs;
        public final float p50FrameTimeMs;
        public final float p95FrameTimeMs;
        public final float p99FrameTimeMs;
        public final float minFrameTimeMs;
        public final float maxFrameTimeMs;
        public final float frameTimeStdDevMs;
        public final int stutterCount;
        public final float stutterRate;
        public final int spikeCount;
        public final int renderingStallCount;

        private Report(int sampleCount, int targetFps, long measuredAtMillis,
                       float averageFps, float averageFrameTimeMs, float p50FrameTimeMs,
                       float p95FrameTimeMs, float p99FrameTimeMs, float minFrameTimeMs,
                       float maxFrameTimeMs, float frameTimeStdDevMs, int stutterCount,
                       float stutterRate, int spikeCount, int renderingStallCount) {
            this.sampleCount = sampleCount;
            this.targetFps = targetFps;
            this.measuredAtMillis = measuredAtMillis;
            this.averageFps = averageFps;
            this.averageFrameTimeMs = averageFrameTimeMs;
            this.p50FrameTimeMs = p50FrameTimeMs;
            this.p95FrameTimeMs = p95FrameTimeMs;
            this.p99FrameTimeMs = p99FrameTimeMs;
            this.minFrameTimeMs = minFrameTimeMs;
            this.maxFrameTimeMs = maxFrameTimeMs;
            this.frameTimeStdDevMs = frameTimeStdDevMs;
            this.stutterCount = stutterCount;
            this.stutterRate = stutterRate;
            this.spikeCount = spikeCount;
            this.renderingStallCount = renderingStallCount;
        }
    }
}
