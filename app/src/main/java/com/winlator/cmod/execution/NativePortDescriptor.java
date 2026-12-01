package com.winlator.cmod.execution;

import java.util.regex.Pattern;

/**
 * Explicit association between a Windows library entry and an already-installed
 * Android build of the same game.
 *
 * This is user-declared metadata only: it does not verify the app's game identity or ABI,
 * convert a Windows executable, or download a port.
 */
public final class NativePortDescriptor {
    public static final String EXTRA_PACKAGE = "nxforge_native_port_package";
    public static final String EXTRA_KIND = "nxforge_native_port_kind";

    private static final Pattern PACKAGE_PATTERN = Pattern.compile(
            "^[A-Za-z][A-Za-z0-9_]*(?:\\.[A-Za-z][A-Za-z0-9_]*)+$");

    public enum Kind {
        ANDROID_NATIVE_PORT("ANDROID_NATIVE_PORT", "Android native port"),
        STATIC_RECOMPILED_ARM64("STATIC_RECOMPILED_ARM64", "Static-recompiled ARM64 build");

        public final String storedValue;
        public final String displayName;

        Kind(String storedValue, String displayName) {
            this.storedValue = storedValue;
            this.displayName = displayName;
        }

        public static Kind fromStoredValue(String value) {
            if (value == null) return null;
            for (Kind kind : values()) {
                if (kind.storedValue.equalsIgnoreCase(value.trim())) return kind;
            }
            return null;
        }
    }

    public final String packageName;
    public final Kind kind;

    private NativePortDescriptor(String packageName, Kind kind) {
        this.packageName = packageName;
        this.kind = kind;
    }

    public static NativePortDescriptor fromValues(String packageName, String kindValue) {
        if (!isValidPackageName(packageName)) return null;
        Kind kind = Kind.fromStoredValue(kindValue);
        if (kind == null) return null;
        return new NativePortDescriptor(packageName.trim(), kind);
    }

    public static boolean isValidPackageName(String packageName) {
        if (packageName == null) return false;
        String value = packageName.trim();
        return value.length() <= 255 && PACKAGE_PATTERN.matcher(value).matches();
    }

    public String getDisplayName() {
        return kind.displayName;
    }
}
