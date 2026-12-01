package com.winlator.cmod.maliforge.gx;

import com.winlator.cmod.box64.Box64Preset;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class GXRuntimePolicyTest {
    @Test public void fixedModesResolveToBox64Profiles() {
        assertEquals(Box64Preset.STABILITY,
                GXRuntimePolicy.resolveBox64Preset(GXGameProfile.Mode.ECO, null));
        assertEquals(Box64Preset.PERFORMANCE_STABILITY,
                GXRuntimePolicy.resolveBox64Preset(GXGameProfile.Mode.BALANCED, null));
        assertEquals(Box64Preset.PERFORMANCE,
                GXRuntimePolicy.resolveBox64Preset(GXGameProfile.Mode.PERFORMANCE, null));
        assertEquals(Box64Preset.COMPATIBILITY,
                GXRuntimePolicy.resolveBox64Preset(GXGameProfile.Mode.COMPATIBILITY, null));
    }

    @Test public void adaptiveUsesOnlySupportedRecommendationAndFallsBackBalanced() {
        assertEquals(Box64Preset.STABILITY,
                GXRuntimePolicy.resolveBox64Preset(GXGameProfile.Mode.ADAPTIVE, GXGameProfile.Mode.ECO));
        assertEquals(Box64Preset.PERFORMANCE,
                GXRuntimePolicy.resolveBox64Preset(GXGameProfile.Mode.ADAPTIVE, GXGameProfile.Mode.PERFORMANCE));
        assertEquals(Box64Preset.PERFORMANCE_STABILITY,
                GXRuntimePolicy.resolveBox64Preset(GXGameProfile.Mode.ADAPTIVE, GXGameProfile.Mode.CUSTOM));
        assertEquals(Box64Preset.PERFORMANCE_STABILITY,
                GXRuntimePolicy.resolveBox64Preset(GXGameProfile.Mode.ADAPTIVE, null));
    }

    @Test public void customOrUnsetProfileLeavesContainerChoiceUnchanged() {
        assertNull(GXRuntimePolicy.resolveBox64Preset(null, null));
        assertNull(GXRuntimePolicy.resolveBox64Preset(GXGameProfile.Mode.CUSTOM, null));
    }
}
