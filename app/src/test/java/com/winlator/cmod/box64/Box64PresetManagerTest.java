package com.winlator.cmod.box64;

import com.winlator.cmod.core.EnvVars;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class Box64PresetManagerTest {
    @Test
    public void performanceStabilityPresetUsesBalancedDynarecFlags() {
        EnvVars env = Box64PresetManager.getEnvVars(
                "BOX64", null, Box64Preset.PERFORMANCE_STABILITY);

        assertEquals("1", env.get("BOX64_DYNAREC"));
        assertEquals("1", env.get("BOX64_DYNAREC_SAFEFLAGS"));
        assertEquals("1", env.get("BOX64_DYNAREC_FASTNAN"));
        assertEquals("1", env.get("BOX64_DYNAREC_FASTROUND"));
        assertEquals("0", env.get("BOX64_DYNAREC_X87DOUBLE"));
        assertEquals("2", env.get("BOX64_DYNAREC_BIGBLOCK"));
        assertEquals("0", env.get("BOX64_DYNAREC_STRONGMEM"));
        assertEquals("128", env.get("BOX64_DYNAREC_FORWARD"));
        assertEquals("0", env.get("BOX64_DYNAREC_CALLRET"));
        assertEquals("0", env.get("BOX64_DYNAREC_ALIGNED_ATOMICS"));
        assertEquals("0", env.get("BOX64_DYNAREC_DIRTY"));
        assertEquals("1", env.get("BOX64_DYNAREC_WAIT"));
    }

    @Test
    public void performanceStabilityDoesNotForceRiskyCpuFlags() {
        EnvVars env = Box64PresetManager.getEnvVars(
                "BOX64", null, Box64Preset.PERFORMANCE_STABILITY);

        assertEquals("0", env.get("BOX64_DYNAREC_DIRTY"));
        assertEquals("0", env.get("BOX64_DYNAREC_ALIGNED_ATOMICS"));
        assertFalse(env.has("BOX64_AVX"));
        assertFalse(env.has("BOX64_MMAP32"));
        assertTrue(env.has("BOX64_DYNAREC_SAFEFLAGS"));
    }
}
