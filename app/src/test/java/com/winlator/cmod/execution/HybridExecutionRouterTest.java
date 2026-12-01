package com.winlator.cmod.execution;

import org.junit.Test;

import static org.junit.Assert.*;

public class HybridExecutionRouterTest {
    @Test
    public void installedNativePortIsPreferred() {
        NativePortDescriptor descriptor = NativePortDescriptor.fromValues(
                "com.example.game", NativePortDescriptor.Kind.ANDROID_NATIVE_PORT.storedValue);

        HybridExecutionRouter.Plan plan = HybridExecutionRouter.select(descriptor, true, true);

        assertEquals(HybridExecutionRouter.Route.NATIVE_ANDROID, plan.route);
        assertTrue(plan.supported);
        assertTrue(plan.reason.contains("com.example.game"));
    }

    @Test
    public void staticRecompiledArm64BuildUsesNativeRouteWhenLaunchable() {
        NativePortDescriptor descriptor = NativePortDescriptor.fromValues(
                "org.example.recompiled",
                NativePortDescriptor.Kind.STATIC_RECOMPILED_ARM64.storedValue);

        HybridExecutionRouter.Plan plan = HybridExecutionRouter.select(descriptor, true, true);

        assertEquals(HybridExecutionRouter.Route.NATIVE_ANDROID, plan.route);
    }

    @Test
    public void missingNativePortFallsBackToWindowsCompatibility() {
        NativePortDescriptor descriptor = NativePortDescriptor.fromValues(
                "com.example.game", NativePortDescriptor.Kind.ANDROID_NATIVE_PORT.storedValue);

        HybridExecutionRouter.Plan plan = HybridExecutionRouter.select(descriptor, false, true);

        assertEquals(HybridExecutionRouter.Route.WINDOWS_COMPATIBILITY, plan.route);
        assertTrue(plan.supported);
        assertTrue(plan.reason.contains("Falling back"));
    }

    @Test
    public void noNativePortUsesWindowsCompatibility() {
        HybridExecutionRouter.Plan plan = HybridExecutionRouter.select(null, false, true);
        assertEquals(HybridExecutionRouter.Route.WINDOWS_COMPATIBILITY, plan.route);
    }

    @Test
    public void noAvailableProviderIsUnsupported() {
        HybridExecutionRouter.Plan plan = HybridExecutionRouter.select(null, false, false);
        assertEquals(HybridExecutionRouter.Route.UNSUPPORTED, plan.route);
        assertFalse(plan.supported);
    }

    @Test
    public void packageNamesAreValidated() {
        assertTrue(NativePortDescriptor.isValidPackageName("com.example.game_64"));
        assertFalse(NativePortDescriptor.isValidPackageName("com.example;rm"));
        assertFalse(NativePortDescriptor.isValidPackageName("not-a-package"));
        assertFalse(NativePortDescriptor.isValidPackageName("com.example."));
    }
}
