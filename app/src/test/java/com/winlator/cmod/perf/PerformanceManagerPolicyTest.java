package com.winlator.cmod.perf;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class PerformanceManagerPolicyTest {
    @Test
    public void leanModeSkipsOptionalBoosts() {
        assertTrue(PerformancePolicy.shouldSkipOptionalBoosts(true, false));
    }

    @Test
    public void thermalGuardSkipsOptionalBoostsWithoutLeanMode() {
        assertTrue(PerformancePolicy.shouldSkipOptionalBoosts(false, true));
    }

    @Test
    public void normalModeKeepsExistingOptionalBoostPolicy() {
        assertFalse(PerformancePolicy.shouldSkipOptionalBoosts(false, false));
    }

    @Test
    public void globalShortcutUsesSavedCoolProfile() {
        assertEquals("cool", PerformancePolicy.resolveProfile("global", "cool"));
    }

    @Test
    public void globalShortcutUsesSavedSustainedProfile() {
        assertEquals("sustained", PerformancePolicy.resolveProfile("global", "sustained"));
    }

    @Test
    public void explicitPerGameProfileOverridesGlobalProfile() {
        assertEquals("balanced", PerformancePolicy.resolveProfile("balanced", "cool"));
    }

    @Test
    public void customGlobalProfileKeepsManualSettingsInControl() {
        assertEquals("global", PerformancePolicy.resolveProfile("global", "global"));
    }
}
