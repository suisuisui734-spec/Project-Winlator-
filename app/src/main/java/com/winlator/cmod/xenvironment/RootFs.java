package com.winlator.cmod.xenvironment;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;

import com.winlator.cmod.core.FileUtils;
import com.winlator.cmod.core.WineInfo;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.util.Locale;

/**
 * Canonical Linux root filesystem used by the Android runtime.
 *
 * Older app versions stored this tree under files/imagefs. The first lookup
 * migrates that directory to files/rootfs and leaves an imagefs symlink for
 * older callers that still construct paths by name.
 */
public class RootFs {
    public static final String USER = "xuser";
    public static final String HOME_PATH = "/home/" + USER;
    public static final String CACHE_PATH = HOME_PATH + "/.cache";
    public static final String CONFIG_PATH = HOME_PATH + "/.config";
    public static final String WINEPREFIX = HOME_PATH + "/.wine";

    private static final String TAG = "RootFs";
    private static final String ROOTFS_DIR_NAME = "rootfs";
    private static final String LEGACY_DIR_NAME = "imagefs";
    private static final String ROOTFS_VERSION_NAME = ".rootfs_version";
    private static final String LEGACY_VERSION_NAME = ".img_version";

    private final File rootDir;
    public String winePath;
    public String home_path;
    public String cache_path;
    public String config_path;
    public String wineprefix;

    protected RootFs(File rootDir) {
        if (rootDir == null) throw new IllegalArgumentException("RootFS directory is required");
        this.rootDir = rootDir;
        winePath = rootDir + "/opt/" + WineInfo.MAIN_WINE_VERSION.identifier();
        home_path = rootDir + HOME_PATH;
        cache_path = rootDir + CACHE_PATH;
        config_path = rootDir + CONFIG_PATH;
        wineprefix = rootDir + WINEPREFIX;
        migrateVersionMetadata();
    }

    /** Finds the canonical RootFS and performs a one-time legacy directory migration. */
    public static RootFs find(Context context) {
        if (context == null) throw new IllegalArgumentException("Context is required");
        return findInFilesDir(context.getFilesDir());
    }

    /** Resolves RootFS within the app's private files directory. */
    public static RootFs findInFilesDir(File filesDir) {
        if (filesDir == null) throw new IllegalArgumentException("Files directory is required");

        File rootFsDir = new File(filesDir, ROOTFS_DIR_NAME);
        File legacyDir = new File(filesDir, LEGACY_DIR_NAME);
        boolean legacyIsSymlink = FileUtils.isSymlink(legacyDir);

        // A broken compatibility link can occur after an interrupted migration.
        if (legacyIsSymlink && !legacyDir.exists()) {
            FileUtils.delete(legacyDir);
            legacyIsSymlink = false;
        }

        // Move the existing installation without copying its container data.
        if (!rootFsDir.exists() && legacyDir.exists() && !legacyIsSymlink) {
            if (!legacyDir.renameTo(rootFsDir)) {
                Log.w(TAG, "Unable to rename legacy imagefs directory; using it in place");
                return new RootFs(legacyDir);
            }
        }

        // Keep old hard-coded files/imagefs paths working after migration.
        if (rootFsDir.exists()) {
            if (FileUtils.isSymlink(legacyDir)) {
                String target = FileUtils.readSymlink(legacyDir);
                if (!new File(target).getAbsolutePath().equals(rootFsDir.getAbsolutePath())) {
                    FileUtils.delete(legacyDir);
                }
            }
            if (!legacyDir.exists() && !FileUtils.isSymlink(legacyDir)) {
                FileUtils.symlink(rootFsDir.getAbsolutePath(), legacyDir.getAbsolutePath());
                if (!FileUtils.isSymlink(legacyDir)) {
                    Log.w(TAG, "Unable to create legacy imagefs compatibility link");
                }
            } else if (legacyDir.exists() && !FileUtils.isSymlink(legacyDir)) {
                // Never delete a second real directory automatically; it may contain user data.
                Log.w(TAG, "Both rootfs and legacy imagefs directories exist; preserving both");
            }
        }

        return new RootFs(rootFsDir);
    }

    /** Constructs a RootFS handle for an explicitly supplied directory. */
    public static RootFs find(File rootDir) {
        return new RootFs(rootDir);
    }

    public File getRootDir() {
        return rootDir;
    }

    public boolean isValid() {
        return rootDir.isDirectory()
                && new File(rootDir, "usr").isDirectory()
                && new File(rootDir, "opt").isDirectory()
                && getRootFsVersionFile().isFile()
                && getVersion() > 0;
    }

    public int getVersion() {
        int value = readVersion(getRootFsVersionFile());
        if (value > 0) return value;
        return readVersion(getLegacyVersionFile());
    }

    private int readVersion(File file) {
        if (!file.isFile()) return 0;
        try (BufferedReader reader = new BufferedReader(new FileReader(file))) {
            String line = reader.readLine();
            return line == null ? 0 : Integer.parseInt(line.trim());
        } catch (Exception error) {
            Log.w(TAG, "Invalid RootFS version metadata: " + file.getName(), error);
            return 0;
        }
    }

    private void migrateVersionMetadata() {
        File rootVersion = getRootFsVersionFile();
        File legacyVersion = getLegacyVersionFile();
        if (rootVersion.exists() || !legacyVersion.isFile()) return;
        int version = readVersion(legacyVersion);
        if (version > 0) createRootFsVersionFile(version);
    }

    public String getFormattedVersion() {
        return String.format(Locale.ENGLISH, "%.1f", (float) getVersion());
    }

    public void createRootFsVersionFile(int version) {
        File configDir = getConfigDir();
        if (!configDir.exists() && !configDir.mkdirs()) {
            Log.e(TAG, "Unable to create RootFS metadata directory");
            return;
        }
        FileUtils.writeString(getRootFsVersionFile(), String.valueOf(version));
        // Keep the old marker for a downgrade to a legacy build.
        FileUtils.writeString(getLegacyVersionFile(), String.valueOf(version));
    }

    /** @deprecated Kept as a source-compatible alias for older Winlator components. */
    @Deprecated
    public void createImgVersionFile(int version) {
        createRootFsVersionFile(version);
    }

    public String getWinePath() {
        return winePath;
    }

    public void setWinePath(String winePath) {
        this.winePath = winePath;
    }

    public File getConfigDir() {
        return new File(rootDir, ".winlator");
    }

    public File getRootFsVersionFile() {
        return new File(getConfigDir(), ROOTFS_VERSION_NAME);
    }

    /** @deprecated Returns the canonical marker when the legacy marker is absent. */
    @Deprecated
    public File getImgVersionFile() {
        File legacy = getLegacyVersionFile();
        return legacy.exists() ? legacy : getRootFsVersionFile();
    }

    private File getLegacyVersionFile() {
        return new File(getConfigDir(), LEGACY_VERSION_NAME);
    }

    public File getInstalledWineDir() {
        return new File(rootDir, "/opt/installed-wine");
    }

    public File getTmpDir() {
        return new File(rootDir, "/usr/tmp");
    }

    public File getLibDir() {
        return new File(rootDir, "/usr/lib");
    }

    public File getBinDir() {
        return new File(rootDir, "/usr/bin");
    }

    public File getShareDir() {
        return new File(rootDir, "/usr/share");
    }

    public File getEtcDir() {
        return new File(rootDir, "/usr/etc");
    }

    @NonNull
    @Override
    public String toString() {
        return rootDir.getPath();
    }
}
