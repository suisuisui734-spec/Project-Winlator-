package com.winlator.cmod.execution;

import org.junit.Test;
import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class ExecutionManagerHybridRoutingTest {
    @Test
    public void preflightRouterPrefersValidatedNativePort() {
        HybridExecutionRouter.NativePortCandidate nativePort =
                new HybridExecutionRouter.NativePortCandidate(
                        "com.example.game", Collections.singletonList("arm64-v8a"),
                        26, true, true);
        HybridExecutionRouter.Decision decision = ExecutionManager.planHybrid(
                PEArchitectureParser.Architecture.X86_64, "Box64",
                false, false, false, "arm64-v8a", 34, nativePort, null);
        assertEquals(HybridExecutionRouter.Route.NATIVE_ANDROID_PORT, decision.route);
    }

    @Test
    public void preflightKeepsWindowsCompatibilityAsFallback() {
        HybridExecutionRouter.Decision decision = ExecutionManager.planHybrid(
                PEArchitectureParser.Architecture.X86_64, "Box64",
                false, false, false, "arm64-v8a", 34, null, null);
        assertEquals(HybridExecutionRouter.Route.WINDOWS_COMPATIBILITY, decision.route);
        assertTrue(decision.reason.contains("Windows compatibility backend"));
    }

    @Test
    public void noCandidateNeverTurnsArm64WindowsPeIntoAndroidPort() {
        HybridExecutionRouter.Decision decision = ExecutionManager.planHybrid(
                PEArchitectureParser.Architecture.ARM64, "Box64",
                false, false, false, "arm64-v8a", 34, null, null);
        assertEquals(HybridExecutionRouter.Route.UNSUPPORTED, decision.route);
    }
}
