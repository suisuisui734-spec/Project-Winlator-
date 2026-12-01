package com.winlator.cmod.xenvironment;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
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
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONObject;

public abstract class RootFsInstaller {
    public static final byte LATEST_VERSION = 21;
    private static final AtomicBoolean isInstalling = new AtomicBoolean(false);
    // The only verified upstream base payload is still named imagefs.tzst; it is extracted into RootFS.
    // Do not split this payload until independently published layers and hashes are verified.
    private static final String ROOTFS_BASE_URL = "https://github.com/GunaCharanTeja/Winlator-Extras/releases/download/Sd/imagefs.tzst";
    private static final long ROOTFS_BASE_SIZE = 199788880L;
    private static final String ROOTFS_BASE_SHA256 = "0c8c6c1c7653766323378f3294be6618392075bd354d50b2416a534a6e231620";
    private static final String BUNDLED_PROTON_ASSET = "proton-wine-11.0-3-x86_64.wcp.xz";
    private static final String BUNDLED_PROTON_DIR = "proton-11.0-3-x86_64";
    private static final long BUNDLED_PROTON_SIZE = 61136344L;
    private static final String BUNDLED_PROTON_SHA256 = "7113027f98bc37d634da98f9655e82af26bd352a1f0545ce6f7ee321527bbda7";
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

    private static boolean hasAsset(MainActivity activity, String assetName) {
        try {
            for (String item : activity.getAssets().list("")) {
                if (assetName.equals(item)) return true;
            }
        } catch (IOException error) {
            Log.w(TAG, "Unable to list application assets", error);
        }
        return false;
    }

    private static File materializeVerifiedAsset(MainActivity activity, String assetName, File output,
                                                 long expectedSize, String expectedSha256,
                                                 int progressMaximum, DownloadProgressDialog dialog) throws Exception {
        File parent = output.getParentFile();
        if (parent == null || (!parent.exists() && !parent.mkdirs())) {
            throw new IOException("Unable to create asset staging directory");
        }
        if (output.isFile() && output.length() == expectedSize
                && expectedSha256.equalsIgnoreCase(sha256(output))) {
            return output;
        }

        File partial = new File(parent, output.getName() + ".part");
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        long total = 0L;
        byte[] buffer = new byte[131072];
        try (InputStream input = activity.getAssets().open(assetName);
             OutputStream stream = new FileOutputStream(partial, false)) {
            int read;
            while ((read = input.read(buffer)) != -1) {
                total += read;
                if (total > expectedSize) throw new IOException("Bundled asset is larger than expected: " + assetName);
                digest.update(buffer, 0, read);
                stream.write(buffer, 0, read);
                if (progressMaximum > 0 && dialog != null) {
                    final int progress = (int)Math.min(progressMaximum, total * progressMaximum / expectedSize);
                    activity.runOnUiThread(() -> dialog.setProgress(progress));
                }
            }
        } catch (Exception error) {
            if (partial.exists()) partial.delete();
            throw error;
        }

        if (total != expectedSize) {
            partial.delete();
            throw new IOException("Bundled asset has an unexpected size: " + assetName + " (" + total + ")");
        }
        if (!expectedSha256.equalsIgnoreCase(toHex(digest.digest()))) {
            partial.delete();
            throw new IOException("Bundled asset SHA-256 mismatch: " + assetName);
        }
        if (output.exists() && !output.delete()) {
            partial.delete();
            throw new IOException("Unable to replace cached bundled asset");
        }
        if (!partial.renameTo(output)) {
            partial.delete();
            throw new IOException("Unable to finalize bundled asset cache");
        }
        return output;
    }

    private static boolean isWineRuntime(File directory) {
        if (directory == null
                || !new File(directory, "bin").isDirectory()
                || !new File(directory, "bin/wine").isFile()
                || !new File(directory, "lib").isDirectory()) return false;

        // Directory markers alone can describe a partial extract. Require the actual Wine entry point,
        // its library tree, and the matching prefix template before registering this runtime as usable.
        File[] prefixCandidates = {
                new File(directory, "prefixPack.txz"),
                new File(directory, "prefixPack.tzst"),
                new File(directory, "container_pattern.tzst")
        };
        for (File candidate : prefixCandidates) {
            if (candidate.isFile() && candidate.length() > 0) return true;
        }
        return false;
    }

    private static File findWineRuntimeRoot(File extractedDirectory) {
        return findWineRuntimeRoot(extractedDirectory, 0);
    }

    // Winlator CMOD WCP packages can carry a wrapper directory; search a bounded depth only.
    private static File findWineRuntimeRoot(File directory, int depth) {
        if (isWineRuntime(directory)) return directory;
        if (directory == null || depth >= 4) return null;

        File[] children = directory.listFiles();
        if (children != null) {
            for (File child : children) {
                if (!child.isDirectory() || FileUtils.isSymlink(child)) continue;
                File match = findWineRuntimeRoot(child, depth + 1);
                if (match != null) return match;
            }
        }
        return null;
    }

