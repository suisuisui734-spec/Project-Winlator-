package com.winlator.cmod;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.winlator.cmod.container.Container;
import com.winlator.cmod.container.ContainerManager;
import com.winlator.cmod.contents.WineDownloader;
import com.winlator.cmod.xenvironment.RootFs;
import com.winlator.cmod.xenvironment.RootFsInstaller;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Minimal launcher entry point. It resolves the last usable container off the UI
 * thread and opens the existing XServerDisplayActivity. Management UI is only
 * opened when first-run setup or recovery is actually required.
 */
public final class DirectContainerActivity extends AppCompatActivity {
    public static final String PREFS_NAME = "direct_container_boot";
    public static final String KEY_LAST_CONTAINER_ID = "last_container_id";
    public static final String KEY_LAST_FAILED_CONTAINER_ID = "last_failed_container_id";
    public static final String KEY_PENDING_CONTAINER_ID = "pending_container_id";
    public static final String KEY_PENDING_CONTAINER_LAUNCH_TIME = "pending_container_launch_time";
    private static final String TAG = "DirectContainerBoot";

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService bootstrapExecutor = Executors.newSingleThreadExecutor();
    private TextView statusView;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        setTheme(R.style.AppThemeFullscreen_Dark);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.direct_container_boot);
        statusView = findViewById(R.id.direct_boot_status);
        bootstrapExecutor.execute(this::resolveAndLaunchContainer);
    }

    private void resolveAndLaunchContainer() {
        String previousFailure = com.winlator.cmod.logs.SessionLog.capturePendingContainerExit(getApplicationContext());
        if (previousFailure != null) {
            openSetup(previousFailure);
            return;
        }

        try {
            if (!hasRequiredStorageAccess()) {
                openSetup("Izinkan akses penyimpanan agar container dan file game dapat digunakan.");
                return;
            }

            RootFs rootFs = RootFs.find(getApplicationContext());
            if (!rootFs.isValid() || rootFs.getVersion() < RootFsInstaller.LATEST_VERSION) {
                openSetup("Sistem container belum siap. Selesaikan pemasangan awal terlebih dahulu.");
                return;
            }

            ContainerManager manager = new ContainerManager(getApplicationContext());
            ArrayList<Container> containers = manager.getContainers();
            if (containers == null || containers.isEmpty()) {
                openSetup("Belum ada container. Buat satu container terlebih dahulu.");
                return;
            }

            List<String> installedRuntimes = WineDownloader.getInstalledWineVersions(getApplicationContext());
            if (installedRuntimes == null || installedRuntimes.isEmpty()) {
                openSetup("Runtime Windows belum terpasang.");
                return;
            }

            int lastId = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                    .getInt(KEY_LAST_CONTAINER_ID, -1);
            int lastFailedId = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                    .getInt(KEY_LAST_FAILED_CONTAINER_ID, -1);
            Container selected = findUsableContainer(manager, containers, installedRuntimes, lastId, lastFailedId);
            if (selected == null) {
                openSetup(lastFailedId > 0
                        ? "Container terakhir gagal saat startup. Periksa atau jalankan ulang secara manual dari Runtime Profiles."
                        : "Tidak ditemukan container dengan runtime yang masih terpasang.");
                return;
            }

            final int containerId = selected.id;
            mainHandler.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                setStatus("Membuka container...");
                getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
                        .putInt(KEY_PENDING_CONTAINER_ID, containerId)
                        .putLong(KEY_PENDING_CONTAINER_LAUNCH_TIME, System.currentTimeMillis())
                        .apply();
                Intent intent = new Intent(this, XServerDisplayActivity.class);
                intent.putExtra("container_id", containerId);
                intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                startActivity(intent);
                finish();
            });
        } catch (Throwable error) {
            Log.e(TAG, "Direct container startup failed", error);
            openSetup("Container tidak dapat dibuka. Periksa runtime dan data container.");
        }
    }

    private static Container findUsableContainer(
            ContainerManager manager,
            ArrayList<Container> containers,
            List<String> installedRuntimes,
            int lastId,
            int lastFailedId) {
        if (lastId > 0 && lastId != lastFailedId) {
            Container last = manager.getContainerById(lastId);
            if (hasInstalledRuntime(last, installedRuntimes)) return last;
        }

        for (Container container : containers) {
            if (container.id != lastFailedId && hasInstalledRuntime(container, installedRuntimes)) return container;
        }
        return null;
    }

    private static boolean hasInstalledRuntime(Container container, List<String> installedRuntimes) {
        if (container == null || container.getRootDir() == null
                || container.getWineVersion() == null
                || container.getWineVersion().toLowerCase(java.util.Locale.ROOT).contains("arm64ec")
                || !installedRuntimes.contains(container.getWineVersion())) {
            return false;
        }

        // A saved profile alone is not enough: require the existing Wine prefix to be present.
        File winePrefix = new File(container.getRootDir(), ".wine");
        return new File(winePrefix, "system.reg").isFile()
                && new File(winePrefix, "drive_c").isDirectory();
    }

    private boolean hasRequiredStorageAccess() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return Environment.isExternalStorageManager();
        }
        return ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE)
                == PackageManager.PERMISSION_GRANTED
                && ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void setStatus(String message) {
        if (statusView != null) statusView.setText(message);
    }

    private void openSetup(String reason) {
        mainHandler.post(() -> {
            if (isFinishing() || isDestroyed()) return;
            Intent intent = new Intent(this, MainActivity.class);
            intent.putExtra("direct_boot_setup", true);
            intent.putExtra("direct_boot_reason", reason);
            startActivity(intent);
            finish();
        });
    }

    @Override
    protected void onDestroy() {
        bootstrapExecutor.shutdownNow();
        mainHandler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
