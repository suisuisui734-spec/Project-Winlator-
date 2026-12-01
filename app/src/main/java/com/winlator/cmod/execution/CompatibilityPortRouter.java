package com.winlator.cmod.execution;

/**
 * Selects the existing Windows compatibility backend for a game shortcut.
 * Native package launch and static recompilation are intentionally not part of
 * this execution model.
 */
public final class CompatibilityPortRouter {
    public enum Route {
        COMPATIBILITY_PORT,
        UNSUPPORTED
    }

    public static final class Plan {
        public final Route route;
        public final boolean supported;
        public final String reason;

        private Plan(Route route, boolean supported, String reason) {
            this.route = route;
            this.supported = supported;
            this.reason = reason;
        }
    }

    private CompatibilityPortRouter() {}

    public static Plan select(boolean containerAvailable) {
        if (containerAvailable) {
            return new Plan(Route.COMPATIBILITY_PORT, true,
                    "Launch the original Windows executable through the configured Wine/Proton, "
                            + "Box64/FEX, and graphics compatibility components.");
        }
        return new Plan(Route.UNSUPPORTED, false,
                "This game shortcut has no container. Create or assign a Windows compatibility container first.");
    }
}
