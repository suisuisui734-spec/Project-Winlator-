package com.winlator.cmod.execution;

import com.winlator.cmod.box64.Box64Preset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

/**
 * Resolves a per-game compatibility plan from read-only PE analysis and the
 * runtime that is actually installed. It only selects existing presets; it
 * does not rewrite the executable or silently change Wine/graphics runtimes.
 */
public final class CompatibilityEngine {
    public static final class Plan {
        public final boolean supported;
        public final String runtimeRoute;
        public final CompatibilityPortProfile.Mode requestedMode;
        public final CompatibilityPortProfile.Mode effectiveMode;
        public final String effectiveBox64Preset;
        public final String presetSource;
        public final boolean applyBox64Preset;
        public final String reason;
        public final List<String> fallbackPresets;

        private Plan(boolean supported, String runtimeRoute,
                     CompatibilityPortProfile.Mode requestedMode,
                     CompatibilityPortProfile.Mode effectiveMode,
                     String effectiveBox64Preset, String presetSource,
                     boolean applyBox64Preset, String reason, List<String> fallbackPresets) {
            this.supported = supported;
            this.runtimeRoute = runtimeRoute;
            this.requestedMode = requestedMode;
            this.effectiveMode = effectiveMode;
            this.effectiveBox64Preset = effectiveBox64Preset;
            this.presetSource = presetSource;
            this.applyBox64Preset = applyBox64Preset;
            this.reason = reason;
            this.fallbackPresets = Collections.unmodifiableList(new ArrayList<>(fallbackPresets));
        }

        public String fallbackPresetsAsString() {
            StringBuilder result = new StringBuilder();
            for (String preset : fallbackPresets) {
                if (result.length() > 0) result.append(',');
                result.append(preset);
            }
            return result.toString();
        }
    }

    private CompatibilityEngine() {}

    public static Plan resolve(PEArchitectureParser.Architecture architecture,
                               Set<DependencyDetector.GraphicsApi> graphicsApis,
                               RuntimeSelector.RuntimePlan runtime,
                               CompatibilityPortProfile.Mode requestedMode,
                               String containerBox64Preset) {
        CompatibilityPortProfile.Mode requested = requestedMode == null
                ? CompatibilityPortProfile.Mode.AUTOMATIC : requestedMode;
        String route = runtime == null ? RuntimeSelector.RuntimeKind.UNSUPPORTED.name()
                : runtime.runtime.name();

        if (runtime == null || !runtime.supported) {
            String reason = runtime == null
                    ? "Runtime analysis is unavailable; existing container settings were left unchanged."
                    : runtime.reason + " Existing container settings were left unchanged.";
            return new Plan(false, route, requested, requested, containerBox64Preset,
                    "No automatic change", false, reason, Collections.<String>emptyList());
        }

        if (requested == CompatibilityPortProfile.Mode.CONTAINER_DEFAULT) {
            String inherited = hasText(containerBox64Preset)
                    ? containerBox64Preset : Box64Preset.COMPATIBILITY;
            return new Plan(true, route, requested, requested, inherited,
                    "Container setting (inherited)", false,
                    "The game inherits the container Box64 preset. NXFORGE does not write a per-game override.",
                    fallbackFor(inherited));
        }

        CompatibilityPortProfile.Mode effective = requested;
        String source = "User-selected profile";
        if (requested == CompatibilityPortProfile.Mode.AUTOMATIC) {
            effective = recommendProfile(architecture, graphicsApis);
            source = "Automatic PE/import rules";
        }

        String preset = effective.box64Preset;
        if (!hasText(preset)) preset = Box64Preset.COMPATIBILITY;
        String reason = buildReason(architecture, graphicsApis, effective, source);
        return new Plan(true, route, requested, effective, preset, source, true,
                reason, fallbackFor(preset));
    }

    private static CompatibilityPortProfile.Mode recommendProfile(
            PEArchitectureParser.Architecture architecture,
            Set<DependencyDetector.GraphicsApi> graphicsApis) {
        boolean legacyGraphics = contains(graphicsApis, DependencyDetector.GraphicsApi.DIRECTDRAW)
                || contains(graphicsApis, DependencyDetector.GraphicsApi.DIRECT3D8)
                || contains(graphicsApis, DependencyDetector.GraphicsApi.DIRECT3D9);
        if (architecture == PEArchitectureParser.Architecture.X86 || legacyGraphics) {
            return CompatibilityPortProfile.Mode.COMPATIBILITY;
        }
        // Balanced is the conservative default for x86_64 and unclassified imports.
        // Performance is deliberately not auto-selected because the game workload
        // and thermal headroom cannot be inferred reliably from PE imports alone.
        return CompatibilityPortProfile.Mode.BALANCED;
    }

    private static boolean contains(Set<DependencyDetector.GraphicsApi> apis,
                                    DependencyDetector.GraphicsApi expected) {
        return apis != null && apis.contains(expected);
    }

    private static String buildReason(PEArchitectureParser.Architecture architecture,
                                      Set<DependencyDetector.GraphicsApi> apis,
                                      CompatibilityPortProfile.Mode mode, String source) {
        return source + " selected " + mode.displayName + " for PE architecture "
                + (architecture == null ? "UNKNOWN" : architecture.name())
                + " and detected graphics imports " + (apis == null ? "[]" : apis.toString())
                + ". This is a conservative starting point, not a measured FPS optimization.";
    }

    private static List<String> fallbackFor(String primary) {
        ArrayList<String> values = new ArrayList<>();
        if (Box64Preset.PERFORMANCE.equals(primary)) {
            values.add(Box64Preset.INTERMEDIATE);
            values.add(Box64Preset.COMPATIBILITY);
            values.add(Box64Preset.STABILITY);
        } else if (Box64Preset.INTERMEDIATE.equals(primary)) {
            values.add(Box64Preset.COMPATIBILITY);
            values.add(Box64Preset.STABILITY);
        } else if (Box64Preset.COMPATIBILITY.equals(primary)) {
            values.add(Box64Preset.STABILITY);
            values.add(Box64Preset.INTERMEDIATE);
        } else if (Box64Preset.STABILITY.equals(primary)) {
            values.add(Box64Preset.COMPATIBILITY);
            values.add(Box64Preset.INTERMEDIATE);
        } else {
            // Custom or future container presets retain their primary setting;
            // only offer known, supported presets as manual alternatives.
            values.add(Box64Preset.COMPATIBILITY);
            values.add(Box64Preset.STABILITY);
        }
        return values;
    }

    private static boolean hasText(String value) {
        return value != null && !value.trim().isEmpty();
    }
}
