package com.winlator.cmod.maliforge.gx;

import android.app.ActivityManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.PowerManager;
import android.os.SystemClock;

import com.winlator.cmod.container.Shortcut;

/**
 * Per-game adaptive policy persistence.
 *
 * Recommendations use the WinlatorHUD guest-frame callback and Android thermal/memory state.
 * They are applied only as Android performance hints on the next launch; this class never
 * changes renderer settings, frame limits, CPU/GPU clocks or voltages, or thermal protections.
 */
public final class GXAdaptiveProfileStore {
    private static final String PREFERENCES = "maliforge_gx_adaptive_v1";
    private static final String KEY_RECOMMENDED_MODE = ".recommended_mode";
    private static final String KEY_REASON = ".reason";
    private static final String KEY_PENDING_MODE = ".pending_mode";
    private static final String KEY_PENDING_COUNT = ".pending_count";
    private static final String KEY_LAST_SUGGESTED = ".last_suggested";
    private static final String KEY_LAST_EVALUATION = ".last_evaluation";
    private static final int MIN_FRAME_SAMPLES = 30;

    private GXAdaptiveProfileStore() {}

    public static void observe(Context context, Shortcut shortcut, GXGameProfile profile,
                               GXFramePacingMonitor.Snapshot sample, int targetFps) {
        if (context == null || shortcut == null || shortcut.container == null || profile == null
                || profile.getMode() != GXGameProfile.Mode.ADAPTIVE) return;
        String key = buildKey(shortcut);
        if (key == null) return;

        Context appContext = context.getApplicationContext();
        if (appContext == null) appContext = context;
        SharedPreferences preferences = appContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE);

        GXGameProfile.Mode currentMode = readMode(
                preferences.getString(key + KEY_RECOMMENDED_MODE, GXGameProfile.Mode.BALANCED.name()),
                GXGameProfile.Mode.BALANCED);

        GXFramePacingAnalyzer.Status frameStatus = GXFramePacingAnalyzer.Status.UNKNOWN;
        if (sample != null && sample.hasSamples() && sample.sampleCount >= MIN_FRAME_SAMPLES) {
            frameStatus = new GXFramePacingAnalyzer().analyze(sample, targetFps).status;
        }

        GXAdaptiveProfileController controller = new GXAdaptiveProfileController();
        controller.restoreState(readControllerState(preferences, key));
        GXAdaptiveProfileController.Input input = new GXAdaptiveProfileController.Input(
                currentMode, frameStatus, readThermalState(appContext), readMemoryPressure(appContext),
                false, profile.isSafeMode(), false);

        long monotonicNow = SystemClock.elapsedRealtime();
        GXAdaptiveProfileController.Decision decision = controller.evaluate(input, monotonicNow);
        if (decision.state == GXAdaptiveProfileController.DecisionState.INVALID_TIME) {
            controller.reset();
            decision = controller.evaluate(input, monotonicNow);
        }

        GXAdaptiveProfileController.State state = controller.snapshotState();
        SharedPreferences.Editor editor = preferences.edit()
                .putString(key + KEY_PENDING_MODE,
                        state.pendingMode == null ? "" : state.pendingMode.name())
                .putInt(key + KEY_PENDING_COUNT, state.pendingCount)
                .putLong(key + KEY_LAST_SUGGESTED, state.lastSuggestedAtMillis)
                .putLong(key + KEY_LAST_EVALUATION, state.lastEvaluationAtMillis);

