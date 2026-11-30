package com.winlator.cmod.xenvironment.components;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.List;

/** Small on-disk cache for the shared FEXCore unixlib slot. */
final class FexUnixlibCache {
    private FexUnixlibCache() {}

    static boolean isCurrent(File stateFile, File libraryDirectory, String expectedSignature,
                             String[] managedNames, List<String> expectedNames,
                             List<Long> expectedSizes) {
        if (stateFile == null || libraryDirectory == null || expectedSignature == null
                || managedNames == null || expectedNames == null || expectedSizes == null
                || expectedNames.size() != expectedSizes.size()
                || !stateFile.isFile() || !libraryDirectory.isDirectory()) {
            return false;
        }

        try {
            String currentSignature = new String(
                    Files.readAllBytes(stateFile.toPath()), StandardCharsets.UTF_8);
            if (!expectedSignature.equals(currentSignature)) return false;

            for (String name : managedNames) {
                File installed = new File(libraryDirectory, name);
                int expectedIndex = expectedNames.indexOf(name);
                if (expectedIndex >= 0) {
                    if (!installed.isFile()
                            || installed.length() != expectedSizes.get(expectedIndex)) return false;
                } else if (installed.exists()) {
                    return false;
                }
            }
            return true;
        } catch (IOException | RuntimeException error) {
            return false;
        }
    }

    static boolean writeState(File stateFile, String signature) {
        if (stateFile == null || signature == null) return false;
        File parent = stateFile.getParentFile();
        if (parent == null || (!parent.isDirectory() && !parent.mkdirs() && !parent.isDirectory())) {
            return false;
        }

        File temporary = new File(parent, stateFile.getName() + ".tmp");
        try (FileOutputStream output = new FileOutputStream(temporary, false)) {
            output.write(signature.getBytes(StandardCharsets.UTF_8));
            output.flush();
            output.getFD().sync();
        } catch (IOException error) {
            temporary.delete();
            return false;
        }

        try {
            try {
                Files.move(temporary.toPath(), stateFile.toPath(),
                        StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException ignored) {
                Files.move(temporary.toPath(), stateFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
            return true;
        } catch (IOException error) {
            temporary.delete();
            return false;
        }
    }
}
