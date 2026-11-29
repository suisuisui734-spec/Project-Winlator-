package com.winlator.cmod.xenvironment;

import android.content.Context;
import android.util.Log;


import com.winlator.cmod.MainActivity;
import com.winlator.cmod.R;
import com.winlator.cmod.SettingsFragment;
import com.winlator.cmod.container.Container;
import com.winlator.cmod.container.ContainerManager;
import com.winlator.cmod.contents.AdrenotoolsManager;
import com.winlator.cmod.core.AppUtils;
import com.winlator.cmod.core.DownloadProgressDialog;
import com.winlator.cmod.core.FileUtils;
import com.winlator.cmod.core.TarCompressorUtils;
import com.winlator.cmod.core.WineInfo;


import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

public abstract class RootFsInstaller {
    public static final byte LATEST_VERSION = 21;
    private static final AtomicBoolean isInstalling = new AtomicBoolean(false);
    // The only verified upstream base payload is still named imagefs.tzst; it is extracted into RootFS.
    // Do not split this payload until independently published layers and hashes are verified.
    private static final String ROOTFS_BASE_URL = "https://github.com/GunaCharanTeja/Winlator-Extras/releases/download/Sd/imagefs.tzst";
    private static final long ROOTFS_BASE_SIZE = 199788880L;
    private static final String ROOTFS_BASE_SHA256 = "0c8c6c1c7653766323378f3294be6618392075bd354d50b2416a534a6e231620";
    private static final String TAG = "RootFsInstaller";

    private static void resetContainerImgVersions(Context context) {
        ContainerManager manager = new ContainerManager(context);
        for (Container container : manager.getContainers()) {
            String imgVersion = container.getExtra("imgVersion");
            String wineVersion = container.getWineVersion();
            if (!imgVersion.isEmpty() && WineInfo.isMainWineVersion(wineVersion) && Short.parseShort(imgVersion) <= 5) {
                container.putExtra("wineprefixNeedsUpdate", "t");
            }

            container.putExtra("imgVersion", null);
            container.saveData();
        }
    }

