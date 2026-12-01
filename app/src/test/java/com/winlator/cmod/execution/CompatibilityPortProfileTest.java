package com.winlator.cmod.execution;

import com.winlator.cmod.box64.Box64Preset;
import org.junit.Test;
import static org.junit.Assert.*;

public class CompatibilityPortProfileTest {
    @Test
    public void profilesResolveToSupportedBox64Presets() {
        assertEquals(Box64Preset.PERFORMANCE, CompatibilityPortProfile.fromStoredValue("PERFORMANCE").box64Preset);
        assertEquals(Box64Preset.INTERMEDIATE, CompatibilityPortProfile.fromStoredValue("BALANCED").box64Preset);
        assertEquals(Box64Preset.COMPATIBILITY, CompatibilityPortProfile.fromStoredValue("COMPATIBILITY").box64Preset);
        assertEquals(Box64Preset.STABILITY, CompatibilityPortProfile.fromStoredValue("STABILITY").box64Preset);
    }

    @Test
    public void missingOrUnknownModeDefaultsToAutomatic() {
        assertEquals(CompatibilityPortProfile.Mode.AUTOMATIC,
                CompatibilityPortProfile.fromStoredValue(null));
        assertEquals(CompatibilityPortProfile.Mode.AUTOMATIC,
                CompatibilityPortProfile.fromStoredValue("not-a-profile"));
    }

    @Test
    public void containerDefaultHasNoPerGamePresetOverride() {
        assertNull(CompatibilityPortProfile.Mode.CONTAINER_DEFAULT.box64Preset);
    }

    @Test
    public void fallbackPresetMapsBackToManualMode() {
        assertEquals(CompatibilityPortProfile.Mode.STABILITY,
                CompatibilityPortProfile.fromBox64Preset(Box64Preset.STABILITY));
        assertNull(CompatibilityPortProfile.fromBox64Preset("CUSTOM_PROFILE"));
    }
}
