package com.winlator.cmod.xenvironment;

import android.content.Context;

import androidx.appcompat.app.AppCompatActivity;

import com.winlator.cmod.MainActivity;
import com.winlator.cmod.R;
import com.winlator.cmod.SettingsFragment;
import com.winlator.cmod.container.Container;
import com.winlator.cmod.container.ContainerManager;
import com.winlator.cmod.contents.AdrenotoolsManager;
import com.winlator.cmod.core.AppUtils;
import com.winlator.cmod.core.DownloadProgressDialog;
import com.winlator.cmod.core.FileUtils;
import com.winlator.cmod.core.PreloaderDialog;
import com.winlator.cmod.core.TarCompressorUtils;
import com.winlator.cmod.core.WineInfo;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

public abstract class ImageFsInstaller {
    public static final byte LATEST_VERSION = 22;
    private static final AtomicBoolean isInstalling = new AtomicBoolean(false);
    private static final String[] ROOT_FS_MODULE_ASSETS = {
            "rootfs/system.tzst",
            "rootfs/libraries.tzst",
            "rootfs/shared-data.tzst"
    };
    private static final String[] ROOT_FS_MODULE_NAMES = {"system", "libraries", "shared"};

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
        File rootDir = ImageFs.find(activity).getRootDir();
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

