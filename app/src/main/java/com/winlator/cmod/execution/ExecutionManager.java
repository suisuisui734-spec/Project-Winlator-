package com.winlator.cmod.execution;

import java.io.File;
import java.io.IOException;

/** Coordinates PE analysis and conservative runtime planning without changing container settings. */
public final class ExecutionManager {
    public static final class Analysis {
        public final SmartExeDetector.ExecutableProfile executable;
        public final RuntimeSelector.RuntimePlan runtime;

        private Analysis(SmartExeDetector.ExecutableProfile executable, RuntimeSelector.RuntimePlan runtime) {
            this.executable = executable;
            this.runtime = runtime;
        }

        public String getSummary() {
            return executable.getSummary() + "\nRuntime: " + runtime.runtime
                    + " (" + runtime.emulator + ")\n" + runtime.reason;
        }
    }

    public static final class HybridAnalysis {
        public final SmartExeDetector.ExecutableProfile executable;
        public final HybridExecutionRouter.Decision decision;

        private HybridAnalysis(SmartExeDetector.ExecutableProfile executable,
                               HybridExecutionRouter.Decision decision) {
            this.executable = executable;
            this.decision = decision;
        }

        public String getSummary() {
            return executable.getSummary() + "\nHybrid route: " + decision.route
                    + "\n" + decision.reason;
        }
    }

    private ExecutionManager() {}

    public static Analysis analyze(File executable, String configuredEmulator,
                                   boolean wineWow64Available, boolean arm64EcAvailable) throws IOException {
        SmartExeDetector.ExecutableProfile profile = SmartExeDetector.inspect(executable);
        RuntimeSelector.RuntimePlan plan = RuntimeSelector.select(
                profile.pe.architecture, configuredEmulator, wineWow64Available, arm64EcAvailable);
        return new Analysis(profile, plan);
    }

    /**
     * Runs the existing bounded PE preflight and feeds its architecture into the hybrid router.
     * Candidate objects must only be supplied by providers that already checked package/build
     * identity, installation state, ABI/API requirements, and artifact integrity.
     */
    public static HybridAnalysis analyzeHybrid(
            File executable,
            String configuredEmulator,
            boolean wineWow64Available,
            boolean arm64EcAvailable,
            boolean arm64WineApiAvailable,
            String hostAbi,
            int deviceApi,
            HybridExecutionRouter.NativePortCandidate nativePort,
            HybridExecutionRouter.RecompiledCandidate recompiledBuild) throws IOException {
        SmartExeDetector.ExecutableProfile profile = SmartExeDetector.inspect(executable);
        HybridExecutionRouter.Decision decision = planHybrid(
                profile.pe.architecture, configuredEmulator, wineWow64Available,
                arm64EcAvailable, arm64WineApiAvailable, hostAbi, deviceApi,
                nativePort, recompiledBuild);
        return new HybridAnalysis(profile, decision);
    }

    /** Pure routing entry point for callers that already completed PE architecture preflight. */
    public static HybridExecutionRouter.Decision planHybrid(
            PEArchitectureParser.Architecture windowsArchitecture,
            String configuredEmulator,
            boolean wineWow64Available,
            boolean arm64EcAvailable,
            boolean arm64WineApiAvailable,
            String hostAbi,
            int deviceApi,
            HybridExecutionRouter.NativePortCandidate nativePort,
            HybridExecutionRouter.RecompiledCandidate recompiledBuild) {
        return HybridExecutionRouter.select(new HybridExecutionRouter.Request(
                windowsArchitecture, configuredEmulator, wineWow64Available,
                arm64EcAvailable, arm64WineApiAvailable, hostAbi, deviceApi,
                nativePort, recompiledBuild));
    }
}
