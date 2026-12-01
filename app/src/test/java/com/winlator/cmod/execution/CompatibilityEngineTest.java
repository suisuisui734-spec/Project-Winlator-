package com.winlator.cmod.execution;

import com.winlator.cmod.box64.Box64Preset;
import org.junit.Test;
import java.util.Collections;
import java.util.EnumSet;
import static org.junit.Assert.*;

public class CompatibilityEngineTest {
    @Test
    public void automaticUsesCompatibilityForLegacyX86AndDirect3D9() {
        RuntimeSelector.RuntimePlan runtime = RuntimeSelector.select(
                PEArchitectureParser.Architecture.X86, "Box64", true, false);
        CompatibilityEngine.Plan plan = CompatibilityEngine.resolve(
                PEArchitectureParser.Architecture.X86,
                EnumSet.of(DependencyDetector.GraphicsApi.DIRECT3D9),
                runtime, CompatibilityPortProfile.Mode.AUTOMATIC, Box64Preset.INTERMEDIATE);

        assertTrue(plan.supported);
        assertEquals(Box64Preset.COMPATIBILITY, plan.effectiveBox64Preset);
        assertTrue(plan.applyBox64Preset);
        assertEquals(Box64Preset.STABILITY, plan.fallbackPresets.get(0));
    }

    @Test
    public void automaticUsesBalancedForModernX64Imports() {
        RuntimeSelector.RuntimePlan runtime = RuntimeSelector.select(
                PEArchitectureParser.Architecture.X86_64, "Box64", false, false);
        CompatibilityEngine.Plan plan = CompatibilityEngine.resolve(
                PEArchitectureParser.Architecture.X86_64,
                EnumSet.of(DependencyDetector.GraphicsApi.DIRECT3D11),
                runtime, CompatibilityPortProfile.Mode.AUTOMATIC, Box64Preset.STABILITY);

        assertTrue(plan.supported);
        assertEquals(Box64Preset.INTERMEDIATE, plan.effectiveBox64Preset);
        assertEquals("Automatic PE/import rules", plan.presetSource);
    }

    @Test
    public void manualProfileOverridesAutomaticRecommendation() {
        RuntimeSelector.RuntimePlan runtime = RuntimeSelector.select(
                PEArchitectureParser.Architecture.X86_64, "Box64", false, false);
        CompatibilityEngine.Plan plan = CompatibilityEngine.resolve(
                PEArchitectureParser.Architecture.X86_64,
                Collections.singleton(DependencyDetector.GraphicsApi.DIRECT3D11),
                runtime, CompatibilityPortProfile.Mode.PERFORMANCE, Box64Preset.INTERMEDIATE);

        assertEquals(Box64Preset.PERFORMANCE, plan.effectiveBox64Preset);
        assertEquals(Box64Preset.INTERMEDIATE, plan.fallbackPresets.get(0));
        assertEquals("User-selected profile", plan.presetSource);
    }

    @Test
    public void containerDefaultDoesNotWritePerGameOverride() {
        RuntimeSelector.RuntimePlan runtime = RuntimeSelector.select(
                PEArchitectureParser.Architecture.X86_64, "Box64", false, false);
        CompatibilityEngine.Plan plan = CompatibilityEngine.resolve(
                PEArchitectureParser.Architecture.X86_64,
                Collections.<DependencyDetector.GraphicsApi>emptySet(),
                runtime, CompatibilityPortProfile.Mode.CONTAINER_DEFAULT, Box64Preset.STABILITY);

        assertTrue(plan.supported);
        assertFalse(plan.applyBox64Preset);
        assertEquals(Box64Preset.STABILITY, plan.effectiveBox64Preset);
    }

    @Test
    public void unsupportedRuntimeDoesNotApplyAnAutomaticPreset() {
        RuntimeSelector.RuntimePlan runtime = RuntimeSelector.select(
                PEArchitectureParser.Architecture.X86, "Box64", false, false);
        CompatibilityEngine.Plan plan = CompatibilityEngine.resolve(
                PEArchitectureParser.Architecture.X86,
                Collections.singleton(DependencyDetector.GraphicsApi.DIRECTDRAW),
                runtime, CompatibilityPortProfile.Mode.AUTOMATIC, Box64Preset.PERFORMANCE);

        assertFalse(plan.supported);
        assertFalse(plan.applyBox64Preset);
        assertTrue(plan.fallbackPresets.isEmpty());
    }
}
