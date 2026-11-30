package com.winlator.cmod.maliforge.gx;

import com.winlator.cmod.box64.Box64Preset;

/**
 * Resolves the per-game GX profile into the actual Box64 preset applied at launch.
 * This is a conservative software policy only: it never changes device clocks or voltage.
 */
public final class GXRuntimePolicy {
    private GXRuntimePolicy() {}

    public static String resolveBox64Preset(GXGameProfile.Mode mode,
                                           GXGameProfile.Mode adaptiveRecommendation) {
        if (mode == null || mode == GXGameProfile.Mode.CUSTOM) return null;
        if (mode == GXGameProfile.Mode.ADAPTIVE) {
            mode = isSupportedRecommendation(adaptiveRecommendation)
                    ? adaptiveRecommendation : GXGameProfile.Mode.BALANCED;
        }
        switch (mode) {
            case ECO:
                return Box64Preset.STABILITY;
            case PERFORMANCE:
                return Box64Preset.PERFORMANCE;
            case COMPATIBILITY:
                return Box64Preset.COMPATIBILITY;
            case BALANCED:
            default:
                return Box64Preset.PERFORMANCE_STABILITY;
        }
    }

    private static boolean isSupportedRecommendation(GXGameProfile.Mode mode) {
        return mode == GXGameProfile.Mode.ECO
                || mode == GXGameProfile.Mode.BALANCED
                || mode == GXGameProfile.Mode.PERFORMANCE
                || mode == GXGameProfile.Mode.COMPATIBILITY;
    }
}