    private static boolean hasAsset(Context context, String assetName) {
        try (java.io.InputStream input = context.getAssets().open(assetName)) {
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    private static boolean verifyAsset(Context context, String assetName, String expectedSha256, long expectedSize) {
        if (expectedSha256 == null || expectedSha256.length() != 64 || expectedSize < 0) return false;
        try (java.io.InputStream input = context.getAssets().open(assetName)) {
            java.security.MessageDigest digest = java.security.MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[131072];
            long total = 0L;
            int count;
            while ((count = input.read(buffer)) != -1) {
                digest.update(buffer, 0, count);
                total += count;
            }
            if (total != expectedSize) return false;
            String actual = bytesToHex(digest.digest());
            return expectedSha256.equalsIgnoreCase(actual);
        } catch (Exception ignored) {
            return false;
        }
    }

    private static String bytesToHex(byte[] bytes) {
        StringBuilder result = new StringBuilder(bytes.length * 2);
        for (byte value : bytes) result.append(String.format(java.util.Locale.ROOT, "%02x", value & 0xff));
        return result.toString();
    }

    private static boolean hasModularRootFsAssets(Context context) {
        try {
            String manifestText = FileUtils.readAssetsFile(context, "rootfs/manifest.json");
            if (manifestText == null || manifestText.isEmpty()) return false;
            JSONObject manifest = new JSONObject(manifestText);
            if (manifest.optInt("formatVersion", -1) != 1 ||
                    !"modular-rootfs".equals(manifest.optString("layout"))) return false;

            JSONArray extractionOrder = manifest.optJSONArray("extractionOrder");
            if (extractionOrder == null || extractionOrder.length() != ROOT_FS_MODULE_ASSETS.length) return false;
            JSONArray modules = manifest.optJSONArray("modules");
            if (modules == null || modules.length() != ROOT_FS_MODULE_ASSETS.length) return false;
            for (int i = 0; i < ROOT_FS_MODULE_ASSETS.length; i++) {
                JSONObject module = modules.optJSONObject(i);
                if (module == null ||
                        !ROOT_FS_MODULE_ASSETS[i].equals(module.optString("asset")) ||
                        !ROOT_FS_MODULE_NAMES[i].equals(module.optString("name")) ||
                        !ROOT_FS_MODULE_NAMES[i].equals(extractionOrder.optString(i)) ||
                        !hasAsset(context, ROOT_FS_MODULE_ASSETS[i]) ||
                        !verifyAsset(context, ROOT_FS_MODULE_ASSETS[i],
                                module.optString("sha256"), module.optLong("size", -1L))) return false;
            }
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    private static boolean hasLegacyRootFsAsset(Context context) {
        return hasAsset(context, "imagefs.tzst");
    }

    private static boolean extractModularRootFs(MainActivity activity, File rootDir, DownloadProgressDialog dialog) {
        final byte compressionRatio = 30;
        long compressedSize = 0L;
        for (String assetName : ROOT_FS_MODULE_ASSETS) {
            compressedSize += FileUtils.getSize(activity, assetName);
        }
        final long contentLength = (long)(compressedSize * (100.0f / compressionRatio));
        AtomicLong totalSizeRef = new AtomicLong();

        for (String assetName : ROOT_FS_MODULE_ASSETS) {
            boolean success = TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, activity, assetName, rootDir, (file, size) -> {
                if (size > 0) {
                    long totalSize = totalSizeRef.addAndGet(size);
                    final int progress = contentLength > 0L
                            ? Math.min(100, (int)(((float)totalSize / contentLength) * 100))
                            : 0;
                    activity.runOnUiThread(() -> dialog.setProgress(progress));
                }
                return file;
            });
            if (!success) return false;
        }
        return true;
    }

    private static boolean extractLegacyRootFs(MainActivity activity, File rootDir, DownloadProgressDialog dialog) {
        final byte compressionRatio = 30;
        final long contentLength = (long)(FileUtils.getSize(activity, "imagefs.tzst") * (100.0f / compressionRatio));
        AtomicLong totalSizeRef = new AtomicLong();

        return TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, activity, "imagefs.tzst", rootDir, (file, size) -> {
            if (size > 0) {
                long totalSize = totalSizeRef.addAndGet(size);
                final int progress = contentLength > 0L
                        ? Math.min(100, (int)(((float)totalSize / contentLength) * 100))
                        : 0;
                activity.runOnUiThread(() -> dialog.setProgress(progress));
            }
            return file;
        });
    }

    public static void installFromAssets(final MainActivity activity) {
        if (!isInstalling.compareAndSet(false, true)) return;
        AppUtils.keepScreenOn(activity);
        ImageFs imageFs = ImageFs.find(activity);
        File rootDir = imageFs.getRootDir();

        SettingsFragment.resetEmulatorsVersion(activity);

        final DownloadProgressDialog dialog = new DownloadProgressDialog(activity);
        dialog.show(R.string.installing_system_files);
        Executors.newSingleThreadExecutor().execute(() -> {
            try {
                boolean modularPackageValid = hasModularRootFsAssets(activity);
                boolean legacyPackageAvailable = hasLegacyRootFsAsset(activity);
                boolean success = false;

                // Avoid deleting an existing RootFS when the APK contains no usable package.
                if (modularPackageValid || legacyPackageAvailable) {
                    clearRootDir(rootDir);
                    if (modularPackageValid) {
                        success = extractModularRootFs(activity, rootDir, dialog);
                        // Never mix partial modular extraction with a legacy archive.
                        if (!success && legacyPackageAvailable) {
                            clearRootDir(rootDir);
                            success = extractLegacyRootFs(activity, rootDir, dialog);
                        }
                    } else {
                        success = extractLegacyRootFs(activity, rootDir, dialog);
                    }
                }

                if (success) {
                    installWineFromAssets(activity);
                    installDriversFromAssets(activity);
                    imageFs.createImgVersionFile(LATEST_VERSION);
                    FileUtils.symlink("libSDL2-2.0.so", new File(imageFs.getLibDir(), "libSDL2-2.0.so.0").getAbsolutePath());
                    resetContainerImgVersions(activity);
                }
                else AppUtils.showToast(activity, R.string.unable_to_install_system_files);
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

    public static boolean installIfNeeded(final MainActivity activity) {
        if (isInstalling.get()) return true;
        ImageFs imageFs = ImageFs.find(activity);
        if (!imageFs.isValid() || imageFs.getVersion() < LATEST_VERSION) {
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

    private static void clearRootDir(File rootDir) {
        if (rootDir.isDirectory()) {
            File[] files = rootDir.listFiles();
            if (files != null) {
                for (File file : files) {
                    if (file.isDirectory()) {
                        String name = file.getName();
                        if (name.equals("home")) {
                            continue;
                        }
                    }
                    FileUtils.delete(file);
                }
            }
        }
        else rootDir.mkdirs();
    }
}