package com.winlator.cmod.execution;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Selects only execution routes for which the caller has supplied explicit capability evidence.
 *
 * This class is a routing policy, not a binary recompiler or a process launcher. Native and
 * recompiled candidates must be discovered and verified by their respective providers before
 * they are passed here. Windows executables continue through the compatibility backend.
 */
public final class HybridExecutionRouter {
    public enum Route {
        NATIVE_ANDROID_PORT,
        STATIC_RECOMPILED_ARM64,
        STATIC_RECOMPILED_WITH_WINE,
        WINDOWS_COMPATIBILITY,
        UNSUPPORTED
    }

    private static final Pattern PACKAGE_NAME =
            Pattern.compile("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+");

    private HybridExecutionRouter() { }

    /** Evidence supplied by an Android package/port provider. */
    public static final class NativePortCandidate {
        public final String packageName;
        public final List<String> supportedAbis;
        public final int minAndroidApi;
        public final boolean packageInstalled;
        public final boolean manifestMatched;

        public NativePortCandidate(String packageName, List<String> supportedAbis,
                                   int minAndroidApi, boolean packageInstalled,
                                   boolean manifestMatched) {
            this.packageName = packageName == null ? "" : packageName.trim();
            this.supportedAbis = supportedAbis == null
                    ? Collections.<String>emptyList()
                    : Collections.unmodifiableList(new ArrayList<>(supportedAbis));
            this.minAndroidApi = Math.max(1, minAndroidApi);
            this.packageInstalled = packageInstalled;
            this.manifestMatched = manifestMatched;
        }

        private boolean isEligible(String hostAbi, int deviceApi) {
            return manifestMatched
                    && packageInstalled
                    && PACKAGE_NAME.matcher(packageName).matches()
                    && deviceApi >= minAndroidApi
                    && containsAbi(supportedAbis, hostAbi);
        }
    }

    /** Evidence for a game-specific, already-generated ARM64 recompilation artifact. */
    public static final class RecompiledCandidate {
        public final String artifactId;
        public final String abi;
        public final boolean artifactPresent;
        public final boolean manifestMatched;
        public final boolean sha256Verified;
        public final boolean requiresWindowsApi;

        public RecompiledCandidate(String artifactId, String abi, boolean artifactPresent,
                                   boolean manifestMatched, boolean sha256Verified,
                                   boolean requiresWindowsApi) {
            this.artifactId = artifactId == null ? "" : artifactId.trim();
            this.abi = abi == null ? "" : abi.trim();
            this.artifactPresent = artifactPresent;
            this.manifestMatched = manifestMatched;
            this.sha256Verified = sha256Verified;
            this.requiresWindowsApi = requiresWindowsApi;
        }

        private boolean isEligible(String hostAbi) {
            return !artifactId.isEmpty()
                    && artifactPresent
                    && manifestMatched
                    && sha256Verified
                    && equalsIgnoreCase(abi, hostAbi)
                    && equalsIgnoreCase(abi, "arm64-v8a");
        }
    }

    public static final class Request {
        public final PEArchitectureParser.Architecture windowsArchitecture;
        public final String configuredEmulator;
        public final boolean wineWow64Available;
        public final boolean arm64EcAvailable;
        public final boolean arm64WineApiAvailable;
        public final String hostAbi;
        public final int deviceApi;
        public final NativePortCandidate nativePort;
        public final RecompiledCandidate recompiledBuild;

        public Request(PEArchitectureParser.Architecture windowsArchitecture,
                       String configuredEmulator, boolean wineWow64Available,
                       boolean arm64EcAvailable, boolean arm64WineApiAvailable,
                       String hostAbi, int deviceApi, NativePortCandidate nativePort,
                       RecompiledCandidate recompiledBuild) {
            this.windowsArchitecture = windowsArchitecture;
            this.configuredEmulator = configuredEmulator;
            this.wineWow64Available = wineWow64Available;
            this.arm64EcAvailable = arm64EcAvailable;
            this.arm64WineApiAvailable = arm64WineApiAvailable;
            this.hostAbi = hostAbi == null ? "" : hostAbi.trim();
            this.deviceApi = Math.max(1, deviceApi);
            this.nativePort = nativePort;
            this.recompiledBuild = recompiledBuild;
        }
    }

