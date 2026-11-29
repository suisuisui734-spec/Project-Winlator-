package com.winlator.cmod.xenvironment;

import android.content.Context;
import android.util.Log;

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
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

public abstract class ImageFsInstaller {
    public static final byte LATEST_VERSION = 21;
    private static final AtomicBoolean isInstalling = new AtomicBoolean(false);
    private static final String IMAGEFS_URL = "https://github.com/GunaCharanTeja/Winlator-Extras/releases/download/Sd/imagefs.tzst";
    private static final long IMAGEFS_SIZE = 199788880L;
    private static final String IMAGEFS_SHA256 = "0c8c6c1c7653766323378f3294be6618392075bd354d50b2416a534a6e231620";
    private static final String TAG = "ImageFsInstaller";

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

    public static void installFromAssets(final MainActivity activity) {
        if (!isInstalling.compareAndSet(false, true)) return;
        AppUtils.keepScreenOn(activity);
        ImageFs imageFs = ImageFs.find(activity);
        File rootDir = imageFs.getRootDir();

        final DownloadProgressDialog dialog = new DownloadProgressDialog(activity);
        dialog.show(R.string.installing_system_files);
        Executors.newSingleThreadExecutor().execute(() -> {
            try {
                File imageFsArchive = obtainImageFsArchive(activity, dialog);
                // Verify and download before changing an existing filesystem.
                SettingsFragment.resetEmulatorsVersion(activity);
                clearRootDir(rootDir);
                final long estimatedExtractedSize = Math.max(imageFsArchive.length() * 100L / 30L, 1L);
                AtomicLong totalSizeRef = new AtomicLong();

                boolean success = TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, imageFsArchive, rootDir, (file, size) -> {
                    if (size > 0) {
                        long totalSize = totalSizeRef.addAndGet(size);
                        final int progress = 25 + (int)Math.min(75L, (totalSize * 75L) / estimatedExtractedSize);
                        activity.runOnUiThread(() -> dialog.setProgress(progress));
                    }
                    return file;
                });

                if (success) {
                    installWineFromAssets(activity);
                    installDriversFromAssets(activity);
                    imageFs.createImgVersionFile(LATEST_VERSION);
                    FileUtils.symlink("libSDL2-2.0.so", new File(imageFs.getLibDir(), "libSDL2-2.0.so.0").getAbsolutePath());
                    resetContainerImgVersions(activity);
                }
                else AppUtils.showToast(activity, R.string.unable_to_install_system_files);
            } catch (Exception error) {
                Log.e(TAG, "Unable to download or install the base image", error);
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
     * Downloads the immutable base image only when the user first installs the runtime.
     * The APK no longer carries this ~200 MB archive. A private cache plus a pinned digest
     * prevents partial or substituted downloads from being extracted.
     */
    private static File obtainImageFsArchive(MainActivity activity, DownloadProgressDialog dialog) throws Exception {
        File runtimeDir = new File(activity.getFilesDir(), "runtime-assets");
        if (!runtimeDir.exists() && !runtimeDir.mkdirs()) {
            throw new IOException("Unable to create runtime asset directory");
        }

        File archive = new File(runtimeDir, "imagefs.tzst");
        File checksumFile = new File(runtimeDir, "imagefs.tzst.sha256");
        if (archive.isFile() && archive.length() == IMAGEFS_SIZE && checksumFile.isFile()) {
            String cachedDigest = readSmallTextFile(checksumFile).trim();
            if (IMAGEFS_SHA256.equalsIgnoreCase(cachedDigest)) return archive;
        }

        File partial = new File(runtimeDir, "imagefs.tzst.part");
        HttpURLConnection connection = null;
        try {
            URL url = new URL(IMAGEFS_URL);
            connection = (HttpURLConnection)url.openConnection();
            connection.setInstanceFollowRedirects(true);
            connection.setRequestMethod("GET");
            connection.setRequestProperty("User-Agent", "NXForge-Fusion-Android");
            connection.setConnectTimeout(20000);
            connection.setReadTimeout(120000);
            connection.connect();

            int responseCode = connection.getResponseCode();
            if (responseCode != HttpURLConnection.HTTP_OK) {
                throw new IOException("ImageFS server returned HTTP " + responseCode);
            }
            long responseLength = connection.getContentLengthLong();
            if (responseLength > 0 && responseLength != IMAGEFS_SIZE) {
                throw new IOException("Unexpected ImageFS archive size: " + responseLength);
            }

            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            long total = 0;
            byte[] buffer = new byte[131072];
            try (InputStream input = connection.getInputStream();
                 OutputStream output = new FileOutputStream(partial, false)) {
                int read;
                while ((read = input.read(buffer)) != -1) {
                    total += read;
                    if (total > IMAGEFS_SIZE) throw new IOException("ImageFS download exceeded expected size");
                    digest.update(buffer, 0, read);
                    output.write(buffer, 0, read);
                    final int progress = (int)Math.min(25L, (total * 25L) / IMAGEFS_SIZE);
                    activity.runOnUiThread(() -> dialog.setProgress(progress));
                }
                output.flush();
            }

            if (total != IMAGEFS_SIZE) {
                throw new IOException("Incomplete ImageFS download: " + total + " bytes");
            }
            String actualDigest = toHex(digest.digest());
            if (!IMAGEFS_SHA256.equalsIgnoreCase(actualDigest)) {
                throw new IOException("ImageFS SHA-256 verification failed");
            }

            if (archive.exists() && !archive.delete()) {
                throw new IOException("Unable to replace cached ImageFS archive");
            }
            if (!partial.renameTo(archive)) {
                try (InputStream input = new FileInputStream(partial);
                     OutputStream output = new FileOutputStream(archive, false)) {
                    int read;
                    while ((read = input.read(buffer)) != -1) output.write(buffer, 0, read);
                }
                if (!partial.delete()) Log.w(TAG, "Unable to remove temporary ImageFS archive");
            }
            try (OutputStream output = new FileOutputStream(checksumFile, false)) {
                output.write(IMAGEFS_SHA256.getBytes(java.nio.charset.StandardCharsets.US_ASCII));
            }
            activity.runOnUiThread(() -> dialog.setProgress(25));
            return archive;
        } finally {
            if (connection != null) connection.disconnect();
            if (partial.exists()) partial.delete();
        }
    }

    private static String readSmallTextFile(File file) throws IOException {
        byte[] bytes = new byte[(int)Math.min(file.length(), 128L)];
        try (InputStream input = new FileInputStream(file)) {
            int read = input.read(bytes);
            return read <= 0 ? "" : new String(bytes, 0, read, java.nio.charset.StandardCharsets.US_ASCII);
        }
    }

    private static String toHex(byte[] bytes) {
        StringBuilder output = new StringBuilder(bytes.length * 2);
        for (byte value : bytes) output.append(String.format(java.util.Locale.ROOT, "%02x", value & 0xff));
        return output.toString();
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