    private static boolean isBundledProtonInstalled(Context context) {
        File runtime = new File(RootFs.find(context).getRootDir(), "opt/" + BUNDLED_PROTON_DIR);
        return isWineRuntime(runtime);
    }

    private static void installBundledProton11FromAssets(MainActivity activity, DownloadProgressDialog dialog) throws Exception {
        if (isBundledProtonInstalled(activity)) {
            ensureDefaultContainerExists(activity);
            return;
        }
        if (!hasAsset(activity, BUNDLED_PROTON_ASSET)) {
            throw new IOException("Bundled Proton 11 runtime is not present in this APK");
        }

        File cacheDir = new File(activity.getFilesDir(), "runtime-assets");
        File archive = materializeVerifiedAsset(activity, BUNDLED_PROTON_ASSET,
                new File(cacheDir, BUNDLED_PROTON_ASSET), BUNDLED_PROTON_SIZE,
                BUNDLED_PROTON_SHA256, 20, dialog);
        File staging = new File(cacheDir, BUNDLED_PROTON_DIR + ".extracting");
        FileUtils.delete(staging);
        if (!staging.mkdirs() && !staging.isDirectory()) {
            throw new IOException("Unable to create Proton extraction directory");
        }

        // The CMOD/Ludashi variant is an XZ-compressed WCP; try its native format first.
        boolean extracted = TarCompressorUtils.extract(TarCompressorUtils.Type.XZ, activity,
                Uri.fromFile(archive), staging);
        if (!extracted) {
            extracted = TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, activity,
                    Uri.fromFile(archive), staging);
        }
        if (!extracted) {
            FileUtils.delete(staging);
            throw new IOException("Bundled Proton runtime archive could not be extracted");
        }

        File runtimeRoot = findWineRuntimeRoot(staging);
        if (runtimeRoot == null) {
            FileUtils.delete(staging);
            throw new IOException("Bundled Proton archive does not contain bin/ and lib/ runtime folders");
        }

        File optDir = new File(RootFs.find(activity).getRootDir(), "opt");
        if (!optDir.exists() && !optDir.mkdirs()) {
            FileUtils.delete(staging);
            throw new IOException("Unable to create RootFS opt directory");
        }
        File destination = new File(optDir, BUNDLED_PROTON_DIR);
        if (destination.exists() && !FileUtils.delete(destination)) {
            FileUtils.delete(staging);
            throw new IOException("Unable to replace incomplete bundled Proton runtime");
        }
        if (!runtimeRoot.renameTo(destination)) {
            FileUtils.delete(staging);
            throw new IOException("Unable to move bundled Proton runtime into RootFS");
        }
        FileUtils.delete(staging);
        if (!isWineRuntime(destination)) {
            FileUtils.delete(destination);
            throw new IOException("Bundled Proton runtime failed the post-install validation");
        }