    public static final class Decision {
        public final Route route;
        public final boolean supported;
        public final String reason;
        public final String nativePackageName;
        public final String recompiledArtifactId;
        public final RuntimeSelector.RuntimePlan compatibilityPlan;

        private Decision(Route route, boolean supported, String reason,
                         String nativePackageName, String recompiledArtifactId,
                         RuntimeSelector.RuntimePlan compatibilityPlan) {
            this.route = route;
            this.supported = supported;
            this.reason = reason == null ? "" : reason;
            this.nativePackageName = nativePackageName == null ? "" : nativePackageName;
            this.recompiledArtifactId = recompiledArtifactId == null ? "" : recompiledArtifactId;
            this.compatibilityPlan = compatibilityPlan;
        }

        private static Decision direct(Route route, String reason, String packageName,
                                       String artifactId) {
            return new Decision(route, true, reason, packageName, artifactId, null);
        }
    }

    public static Decision select(Request request) {
        if (request == null) {
            return new Decision(Route.UNSUPPORTED, false, "No execution request was supplied.",
                    "", "", null);
        }

        if (request.nativePort != null
                && request.nativePort.isEligible(request.hostAbi, request.deviceApi)) {
            return Decision.direct(Route.NATIVE_ANDROID_PORT,
                    "A matching Android game port is installed, its manifest matched, "
                            + "and the device ABI/API requirements are satisfied.",
                    request.nativePort.packageName, "");
        }

        if (request.recompiledBuild != null
                && request.recompiledBuild.isEligible(request.hostAbi)) {
            if (!request.recompiledBuild.requiresWindowsApi) {
                return Decision.direct(Route.STATIC_RECOMPILED_ARM64,
                        "A game-specific ARM64 artifact is present and its manifest and SHA-256 "
                                + "were verified. No Windows API runtime was declared.",
                        "", request.recompiledBuild.artifactId);
            }
            if (request.arm64WineApiAvailable) {
                return Decision.direct(Route.STATIC_RECOMPILED_WITH_WINE,
                        "The game-specific code is already ARM64, but its manifest requires "
                                + "the available ARM64 Windows API compatibility runtime.",
                        "", request.recompiledBuild.artifactId);
            }
        }

        RuntimeSelector.RuntimePlan compatibility = RuntimeSelector.select(
                request.windowsArchitecture, request.configuredEmulator,
                request.wineWow64Available, request.arm64EcAvailable);
        if (compatibility.supported) {
            String reason = "Use the Windows compatibility backend. "
                    + compatibility.reason;
            if (request.recompiledBuild != null
                    && request.recompiledBuild.isEligible(request.hostAbi)
                    && request.recompiledBuild.requiresWindowsApi
                    && !request.arm64WineApiAvailable) {
                reason += " The recompiled candidate was not selected because its required "
                        + "ARM64 Windows API runtime is unavailable.";
            }
            return new Decision(Route.WINDOWS_COMPATIBILITY, true, reason,
                    "", "", compatibility);
        }

        return new Decision(Route.UNSUPPORTED, false,
                "No verified native/recompiled candidate or compatible Windows runtime is available. "
                        + compatibility.reason,
                "", "", compatibility);
    }

    private static boolean containsAbi(List<String> abis, String expected) {
        if (abis == null || expected == null || expected.trim().isEmpty()) return false;
        for (String abi : abis) {
            if (equalsIgnoreCase(abi, expected)) return true;
        }
        return false;
    }

    private static boolean equalsIgnoreCase(String first, String second) {
        return first != null && second != null
                && first.trim().toLowerCase(Locale.ROOT)
                .equals(second.trim().toLowerCase(Locale.ROOT));
    }
}
