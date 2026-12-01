package com.winlator.cmod.execution;

/**
 * Chooses between a verified installed Android game build and the existing
 * Windows compatibility path. Native is preferred only when the user explicitly
 * linked a valid port and Android can resolve its launcher activity.
 */
public final class HybridExecutionRouter {
    public enum Route {
        NATIVE_ANDROID,
        WINDOWS_COMPATIBILITY,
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

    private HybridExecutionRouter() {}

    public static Plan select(NativePortDescriptor nativePort,
                              boolean nativePackageLaunchable,
                              boolean windowsCompatibilityAvailable) {
        if (nativePort != null && nativePackageLaunchable) {
            return new Plan(Route.NATIVE_ANDROID, true,
                    nativePort.getDisplayName() + " is installed and launchable as "
                            + nativePort.packageName + ". Windows translation is not used for this launch.");
        }

        if (windowsCompatibilityAvailable) {
            if (nativePort != null) {
                return new Plan(Route.WINDOWS_COMPATIBILITY, true,
                        "The linked Android port is not installed or has no launcher activity. "
                                + "Falling back to the existing Windows compatibility runtime.");
            }
            return new Plan(Route.WINDOWS_COMPATIBILITY, true,
                    "No Android native port is linked. Use the existing Windows compatibility runtime.");
        }

        if (nativePort != null) {
            return new Plan(Route.UNSUPPORTED, false,
                    "The linked Android port is not launchable and no Windows compatibility profile is available.");
        }
        return new Plan(Route.UNSUPPORTED, false,
                "No launchable Android port or Windows compatibility profile is available.");
    }
}
