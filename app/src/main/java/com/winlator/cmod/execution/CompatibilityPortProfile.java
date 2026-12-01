package com.winlator.cmod.execution;

import com.winlator.cmod.box64.Box64Preset;
import com.winlator.cmod.container.Shortcut;

/** Per-game Compatibility Engine mode and persisted launch feedback. */
public final class CompatibilityPortProfile {
    public static final String EXTRA_MODE = "nxforge_compatibility_port_profile";
    public static final String EXTRA_EFFECTIVE_MODE = "nxforge_effective_profile";
    public static final String EXTRA_EFFECTIVE_PRESET = "nxforge_effective_box64_preset";
    public static final String EXTRA_PRESET_SOURCE = "nxforge_profile_source";
    public static final String EXTRA_FALLBACK_PRESETS = "nxforge_fallback_presets";
    public static final String EXTRA_NEXT_FALLBACK_PRESET = "nxforge_next_fallback_preset";
    public static final String EXTRA_LAST_EXIT_STATUS = "nxforge_last_exit_status";
    public static final String EXTRA_LAST_EXIT_NOTE = "nxforge_last_exit_note";

    public enum Mode {
        AUTOMATIC("AUTOMATIC", "Automatic (detect per game)", null),
        CONTAINER_DEFAULT("CONTAINER_DEFAULT", "Use container defaults", null),
        PERFORMANCE("PERFORMANCE", "Performance (Box64 Performance)", Box64Preset.PERFORMANCE),
        BALANCED("BALANCED", "Balanced (Box64 Intermediate)", Box64Preset.INTERMEDIATE),
        COMPATIBILITY("COMPATIBILITY", "Compatibility (Box64 Compatibility)", Box64Preset.COMPATIBILITY),
        STABILITY("STABILITY", "Stability (Box64 Stability)", Box64Preset.STABILITY);

        public final String storedValue;
        public final String displayName;
        public final String box64Preset;

        Mode(String storedValue, String displayName, String box64Preset) {
            this.storedValue = storedValue;
            this.displayName = displayName;
            this.box64Preset = box64Preset;
        }
    }

    private CompatibilityPortProfile() {}

    public static Mode fromStoredValue(String value) {
        if (value != null) {
            for (Mode mode : Mode.values()) {
                if (mode.storedValue.equalsIgnoreCase(value.trim())) return mode;
            }
        }
        // New shortcuts use automatic per-game selection unless the user explicitly
        // selected container defaults or one of the manual profiles.
        return Mode.AUTOMATIC;
    }

    public static Mode fromBox64Preset(String preset) {
        if (Box64Preset.PERFORMANCE.equals(preset)) return Mode.PERFORMANCE;
        if (Box64Preset.INTERMEDIATE.equals(preset)) return Mode.BALANCED;
        if (Box64Preset.COMPATIBILITY.equals(preset)) return Mode.COMPATIBILITY;
        if (Box64Preset.STABILITY.equals(preset)) return Mode.STABILITY;
        return null;
    }

    public static void apply(Shortcut shortcut, Mode mode) {
        if (shortcut == null || mode == null) return;

        shortcut.putExtra(EXTRA_MODE, mode.storedValue);
        // A null value removes the override so container-default and automatic
        // profiles can be resolved at launch without leaving a stale manual preset.
        shortcut.putExtra("box64Preset", mode.box64Preset);
        shortcut.putExtra(EXTRA_EFFECTIVE_MODE, null);
        shortcut.putExtra(EXTRA_EFFECTIVE_PRESET, null);
        shortcut.putExtra(EXTRA_PRESET_SOURCE, "Pending next launch");
        shortcut.putExtra(EXTRA_FALLBACK_PRESETS, null);
        shortcut.putExtra(EXTRA_NEXT_FALLBACK_PRESET, null);
        shortcut.putExtra("nxforge_execution_route", "COMPATIBILITY_PORT");
        shortcut.putExtra("nxforge_execution_supported", "Configured");
        shortcut.putExtra("nxforge_execution_reason",
                mode == Mode.AUTOMATIC
                        ? "The Compatibility Engine will inspect the PE architecture and imports, then select a conservative Box64 preset."
                        : "The original Windows executable uses the existing Wine/Proton and CPU/graphics compatibility runtime. The selected profile controls the per-game Box64 preset.");
        shortcut.saveData();
    }

    /** Records the guest process result without assuming every non-zero code means a crash. */
    public static void recordRuntimeResult(Shortcut shortcut, int status) {
        if (shortcut == null) return;
        shortcut.putExtra(EXTRA_LAST_EXIT_STATUS, Integer.toString(status));
        if (status == 0) {
            shortcut.putExtra(EXTRA_NEXT_FALLBACK_PRESET, null);
            shortcut.putExtra(EXTRA_LAST_EXIT_NOTE, "The guest process returned exit code 0.");
        } else {
            String next = firstFallback(shortcut.getExtra(EXTRA_FALLBACK_PRESETS, ""));
            shortcut.putExtra(EXTRA_NEXT_FALLBACK_PRESET, next.isEmpty() ? null : next);
            shortcut.putExtra(EXTRA_LAST_EXIT_NOTE,
                    "The guest process returned non-zero exit code " + status
                            + ". This is a compatibility warning, not proof of a crash; a fallback is offered for manual testing.");
        }
        shortcut.saveData();
    }

    /** Applies the next proposed Box64 fallback only after the user chooses the menu action. */
    public static String applyNextFallback(Shortcut shortcut) {
        if (shortcut == null) return null;
        String preset = shortcut.getExtra(EXTRA_NEXT_FALLBACK_PRESET, "");
        Mode mode = fromBox64Preset(preset);
        if (mode == null) return null;

        apply(shortcut, mode);
        shortcut.putExtra(EXTRA_LAST_EXIT_NOTE, "Manually applied fallback profile: " + mode.displayName);
        shortcut.saveData();
        return mode.displayName;
    }

    private static String firstFallback(String csv) {
        if (csv == null || csv.trim().isEmpty()) return "";
        int separator = csv.indexOf(',');
        String value = (separator >= 0 ? csv.substring(0, separator) : csv).trim();
        return value;
    }
}
