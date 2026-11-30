package com.winlator.cmod.xenvironment.components;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class FexUnixlibCacheTest {
    @Rule
    public TemporaryFolder temporaryFolder = new TemporaryFolder();

    private static final String[] MANAGED = {
            "libarm64ecfex.so", "libwow64fex.so", "libarm64ecfe.so", "libwow64fe.so"
    };

    @Test
    public void matchingMarkerAndPayloadSkipReinstallation() throws Exception {
        File root = temporaryFolder.newFolder();
        File libraries = new File(root, "aarch64-unix");
        assertTrue(libraries.mkdirs());
        File state = new File(root, ".fex-unixlib-state");
        Files.write(state.toPath(), "v1|fex-1\nlibwow64fex.so|source|4|10"
                .getBytes(StandardCharsets.UTF_8));
        Files.write(new File(libraries, "libwow64fex.so").toPath(), new byte[]{1, 2, 3, 4});

        assertTrue(FexUnixlibCache.isCurrent(state, libraries,
                "v1|fex-1\nlibwow64fex.so|source|4|10", MANAGED,
                Arrays.asList("libwow64fex.so"), Arrays.asList(4L)));
    }

    @Test
    public void changedSourceSignatureInvalidatesCache() throws Exception {
        File root = temporaryFolder.newFolder();
        File libraries = new File(root, "aarch64-unix");
        assertTrue(libraries.mkdirs());
        File state = new File(root, ".fex-unixlib-state");
        Files.write(state.toPath(), "old-signature".getBytes(StandardCharsets.UTF_8));
        Files.write(new File(libraries, "libwow64fex.so").toPath(), new byte[]{1, 2, 3, 4});

        assertFalse(FexUnixlibCache.isCurrent(state, libraries, "new-signature", MANAGED,
                Arrays.asList("libwow64fex.so"), Arrays.asList(4L)));
    }

    @Test
    public void missingOrWrongSizedPayloadInvalidatesCache() throws Exception {
        File root = temporaryFolder.newFolder();
        File libraries = new File(root, "aarch64-unix");
        assertTrue(libraries.mkdirs());
        File state = new File(root, ".fex-unixlib-state");
        Files.write(state.toPath(), "signature".getBytes(StandardCharsets.UTF_8));
        Files.write(new File(libraries, "libwow64fex.so").toPath(), new byte[]{1, 2});

        assertFalse(FexUnixlibCache.isCurrent(state, libraries, "signature", MANAGED,
                Arrays.asList("libwow64fex.so"), Arrays.asList(4L)));
    }

    @Test
    public void dllOnlyCacheRequiresAllManagedUnixlibsToBeAbsent() throws Exception {
        File root = temporaryFolder.newFolder();
        File libraries = new File(root, "aarch64-unix");
        assertTrue(libraries.mkdirs());
        File state = new File(root, ".fex-unixlib-state");
        Files.write(state.toPath(), "v1|fex-dll\nDLL_ONLY".getBytes(StandardCharsets.UTF_8));

        assertTrue(FexUnixlibCache.isCurrent(state, libraries, "v1|fex-dll\nDLL_ONLY",
                MANAGED, Collections.<String>emptyList(), Collections.<Long>emptyList()));

        Files.write(new File(libraries, "libarm64ecfex.so").toPath(), new byte[]{1});
        assertFalse(FexUnixlibCache.isCurrent(state, libraries, "v1|fex-dll\nDLL_ONLY",
                MANAGED, Collections.<String>emptyList(), Collections.<Long>emptyList()));
    }
}
