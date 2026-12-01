package com.winlator.cmod.execution;

import org.junit.Test;
import static org.junit.Assert.*;

import java.util.Arrays;
import java.util.Collections;

public class ExecutionRoutingTest {
    @Test
    public void mapsWindowsPeMachineTypes() {
        assertEquals(PEArchitectureParser.Architecture.X86,
                PEArchitectureParser.architectureForMachine(0x014c));
        assertEquals(PEArchitectureParser.Architecture.X86_64,
                PEArchitectureParser.architectureForMachine(0x8664));
        assertEquals(PEArchitectureParser.Architecture.ARM64,
                PEArchitectureParser.architectureForMachine(0xaa64));
        assertEquals(PEArchitectureParser.Architecture.ARM64EC,
                PEArchitectureParser.architectureForMachine(0xa641));
        assertEquals(PEArchitectureParser.Architecture.UNKNOWN,
                PEArchitectureParser.architectureForMachine(0xffff));
    }

    @Test
    public void x86RequiresExplicitWow64Runtime() {
        RuntimeSelector.RuntimePlan missing = RuntimeSelector.select(
                PEArchitectureParser.Architecture.X86, "FEXCore", false, false);
        assertFalse(missing.supported);
        assertEquals(RuntimeSelector.RuntimeKind.UNSUPPORTED, missing.runtime);

        RuntimeSelector.RuntimePlan available = RuntimeSelector.select(
                PEArchitectureParser.Architecture.X86, "FEXCore", true, false);
        assertTrue(available.supported);
        assertEquals(RuntimeSelector.RuntimeKind.WINE_WOW64, available.runtime);
    }

    @Test
    public void x64UsesConfiguredTranslatorAndWindowsCompatibility() {
        RuntimeSelector.RuntimePlan plan = RuntimeSelector.select(
                PEArchitectureParser.Architecture.X86_64, "Box64", false, false);
        assertTrue(plan.supported);
        assertEquals(RuntimeSelector.RuntimeKind.WINE_X86_64, plan.runtime);
        assertEquals("Box64", plan.emulator);
    }

    @Test
    public void arm64EcIsExcludedByNxforgeCompatibilityPolicy() {
        RuntimeSelector.RuntimePlan missing = RuntimeSelector.select(
                PEArchitectureParser.Architecture.ARM64EC, "Box64", false, false);
        assertFalse(missing.supported);
        assertEquals(RuntimeSelector.RuntimeKind.UNSUPPORTED, missing.runtime);

        RuntimeSelector.RuntimePlan filesPresent = RuntimeSelector.select(
                PEArchitectureParser.Architecture.ARM64EC, "Box64", false, true);
        assertFalse(filesPresent.supported);
        assertEquals(RuntimeSelector.RuntimeKind.UNSUPPORTED, filesPresent.runtime);
        assertTrue(filesPresent.reason.contains("excluded"));
    }

    @Test
    public void nativeArm64WindowsPeIsNotMislabelledAsAndroidNativeGame() {
        RuntimeSelector.RuntimePlan plan = RuntimeSelector.select(
                PEArchitectureParser.Architecture.ARM64, "FEXCore", true, true);
        assertFalse(plan.supported);
        assertEquals(RuntimeSelector.RuntimeKind.UNSUPPORTED, plan.runtime);
    }

    @Test
    public void detectsMultipleGraphicsAndInputDependencies() {
        DependencyDetector.Result result = DependencyDetector.detect(Arrays.asList(
                "D3D12.dll", "d3d11.dll", "XInput1_4.dll", "dinput8.dll",
                "vcruntime140.dll", "dsound.dll"));
        assertTrue(result.graphicsApis.contains(DependencyDetector.GraphicsApi.DIRECT3D12));
        assertTrue(result.graphicsApis.contains(DependencyDetector.GraphicsApi.DIRECT3D11));
        assertTrue(result.usesXInput);
        assertTrue(result.usesDirectInput);
        assertTrue(result.usesDirectSound);
        assertTrue(result.usesVisualCRuntime);
    }

    @Test
    public void unknownGraphicsImportsRemainUnknown() {
        DependencyDetector.Result result = DependencyDetector.detect(Collections.singletonList("kernel32.dll"));
        assertTrue(result.graphicsApis.contains(DependencyDetector.GraphicsApi.UNKNOWN));
    }
}