        if (decision.state == GXAdaptiveProfileController.DecisionState.SUGGESTED
                && isApplicableRecommendation(decision.recommendedMode)) {
            editor.putString(key + KEY_RECOMMENDED_MODE, decision.recommendedMode.name())
                    .putString(key + KEY_REASON, decision.reason == null ? "" : decision.reason);
        }
        editor.apply();
    }

    public static GXGameProfile.Mode loadRecommendedMode(Context context, Shortcut shortcut) {
        if (context == null || shortcut == null || shortcut.container == null) {
            return GXGameProfile.Mode.BALANCED;
        }
        String key = buildKey(shortcut);
        if (key == null) return GXGameProfile.Mode.BALANCED;
        Context appContext = context.getApplicationContext();
        if (appContext == null) appContext = context;
        SharedPreferences preferences = appContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE);
        return readMode(preferences.getString(key + KEY_RECOMMENDED_MODE, null),
                GXGameProfile.Mode.BALANCED);
    }

    public static String describeRecommendation(Context context, Shortcut shortcut) {
        if (context == null || shortcut == null || shortcut.container == null) {
            return "Adaptive recommendation is not available for this shortcut.";
        }
        String key = buildKey(shortcut);
        if (key == null) return "Adaptive recommendation is not available for this shortcut.";
        Context appContext = context.getApplicationContext();
        if (appContext == null) appContext = context;
        SharedPreferences preferences = appContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE);
        String modeValue = preferences.getString(key + KEY_RECOMMENDED_MODE, null);
        GXGameProfile.Mode mode = readMode(modeValue, GXGameProfile.Mode.BALANCED);
        String reason = preferences.getString(key + KEY_REASON, "");
        if (modeValue == null) {
            return "Next launch: BALANCED (safe default). No recommendation has been collected yet. "
                    + "Keep the Winlator FPS HUD enabled during gameplay so frame pacing can be measured.";
        }
        return "Next launch: " + mode.name() + ". "
                + (reason == null || reason.trim().isEmpty()
                    ? "Recommendation saved from the last measured session."
                    : reason);
    }

    public static void clear(Context context, Shortcut shortcut) {
        if (context == null || shortcut == null || shortcut.container == null) return;
        String key = buildKey(shortcut);
        if (key == null) return;
        Context appContext = context.getApplicationContext();
        if (appContext == null) appContext = context;
        SharedPreferences preferences = appContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE);
        preferences.edit()
                .remove(key + KEY_RECOMMENDED_MODE)
                .remove(key + KEY_REASON)
                .remove(key + KEY_PENDING_MODE)
                .remove(key + KEY_PENDING_COUNT)
                .remove(key + KEY_LAST_SUGGESTED)
                .remove(key + KEY_LAST_EVALUATION)
                .apply();
    }

    private static String buildKey(Shortcut shortcut) {
        String gameId = GXShortcutProfileDialog.buildGameId(shortcut);
        String profileKey = GXProfileStore.buildKey(shortcut.container.id, gameId);
        return profileKey == null ? null : "adaptive.v1." + profileKey;
    }

    private static GXAdaptiveProfileController.State readControllerState(
            SharedPreferences preferences, String key) {
        GXGameProfile.Mode pendingMode = null;
        String pendingValue = preferences.getString(key + KEY_PENDING_MODE, "");
        if (pendingValue != null && !pendingValue.isEmpty()) pendingMode = readMode(pendingValue, null);
        return new GXAdaptiveProfileController.State(
                pendingMode,
                preferences.getInt(key + KEY_PENDING_COUNT, 0),
                preferences.getLong(key + KEY_LAST_SUGGESTED, -1L),
                preferences.getLong(key + KEY_LAST_EVALUATION, -1L));
    }

    private static GXGameProfile.Mode readMode(String value, GXGameProfile.Mode fallback) {
        if (value == null) return fallback;
        try {
            GXGameProfile.Mode mode = GXGameProfile.Mode.valueOf(value);
            return isApplicableRecommendation(mode) ? mode : fallback;
        } catch (IllegalArgumentException exception) {
            return fallback;
        }
    }

    private static boolean isApplicableRecommendation(GXGameProfile.Mode mode) {
        return mode == GXGameProfile.Mode.ECO
                || mode == GXGameProfile.Mode.BALANCED
                || mode == GXGameProfile.Mode.PERFORMANCE
                || mode == GXGameProfile.Mode.COMPATIBILITY;
    }

    private static GXPerformanceAdvisor.ThermalState readThermalState(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return GXPerformanceAdvisor.ThermalState.UNKNOWN;
        }
        try {
            PowerManager powerManager = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
            if (powerManager == null) return GXPerformanceAdvisor.ThermalState.UNKNOWN;
            int status = powerManager.getCurrentThermalStatus();
            if (status >= PowerManager.THERMAL_STATUS_CRITICAL) return GXPerformanceAdvisor.ThermalState.CRITICAL;
            if (status >= PowerManager.THERMAL_STATUS_SEVERE) return GXPerformanceAdvisor.ThermalState.SEVERE;
            if (status >= PowerManager.THERMAL_STATUS_MODERATE) return GXPerformanceAdvisor.ThermalState.MODERATE;
            if (status >= PowerManager.THERMAL_STATUS_NONE) return GXPerformanceAdvisor.ThermalState.NORMAL;
        } catch (RuntimeException | LinkageError ignored) {
            // Missing device/API telemetry stays unknown rather than being inferred.
        }
        return GXPerformanceAdvisor.ThermalState.UNKNOWN;
    }

    private static double readMemoryPressure(Context context) {
        try {
            ActivityManager manager = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
            if (manager == null) return Double.NaN;
            ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
            manager.getMemoryInfo(info);
            if (info.totalMem <= 0L || info.availMem < 0L || info.availMem > info.totalMem) {
                return Double.NaN;
            }
            return Math.max(0.0, Math.min(1.0, 1.0 - info.availMem / (double) info.totalMem));
        } catch (RuntimeException | LinkageError ignored) {
            return Double.NaN;
        }
    }
}
