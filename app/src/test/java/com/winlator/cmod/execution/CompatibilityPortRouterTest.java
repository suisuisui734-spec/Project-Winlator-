package com.winlator.cmod.execution;

import org.junit.Test;

import static org.junit.Assert.*;

public class CompatibilityPortRouterTest {
    @Test
    public void shortcutWithContainerUsesCompatibilityPort() {
        CompatibilityPortRouter.Plan plan = CompatibilityPortRouter.select(true);
        assertEquals(CompatibilityPortRouter.Route.COMPATIBILITY_PORT, plan.route);
        assertTrue(plan.supported);
        assertTrue(plan.reason.contains("Wine/Proton"));
    }

    @Test
    public void shortcutWithoutContainerIsUnsupported() {
        CompatibilityPortRouter.Plan plan = CompatibilityPortRouter.select(false);
        assertEquals(CompatibilityPortRouter.Route.UNSUPPORTED, plan.route);
        assertFalse(plan.supported);
        assertTrue(plan.reason.contains("no container"));
    }
}