    public static void installWineFromAssets(final MainActivity activity) {
        String[] versions = activity.getResources().getStringArray(R.array.wine_entries);
        File rootDir = RootFs.find(activity).getRootDir();
        for (String version : versions) {
            String assetName = version + ".tzst";
            try {
                java.io.InputStream is = activity.getAssets().open(assetName);
                is.close();
                File outFile = new File(rootDir, "/opt/" + version);
                outFile.mkdirs();
                TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, activity, assetName, outFile);
            } catch (Exception ignored) {}
        }
    }

    public static void installDriversFromAssets(final MainActivity activity) {
        AdrenotoolsManager adrenotoolsManager = new AdrenotoolsManager(activity);
        String[] adrenotoolsAssetDrivers = activity.getResources().getStringArray(R.array.wrapper_graphics_driver_version_entries);

        for (String driver : adrenotoolsAssetDrivers)
            adrenotoolsManager.extractDriverFromResources(driver);
    }

    public static void installFromAssets(final MainActivity activity) {
        if (!isInstalling.compareAndSet(false, true)) return;
        AppUtils.keepScreenOn(activity);
        RootFs rootFs = RootFs.find(activity);
        File rootDir = rootFs.getRootDir();

        final DownloadProgressDialog dialog = new DownloadProgressDialog(activity);
        dialog.show(R.string.installing_system_files);
        Executors.newSingleThreadExecutor().execute(() -> {
            try {
                File rootFsArchive = obtainRootFsBaseArchive(activity, dialog);
                boolean success = installRootFsTransactionally(activity, rootFsArchive, rootDir, dialog);

                if (success) {
                    SettingsFragment.resetEmulatorsVersion(activity);
                    installWineFromAssets(activity);
                    installDriversFromAssets(activity);
                    rootFs.createRootFsVersionFile(LATEST_VERSION);
                    FileUtils.symlink("libSDL2-2.0.so", new File(rootFs.getLibDir(), "libSDL2-2.0.so.0").getAbsolutePath());
                    resetContainerImgVersions(activity);
                    if (rootFsArchive.exists() && !rootFsArchive.delete()) {
                        Log.w(TAG, "Unable to remove temporary RootFS archive after installation");
                    }
                }
                else AppUtils.showToast(activity, R.string.unable_to_install_system_files);
            } catch (Exception error) {
                Log.e(TAG, "Unable to download or install the RootFS base bundle", error);
                AppUtils.showToast(activity, R.string.unable_to_install_system_files);
            } finally {
                isInstalling.set(false);
                dialog.closeOnUiThread();
                activity.runOnUiThread(() -> {
                    if (!activity.isFinishing() && !activity.isDestroyed()) {
                        com.winlator.cmod.contents.WineDownloader.checkFirstLaunchWineSetup(activity);
                    }
                });
            }
        });
    }


    /**
     * Install into a staging directory first, then swap it into place. A failed extraction
     * leaves the existing RootFS intact. The existing home directory is moved into the
     * staged tree so user files survive a successful version migration.
     */
    private static boolean installRootFsTransactionally(MainActivity activity, File archive, File rootDir,
                                                        DownloadProgressDialog dialog) {
        File parent = rootDir.getParentFile();
        if (parent == null) return false;
        File staging = new File(parent, rootDir.getName() + ".installing");
        File backup = new File(parent, rootDir.getName() + ".backup");

        // Recover a previous interrupted swap before beginning a new installation.
        if (!rootDir.exists() && backup.exists() && !backup.renameTo(rootDir)) {
            Log.e(TAG, "Unable to recover previous RootFS backup");
            return false;
        }
        if (rootDir.exists() && backup.exists()) FileUtils.delete(backup);
        if (staging.exists() && !FileUtils.delete(staging)) {
            Log.e(TAG, "Unable to clean RootFS staging directory");
            return false;
        }
        if (!staging.mkdirs() && !staging.isDirectory()) {
            Log.e(TAG, "Unable to create RootFS staging directory");
            return false;
        }

        final long estimatedExtractedSize = Math.max(archive.length() * 100L / 30L, 1L);
        AtomicLong totalSizeRef = new AtomicLong();
        boolean extracted = TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, archive, staging, (file, size) -> {
            if (size > 0) {
                long totalSize = totalSizeRef.addAndGet(size);
                final int progress = 25 + (int)Math.min(75L, (totalSize * 75L) / estimatedExtractedSize);
                activity.runOnUiThread(() -> dialog.setProgress(progress));
            }
            return file;
        });
        if (!extracted) {
            FileUtils.delete(staging);
            return false;
        }

        // Do not activate an empty, truncated, or wrong-format archive as a RootFS.
        if (!new File(staging, "usr").isDirectory() || !new File(staging, "opt").isDirectory()) {
            Log.e(TAG, "Extracted base bundle is missing required usr/opt directories");
            FileUtils.delete(staging);
            return false;
        }

        boolean oldRootMoved = false;
        boolean homeMoved = false;
        File oldHome = new File(backup, "home");
        File stagedHome = new File(staging, "home");
        try {
            if (rootDir.exists()) {
                if (!rootDir.renameTo(backup)) throw new IOException("Unable to move current RootFS to backup");
                oldRootMoved = true;
            }

            File backupHome = new File(backup, "home");
            if (oldRootMoved && backupHome.exists()) {
                if (stagedHome.exists() && !FileUtils.delete(stagedHome)) {
                    throw new IOException("Unable to replace staged home directory");
                }
                if (!backupHome.renameTo(stagedHome)) throw new IOException("Unable to preserve existing home directory");
                homeMoved = true;
            }

            if (!staging.renameTo(rootDir)) throw new IOException("Unable to activate staged RootFS");
            if (backup.exists()) FileUtils.delete(backup);
            return true;
        } catch (Exception error) {
            Log.e(TAG, "RootFS swap failed; restoring previous installation", error);
            if (homeMoved && stagedHome.exists()) stagedHome.renameTo(oldHome);
            if (rootDir.exists() && !rootDir.equals(staging)) FileUtils.delete(rootDir);
            if (oldRootMoved && backup.exists()) backup.renameTo(rootDir);
            FileUtils.delete(staging);
            return false;
        }
    }

    private static File obtainRootFsBaseArchive(MainActivity activity, DownloadProgressDialog dialog) throws Exception {
        File runtimeDir = new File(activity.getFilesDir(), "runtime-assets");
        if (!runtimeDir.exists() && !runtimeDir.mkdirs()) throw new IOException("Unable to create runtime asset directory");

        File archive = new File(runtimeDir, "rootfs-base.tzst");
        File partial = new File(runtimeDir, "rootfs-base.tzst.part");
        if (archive.isFile() && archive.length() == ROOTFS_BASE_SIZE) {
            String actual = sha256(archive);
            if (ROOTFS_BASE_SHA256.equalsIgnoreCase(actual)) return archive;
        }

        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection)new URL(ROOTFS_BASE_URL).openConnection();
            connection.setInstanceFollowRedirects(true);
            connection.setRequestMethod("GET");
            connection.setRequestProperty("User-Agent", "NXForge-Fusion-Android");
            connection.setConnectTimeout(20000);
            connection.setReadTimeout(120000);
            connection.connect();
            int status = connection.getResponseCode();
            if (status != HttpURLConnection.HTTP_OK) throw new IOException("RootFS server returned HTTP " + status);
            long contentLength = connection.getContentLengthLong();
            if (contentLength > 0 && contentLength != ROOTFS_BASE_SIZE) throw new IOException("Unexpected RootFS archive size");

            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            long total = 0;
            byte[] buffer = new byte[131072];
            try (InputStream input = connection.getInputStream();
                 OutputStream output = new FileOutputStream(partial, false)) {
                int read;
                while ((read = input.read(buffer)) != -1) {
                    total += read;
                    if (total > ROOTFS_BASE_SIZE) throw new IOException("RootFS download exceeded expected size");
                    digest.update(buffer, 0, read);
                    output.write(buffer, 0, read);
                    final int progress = (int)Math.min(25L, total * 25L / ROOTFS_BASE_SIZE);
                    activity.runOnUiThread(() -> dialog.setProgress(progress));
                }
            }
            if (total != ROOTFS_BASE_SIZE) throw new IOException("Incomplete RootFS download: " + total + " bytes");
            if (!ROOTFS_BASE_SHA256.equalsIgnoreCase(toHex(digest.digest()))) throw new IOException("RootFS SHA-256 verification failed");

            if (archive.exists() && !archive.delete()) throw new IOException("Unable to replace cached RootFS archive");
            if (!partial.renameTo(archive)) {
                try (InputStream input = new FileInputStream(partial);
                     OutputStream output = new FileOutputStream(archive, false)) {
                    int read;
                    while ((read = input.read(buffer)) != -1) output.write(buffer, 0, read);
                }
                if (!partial.delete()) Log.w(TAG, "Unable to remove partial RootFS archive");
            }
            activity.runOnUiThread(() -> dialog.setProgress(25));
            return archive;
        } finally {
            if (connection != null) connection.disconnect();
            if (partial.exists()) partial.delete();
        }
    }

    private static String sha256(File file) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        byte[] buffer = new byte[131072];
        try (InputStream input = new FileInputStream(file)) {
            int read;
            while ((read = input.read(buffer)) != -1) digest.update(buffer, 0, read);
        }
        return toHex(digest.digest());
    }

    private static String toHex(byte[] bytes) {
        StringBuilder output = new StringBuilder(bytes.length * 2);
        for (byte value : bytes) output.append(String.format(java.util.Locale.ROOT, "%02x", value & 0xff));
        return output.toString();
    }

    public static boolean installIfNeeded(final MainActivity activity) {
        if (isInstalling.get()) return true;
        RootFs rootFs = RootFs.find(activity);
        if (!rootFs.isValid() || rootFs.getVersion() < LATEST_VERSION) {
            installFromAssets(activity);
            return true;
        }
        return false;
    }

    private static void clearOptDir(File optDir) {
        File[] files = optDir.listFiles();
        if (files != null) {
            for (File file : files) {
                if (file.getName().equals("installed-wine")) continue;
                FileUtils.delete(file);
            }
        }
    }


}