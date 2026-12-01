package com.winlator.cmod.execution;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.*;

public class HybridExecutionRouterTest {
    private static HybridExecutionRouter.Request request(
            PEArchitectureParser.Architecture architecture,
            HybridExecutionRouter.NativePortCandidate nativePort,
            HybridExecutionRouter.RecompiledCandidate recompiled,
            boolean arm64WineApiAvailable, boolean wow64Available, boolean arm64EcAvailable) {
        return new HybridExecutionRouter.Request(architecture, "Box64", wow64Available,
                arm64EcAvailable, arm64WineApiAvailable, "arm64-v8a", 34,
                nativePort, recompiled);
    }

    @Test
    public void installedMatchingNativePortHasHighestPriority() {
        HybridExecutionRouter.NativePortCandidate port =
                new HybridExecutionRouter.NativePortCandidate("com.example.mygame",
                        Arrays.asList("arm64-v8a"), 26, true, true);
        HybridExecutionRouter.Decision decision = HybridExecutionRouter.select(
                request(PEArchitectureParser.Architecture.X86_64, port, null,
                        false, false, false));
        assertEquals(HybridExecutionRouter.Route.NATIVE_ANDROID_PORT, decision.route);
        assertTrue(decision.supported);
        assertEquals("com.example.mygame", decision.nativePackageName);
        assertNull(decision.compatibilityPlan);
    }

    @Test
    public void nativePortRequiresInstalledPackageManifestAbiAndApi() {
        HybridExecutionRouter.NativePortCandidate notInstalled =
                new HybridExecutionRouter.NativePortCandidate("com.example.mygame",
                        Collections.singletonList("arm64-v8a"), 26, false, true);
        HybridExecutionRouter.Decision decision = HybridExecutionRouter.select(
                request(PEArchitectureParser.Architecture.X86_64, notInstalled, null,
                        false, false, false));
        assertEquals(HybridExecutionRouter.Route.WINDOWS_COMPATIBILITY, decision.route);
        assertEquals(RuntimeSelector.RuntimeKind.WINE_X86_64,
                decision.compatibilityPlan.runtime);

        HybridExecutionRouter.NativePortCandidate wrongAbi =
                new HybridExecutionRouter.NativePortCandidate("com.example.mygame",
                        Collections.singletonList("x86_64"), 26, true, true);
        decision = HybridExecutionRouter.select(request(
                PEArchitectureParser.Architecture.X86_64, wrongAbi, null,
                false, false, false));
        assertEquals(HybridExecutionRouter.Route.WINDOWS_COMPATIBILITY, decision.route);
    }

    @Test
    public void staticRecompiledArm64RequiresManifestAndVerifiedHash() {
        HybridExecutionRouter.RecompiledCandidate candidate =
                new HybridExecutionRouter.RecompiledCandidate("sample-arm64-build",
                        "arm64-v8a", true, true, true, false);
        HybridExecutionRouter.Decision decision = HybridExecutionRouter.select(
                request(PEArchitectureParser.Architecture.X86_64, null, candidate,
                        false, false, false));
        assertEquals(HybridExecutionRouter.Route.STATIC_RECOMPILED_ARM64, decision.route);
        assertTrue(decision.supported);
        assertEquals("sample-arm64-build", decision.recompiledArtifactId);

        HybridExecutionRouter.RecompiledCandidate unverified =
                new HybridExecutionRouter.RecompiledCandidate("unverified-build",
                        "arm64-v8a", true, true, false, false);
        decision = HybridExecutionRouter.select(request(
                PEArchitectureParser.Architecture.X86_64, null, unverified,
                false, false, false));
        assertEquals(HybridExecutionRouter.Route.WINDOWS_COMPATIBILITY, decision.route);
    }

    @Test
    public void staticRecompiledBuildCanRetainWindowsApiCompatibility() {
        HybridExecutionRouter.RecompiledCandidate candidate =
                new HybridExecutionRouter.RecompiledCandidate("game-recompiled",
                        "arm64-v8a", true, true, true, true);
        HybridExecutionRouter.Decision withWine = HybridExecutionRouter.select(
                request(PEArchitectureParser.Architecture.X86_64, null, candidate,
                        true, false, false));
        assertEquals(HybridExecutionRouter.Route.STATIC_RECOMPILED_WITH_WINE, withWine.route);

        HybridExecutionRouter.Decision withoutWine = HybridExecutionRouter.select(
                request(PEArchitectureParser.Architecture.X86_64, null, candidate,
                        false, false, false));
        assertEquals(HybridExecutionRouter.Route.WINDOWS_COMPATIBILITY, withoutWine.route);
        assertTrue(withoutWine.reason.contains("ARM64 Windows API runtime is unavailable"));
    }

    @Test
    public void windowsCompatibilityRemainsFallbackAndHonorsWow64Requirement() {
        HybridExecutionRouter.Decision x64 = HybridExecutionRouter.select(
                request(PEArchitectureParser.Architecture.X86_64, null, null,
                        false, false, false));
        assertEquals(HybridExecutionRouter.Route.WINDOWS_COMPATIBILITY, x64.route);
        assertEquals("Box64", x64.compatibilityPlan.emulator);

        HybridExecutionRouter.Decision x86Unsupported = HybridExecutionRouter.select(
                request(PEArchitectureParser.Architecture.X86, null, null,
                        false, false, false));
        assertEquals(HybridExecutionRouter.Route.UNSUPPORTED, x86Unsupported.route);

        HybridExecutionRouter.Decision x86Supported = HybridExecutionRouter.select(
                request(PEArchitectureParser.Architecture.X86, null, null,
                        false, true, false));
        assertEquals(HybridExecutionRouter.Route.WINDOWS_COMPATIBILITY, x86Supported.route);
        assertEquals(RuntimeSelector.RuntimeKind.WINE_WOW64,
                x86Supported.compatibilityPlan.runtime);
    }

    @Test
    public void arm64EcIsAlwaysExcludedFromTheSelectedPolicy() {
        HybridExecutionRouter.Decision disabled = HybridExecutionRouter.select(
                request(PEArchitectureParser.Architecture.ARM64EC, null, null,
                        false, false, false));
        assertEquals(HybridExecutionRouter.Route.UNSUPPORTED, disabled.route);
        assertFalse(disabled.supported);

        HybridExecutionRouter.Decision legacyCapabilityFlagSet = HybridExecutionRouter.select(
                request(PEArchitectureParser.Architecture.ARM64EC, null, null,
                        false, false, true));
        assertEquals(HybridExecutionRouter.Route.UNSUPPORTED, legacyCapabilityFlagSet.route);
        assertFalse(legacyCapabilityFlagSet.supported);
        assertEquals(RuntimeSelector.RuntimeKind.UNSUPPORTED,
                legacyCapabilityFlagSet.compatibilityPlan.runtime);
    }

    @Test
    public void invalidNativePackageNameCannotBeSelected() {
        HybridExecutionRouter.NativePortCandidate invalid =
                new HybridExecutionRouter.NativePortCandidate("not a package name",
                        Collections.singletonList("arm64-v8a"), 26, true, true);
        HybridExecutionRouter.Decision decision = HybridExecutionRouter.select(
                request(PEArchitectureParser.Architecture.X86_64, invalid, null,
                        false, false, false));
        assertEquals(HybridExecutionRouter.Route.WINDOWS_COMPATIBILITY, decision.route);
    }
}
