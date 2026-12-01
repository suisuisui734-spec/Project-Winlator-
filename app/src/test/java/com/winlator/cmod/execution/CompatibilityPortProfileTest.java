package com.winlator.cmod.execution;

import com.winlator.cmod.box64.Box64Preset;

import org.junit.Test;

import static org.junit.Assert.*;

public class CompatibilityPortProfileTest {
    @Test
    public void performanceProfileUsesPerformancePreset() {
        assertEquals(Box64Preset.PERFORMANCE,
                CompatibilityPortProfile.fromStoredValue("PERFORMANCE").box64Preset);
    }

    @Test
    public void balancedProfileUsesIntermediatePreset() {
        assertEquals(Box64Preset.INTERMEDIATE,
                CompatibilityPortProfile.fromStoredValue("BALANCED").box64Preset);
    }

    @Test
    public void compatibilityProfileUsesCompatibilityPreset() {
        assertEquals(Box64Preset.COMPATIBILITY,
                CompatibilityPortProfile.fromStoredValue("COMPATIBILITY").box64Preset);
    }

    @Test
    public void stabilityProfileUsesStabilityPreset() {
        assertEquals(Box64Preset.STABILITY,
                CompatibilityPortProfile.fromStoredValue("STABILITY").box64Preset);
    }

    @Test
    public void unknownProfileFallsBackToContainerDefaults() {
        CompatibilityPortProfile.Mode mode =
                CompatibilityPortProfile.fromStoredValue("not-a-profile");
        assertEquals(CompatibilityPortProfile.Mode.CONTAINER_DEFAULT, mode);
        assertNull(mode.box64Preset);
    }
}
