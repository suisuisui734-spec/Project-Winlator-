package com.winlator.cmod.perf;

/**
 * Pure policy decisions for optional performance hooks.
 * Kept free of Android framework types so it can be unit-tested on the JVM.
 */
public final class PerformancePolicy {
    private PerformancePolicy() {}

    public static boolean shouldSkipOptionalBoosts(boolean leanMode, boolean thermalThrottled) {
        return leanMode || thermalThrottled;
    }

    /**
     * Resolves a session profile without allowing a per-game choice to be overwritten
     * by the global preference. "global" or an unknown value falls back to the saved
     * global profile; "global" remains the result for custom/manual settings.
     */
    public static String resolveProfile(String requestedProfile, String savedGlobalProfile) {
        if (isSessionProfile(requestedProfile)) return requestedProfile;
        if (isSessionProfile(savedGlobalProfile)) return savedGlobalProfile;
        return "global";
    }

    private static boolean isSessionProfile(String profile) {
        return "cool".equals(profile) || "balanced".equals(profile)
                || "sustained".equals(profile);
    }
}
