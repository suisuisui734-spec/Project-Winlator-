package com.winlator.cmod.graphics;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Applies a small set of portable Unreal Engine SystemSettings console variables.
 * Unknown engines/config layouts are deliberately left untouched.
 */
public final class GameGraphicsConfigAdapter {
    public static final int GAME_DEFAULT = -1;

    public enum Status { APPLIED, NO_SETTINGS, UNSUPPORTED_ENGINE_LAYOUT, INVALID_EXECUTABLE, FAILED }

    public static final class Result {
        public final Status status;
        public final File configFile;
        public final String message;

        private Result(Status status, File configFile, String message) {
            this.status = status;
            this.configFile = configFile;
            this.message = message;
        }
    }

    private GameGraphicsConfigAdapter() {}

    public static Result apply(File executable, int shadowQuality, int vsync, int fxaaQuality) {
        if (executable == null || !executable.isFile()) {
            return new Result(Status.INVALID_EXECUTABLE, null, "Game executable is unavailable.");
        }
        File config = findEngineIni(executable);
        if (config == null) {
            return new Result(Status.UNSUPPORTED_ENGINE_LAYOUT, null,
                    "No existing Unreal Engine Saved/Config/Windows*/Engine.ini was found; no game files were changed.");
        }

        Map<String, String> requested = new LinkedHashMap<>();
        requested.put("r.ShadowQuality", valueOrNull(shadowQuality, 0, 5));
        requested.put("r.VSync", valueOrNull(vsync, 0, 1));
        requested.put("r.FXAA.Quality", valueOrNull(fxaaQuality, 0, 4));

        boolean hasSetting = false;
        for (String value : requested.values()) if (value != null) hasSetting = true;
        if (!hasSetting) {
            return new Result(Status.NO_SETTINGS, config, "All graphics values are set to Game Default.");
        }

        try {
            List<String> original = Files.readAllLines(config.toPath(), StandardCharsets.UTF_8);
            List<String> updated = upsertSystemSettings(original, requested);
            String before = String.join("\n", original);
            String after = String.join("\n", updated);
            if (before.equals(after)) {
                return new Result(Status.NO_SETTINGS, config, "The game configuration already matches this profile.");
            }

            File temporary = new File(config.getParentFile(), config.getName() + ".devil.tmp");
            try (FileOutputStream output = new FileOutputStream(temporary, false)) {
                output.write((after + (after.endsWith("\n") ? "" : "\n")).getBytes(StandardCharsets.UTF_8));
                output.flush();
                output.getFD().sync();
            }
            try {
                Files.move(temporary.toPath(), config.toPath(), StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException atomicMoveUnsupported) {
                Files.move(temporary.toPath(), config.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
            return new Result(Status.APPLIED, config, "Applied Unreal Engine SystemSettings to " + config.getName() + ".");
        } catch (Exception error) {
            return new Result(Status.FAILED, config, "Unable to update the game configuration: " + error.getMessage());
        }
    }

    /** Only returns an existing Engine.ini; the adapter never creates an assumed engine config. */
    public static File findEngineIni(File executable) {
        File current = executable != null ? executable.getParentFile() : null;
        for (int depth = 0; current != null && depth < 9; depth++, current = current.getParentFile()) {
            String[] relativePaths = {
                    "Saved/Config/WindowsNoEditor/Engine.ini",
                    "Saved/Config/Windows/Engine.ini",
                    "Saved/Config/Win64/Engine.ini"
            };
            for (String relative : relativePaths) {
                File candidate = new File(current, relative);
                if (candidate.isFile() && candidate.canRead() && candidate.canWrite()) return candidate;
            }
        }
        return null;
    }

    private static String valueOrNull(int value, int minimum, int maximum) {
        return value == GAME_DEFAULT ? null : (value < minimum || value > maximum ? null : String.valueOf(value));
    }

    private static List<String> upsertSystemSettings(List<String> source, Map<String, String> requested) {
        ArrayList<String> output = new ArrayList<>();
        Map<String, Boolean> written = new LinkedHashMap<>();
        for (String key : requested.keySet()) written.put(key, false);

        boolean inSystemSettings = false;
        boolean sectionSeen = false;
        for (String line : source) {
            String trimmed = line.trim();
            if (trimmed.startsWith("[") && trimmed.endsWith("]")) {
                if (inSystemSettings) appendMissing(output, requested, written);
                inSystemSettings = trimmed.equalsIgnoreCase("[SystemSettings]");
                if (inSystemSettings) sectionSeen = true;
                output.add(line);
                continue;
            }

            if (inSystemSettings && !trimmed.isEmpty() && !trimmed.startsWith(";") && !trimmed.startsWith("#")) {
                int equals = trimmed.indexOf('=');
                if (equals > 0) {
                    String key = trimmed.substring(0, equals).trim();
                    if (requested.containsKey(key)) {
                        String value = requested.get(key);
                        if (value != null && !written.get(key)) output.add(key + "=" + value);
                        written.put(key, true);
                        continue;
                    }
                }
            }
            output.add(line);
        }

        if (inSystemSettings) {
            appendMissing(output, requested, written);
        } else if (!sectionSeen) {
            if (!output.isEmpty() && !output.get(output.size() - 1).isEmpty()) output.add("");
            output.add("[SystemSettings]");
            appendMissing(output, requested, written);
        }
        return output;
    }

    private static void appendMissing(List<String> output, Map<String, String> requested,
                                      Map<String, Boolean> written) {
        for (Map.Entry<String, String> entry : requested.entrySet()) {
            if (!written.get(entry.getKey())) {
                if (entry.getValue() != null) output.add(entry.getKey() + "=" + entry.getValue());
                written.put(entry.getKey(), true);
            }
        }
    }
}