        if (archive.exists() && !archive.delete()) {
            Log.w(TAG, "Unable to remove temporary Proton archive");
        }
        activity.runOnUiThread(() -> {
            if (dialog != null) dialog.setProgress(100);
        });
        Log.i(TAG, "Installed bundled Proton 11.0-3 x86_64 into RootFS/opt");
        ensureDefaultContainerExists(activity);
    }

    private static void ensureDefaultContainerExists(Context context) throws Exception {
        ContainerManager manager = new ContainerManager(context);
        // Keep existing user profiles untouched, but do not mistake an incomplete profile
        // for a usable one. Add a ready default when none of the saved prefixes can launch.
        if (hasUsableContainer(context)) return;

        File runtime = new File(RootFs.find(context).getRootDir(), "opt/" + BUNDLED_PROTON_DIR);
        if (!isWineRuntime(runtime)) {
            throw new IOException("Bundled Proton runtime or its prefix pack is incomplete");
        }

        JSONObject data = new JSONObject();
        data.put("name", "NXFORGE Default");
        data.put("wineVersion", BUNDLED_PROTON_DIR);
        data.put("emulator", "Box64");
        data.put("box64Version", com.winlator.cmod.core.DefaultVersion.BOX64);
        data.put("fexcoreVersion", com.winlator.cmod.core.DefaultVersion.FEXCORE);
        data.put("screenSize", Container.DEFAULT_SCREEN_SIZE);

        CountDownLatch completed = new CountDownLatch(1);
        AtomicReference<Container> createdRef = new AtomicReference<>();
        manager.createContainerAsync(data, null, created -> {
            createdRef.set(created);
            completed.countDown();
        });
        if (!completed.await(5, TimeUnit.MINUTES)) {
            throw new IOException("Timed out while creating the default container");
        }

        Container created = createdRef.get();
        if (created == null || created.getRootDir() == null
                || !new File(created.getRootDir(), ".wine/system.reg").isFile()
                || !new File(created.getRootDir(), ".wine/drive_c").isDirectory()) {
            throw new IOException("The bundled prefix pack did not produce a valid default container");
        }
        Log.i(TAG, "Created NXFORGE Default container using bundled Proton prefix pack");
    }

    private static boolean hasUsableContainer(Context context) {
        ContainerManager manager = new ContainerManager(context);
        java.util.List<String> runtimes =
                com.winlator.cmod.contents.WineDownloader.getInstalledWineVersions(context);
        for (Container container : manager.getContainers()) {
            if (container.getWineVersion() == null
                    || container.getWineVersion().toLowerCase(java.util.Locale.ROOT).contains("arm64ec")
                    || !runtimes.contains(container.getWineVersion())
                    || container.getRootDir() == null) continue;
            File prefix = new File(container.getRootDir(), ".wine");
            if (new File(prefix, "system.reg").isFile()
                    && new File(prefix, "drive_c").isDirectory()) return true;
        }
        return false;
    }

    private static void finishStartup(MainActivity activity) {
        activity.runOnUiThread(() -> {
            if (activity.isFinishing() || activity.isDestroyed()) return;
            com.winlator.cmod.contents.WineDownloader.checkFirstLaunchWineSetup(activity);
            if (!activity.getIntent().getBooleanExtra("direct_boot_setup", false)
                    || !hasUsableContainer(activity)) return;

            Intent intent = new Intent(activity, com.winlator.cmod.DirectContainerActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            activity.startActivity(intent);
            activity.finish();
        });
    }

    private static boolean installDefaultContainerOnly(final MainActivity activity) {
        if (!isInstalling.compareAndSet(false, true)) return true;
        AppUtils.keepScreenOn(activity);
        final DownloadProgressDialog dialog = new DownloadProgressDialog(activity);
        dialog.show(R.string.preparing_default_container);
        Executors.newSingleThreadExecutor().execute(() -> {
            try {
                ensureDefaultContainerExists(activity);
            } catch (Exception error) {
                Log.e(TAG, "Unable to prepare the default container", error);
                AppUtils.showToast(activity, R.string.unable_to_prepare_default_container);
            } finally {
                isInstalling.set(false);
                dialog.closeOnUiThread();
                finishStartup(activity);
            }
        });
        return true;
    }

    private static boolean installBundledProton11Only(final MainActivity activity) {
        if (!hasAsset(activity, BUNDLED_PROTON_ASSET)) return false;
        if (!isInstalling.compareAndSet(false, true)) return true;

        AppUtils.keepScreenOn(activity);
        final DownloadProgressDialog dialog = new DownloadProgressDialog(activity);
        dialog.show(R.string.installing_bundled_runtime);
        Executors.newSingleThreadExecutor().execute(() -> {
            try {
                installBundledProton11FromAssets(activity, dialog);
            } catch (Exception error) {
                Log.e(TAG, "Unable to install bundled Proton runtime", error);
                AppUtils.showToast(activity, R.string.unable_to_install_bundled_runtime);
            } finally {
                isInstalling.set(false);
                dialog.closeOnUiThread();
                finishStartup(activity);
            }
        });
        return true;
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
                    if (rootFsArchive.exists() && !rootFsArchive.delete()) {
                        Log.w(TAG, "Unable to remove temporary RootFS archive after extraction");
                    }
                    SettingsFragment.resetEmulatorsVersion(activity);
                    installWineFromAssets(activity);
                    installDriversFromAssets(activity);
                    rootFs.createRootFsVersionFile(LATEST_VERSION);
                    if (hasAsset(activity, BUNDLED_PROTON_ASSET)) {
                        installBundledProton11FromAssets(activity, dialog);
                    }
                    FileUtils.symlink("libSDL2-2.0.so", new File(rootFs.getLibDir(), "libSDL2-2.0.so.0").getAbsolutePath());
                    resetContainerImgVersions(activity);
                }
                else AppUtils.showToast(activity, R.string.unable_to_install_system_files);
            } catch (Exception error) {
                Log.e(TAG, "Unable to download or install the RootFS base bundle", error);
                AppUtils.showToast(activity, R.string.unable_to_install_system_files);
            } finally {
                isInstalling.set(false);
                dialog.closeOnUiThread();
                finishStartup(activity);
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

        if (hasAsset(activity, "imagefs.tzst")) {
            File bundled = materializeVerifiedAsset(activity, "imagefs.tzst", archive,
                    ROOTFS_BASE_SIZE, ROOTFS_BASE_SHA256, 25, dialog);
            activity.runOnUiThread(() -> dialog.setProgress(25));
            return bundled;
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
        if (!isBundledProtonInstalled(activity)) {
            return installBundledProton11Only(activity);
        }
        if (!hasUsableContainer(activity)) {
            return installDefaultContainerOnly(activity);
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