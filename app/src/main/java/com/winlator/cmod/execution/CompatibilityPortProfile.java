package com.winlator.cmod.execution;

import com.winlator.cmod.box64.Box64Preset;
import com.winlator.cmod.container.Shortcut;

/**
 * Per-game settings for the Windows Compatibility Port execution path.
 *
 * This is a launch profile, not a binary recompiler or an Android-native game port.
 * The runtime consumes the saved Box64 preset when it starts the Windows executable.
 */
public final class CompatibilityPortProfile {
    public static final String EXTRA_MODE = "nxforge_compatibility_port_profile";

    public enum Mode {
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
        return Mode.CONTAINER_DEFAULT;
    }

    /**
     * Saves only settings understood by the current launcher. XServerDisplayActivity
     * reads the per-shortcut "box64Preset" value and passes it to the guest launcher.
     */
    public static void apply(Shortcut shortcut, Mode mode) {
        if (shortcut == null || mode == null) return;

        shortcut.putExtra(EXTRA_MODE, mode.storedValue);
        shortcut.putExtra("box64Preset", mode.box64Preset);
        shortcut.putExtra("nxforge_execution_route", "COMPATIBILITY_PORT");
        shortcut.putExtra("nxforge_execution_supported", "Configured");
        shortcut.putExtra("nxforge_execution_reason",
                "The original Windows executable uses the existing Wine/Proton and CPU/graphics compatibility runtime. "
                        + "The selected profile controls the per-game Box64 preset only.");
        shortcut.saveData();
    }
}
