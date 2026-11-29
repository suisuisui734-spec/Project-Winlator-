package com.winlator.cmod.core;

/**
 * Conservative, read-only identification of the MediaTek Helio G99/G100 target family.
 *
 * This class deliberately detects a hardware family only when both the MT6789 SoC
 * identifier (or an explicit Helio G99/G100 name) and a Mali-G57 renderer are reported.
 * It does not change CPU affinity, frequencies, drivers, or game settings.
 */
public final class HelioSocProfile {
    private HelioSocProfile() {}

    public static boolean isG99G100MaliTarget(
            String socModel, String hardware, String board, String product, String gpuRenderer) {
        boolean targetSoc = containsAny(
                socModel, hardware, board, product,
                "mt6789", "helio g99", "helio g100");
        boolean targetGpu = containsAny(gpuRenderer, "mali-g57", "mali g57");
        return targetSoc && targetGpu;
    }

    private static boolean containsAny(String value, String... tokens) {
        if (value == null || value.trim().isEmpty()) return false;
        String normalized = value.toLowerCase(java.util.Locale.ROOT);
        for (String token : tokens) {
            if (normalized.contains(token)) return true;
        }
        return false;
    }
}
