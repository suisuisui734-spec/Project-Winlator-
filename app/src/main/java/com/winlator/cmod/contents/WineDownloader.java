package com.winlator.cmod.contents;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.net.Uri;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.preference.PreferenceManager;

import com.winlator.cmod.R;
import com.winlator.cmod.ThemeManager;
import com.winlator.cmod.contentdialog.ContentDialog;
import com.winlator.cmod.core.AppUtils;
import com.winlator.cmod.core.FileUtils;
import com.winlator.cmod.core.WineInfo;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executors;
import java.lang.ref.WeakReference;

public class WineDownloader {
    private static final String TAG = "WineDownloader";

    public static class CloudWineOption {
        public String title;
        public String runtimeUrl;
        public String targetVersionName;
        public String description;
        public String patternUrl;

        public CloudWineOption(String title, String targetVersionName, String runtimeUrl, String description) {
            this(title, targetVersionName, runtimeUrl, description, null);
        }

        public CloudWineOption(String title, String targetVersionName, String runtimeUrl, String description, String patternUrl) {
            this.title = title;
            this.targetVersionName = targetVersionName;
            this.runtimeUrl = runtimeUrl;
            this.description = description;
            this.patternUrl = patternUrl;
        }
    }

    public static List<String> getInstalledWineVersions(Context context) {
        List<String> installed = new ArrayList<>();
        File optDir = new File(com.winlator.cmod.xenvironment.RootFs.find(context).getRootDir(), "opt");
        File[] files = optDir.listFiles();
        if (files != null) {
            for (File f : files) {
                if (f.isDirectory() && (f.getName().startsWith("wine-") || f.getName().startsWith("proton-"))) {
                    if (new File(f, "bin").exists() || new File(f, "lib").exists()) {
                        installed.add(f.getName());
                    }
                }
            }
        }

        File wineContents = ContentsManager.getContentTypeDir(context, ContentProfile.ContentType.CONTENT_TYPE_WINE);
        File[] wineDirs = wineContents.listFiles();
        if (wineDirs != null) {
            for (File dir : wineDirs) {
                if (new File(dir, ContentsManager.PROFILE_NAME).exists() || (new File(dir, "bin").exists() && new File(dir, "lib").exists())) {
                    if (!installed.contains(dir.getName())) installed.add(dir.getName());
                }
            }
        }

        File protonContents = ContentsManager.getContentTypeDir(context, ContentProfile.ContentType.CONTENT_TYPE_PROTON);
        File[] protonDirs = protonContents.listFiles();
        if (protonDirs != null) {
            for (File dir : protonDirs) {
                if (new File(dir, ContentsManager.PROFILE_NAME).exists() || (new File(dir, "bin").exists() && new File(dir, "lib").exists())) {
                    if (!installed.contains(dir.getName())) installed.add(dir.getName());
                }
            }
        }

        return installed;
    }

    private static AlertDialog sActiveWelcomeDialog = null;
    private static boolean sPromptShownThisSession = false;

    private static final String AUTO_SETUP_COMPLETE_KEY = "auto_runtime_container_setup_complete";
    private static final String BUNDLED_RUNTIME_ASSET =
            "bundled_runtime/exp-cachyos-11.0-20261005-x86_64.tzst";
    private static final long BUNDLED_RUNTIME_MIN_FREE_BYTES = 350L * 1024L * 1024L;
    private static final String BUNDLED_RUNTIME_VERSION_NAME = WineInfo.BUNDLED_PROTON11_VERSION_NAME;
    private static final String BUNDLED_RUNTIME_INSTALL_ID = WineInfo.BUNDLED_PROTON11_INSTALL_IDENTIFIER;
    private static final int BUNDLED_RUNTIME_VERSION_CODE = 3;
    private static volatile boolean sAutomaticSetupInProgress = false;
    private static boolean sAutomaticSetupAttemptedThisSession = false;
    private static boolean sCreateDefaultContainerAfterBundledInstall = true;

    /** Receives the result of the local, APK-bundled Proton 11 setup. */
    public interface BundledRuntimeSetupListener {
        void onComplete(boolean ready, String message);
    }

    private static final ArrayList<WeakReference<BundledRuntimeSetupListener>> sRuntimeSetupListeners =
            new ArrayList<>();

    /**
     * Makes the bundled runtime available without opening Wine Manager or downloading
     * a runtime on the device. Import flows can register here and resume after setup.
     */
    public static void ensureBundledRuntimeReady(Activity activity, BundledRuntimeSetupListener listener) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;

        com.winlator.cmod.xenvironment.RootFs rootFs =
                com.winlator.cmod.xenvironment.RootFs.find(activity);
        if (!rootFs.isValid()
                || rootFs.getVersion() < com.winlator.cmod.xenvironment.RootFsInstaller.LATEST_VERSION) {
            if (listener != null) {
                activity.runOnUiThread(() -> listener.onComplete(false, "Android compatibility filesystem is not ready yet."));
            }
            return;
        }

        ContentsManager contentsManager = new ContentsManager(activity);
        if (isBundledRuntimeInstalled(activity, contentsManager)) {
            if (listener != null) {
                activity.runOnUiThread(() -> listener.onComplete(true, "Bundled Proton 11 is ready."));
            }
            return;
        }

        synchronized (WineDownloader.class) {
            if (listener != null) {
                sRuntimeSetupListeners.add(new WeakReference<>(listener));
            }
            if (sAutomaticSetupInProgress) return;
            sAutomaticSetupAttemptedThisSession = false;
        }
        checkFirstLaunchWineSetup(activity);
    }

    private static void notifyRuntimeSetupListeners(Activity activity, boolean ready, String message) {
        Runnable dispatch = () -> {
            ArrayList<BundledRuntimeSetupListener> listeners = new ArrayList<>();
            synchronized (WineDownloader.class) {
                for (WeakReference<BundledRuntimeSetupListener> reference : sRuntimeSetupListeners) {
                    BundledRuntimeSetupListener listener = reference.get();
                    if (listener != null) listeners.add(listener);
                }
                sRuntimeSetupListeners.clear();
            }
            for (BundledRuntimeSetupListener listener : listeners) {
                try {
                    listener.onComplete(ready, message);
                } catch (Exception error) {
                    Log.w(TAG, "A bundled-runtime setup listener could not be notified.", error);
                }
            }
        };
        if (activity != null && !activity.isFinishing() && !activity.isDestroyed()) {
            activity.runOnUiThread(dispatch);
        } else {
            new android.os.Handler(android.os.Looper.getMainLooper()).post(dispatch);
        }
    }

    /**
     * First-run setup uses only the pinned runtime packaged in the APK.
     * It never opens the remote Wine catalog and never downloads a runtime.
     * Existing user containers and their game data are left untouched.
     */
    public static synchronized void checkFirstLaunchWineSetup(Activity activity) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        if (sAutomaticSetupInProgress || sAutomaticSetupAttemptedThisSession) return;

        SharedPreferences preferences = PreferenceManager.getDefaultSharedPreferences(activity);

        com.winlator.cmod.xenvironment.RootFs rootFs =
                com.winlator.cmod.xenvironment.RootFs.find(activity);
        if (!rootFs.isValid()
                || rootFs.getVersion() < com.winlator.cmod.xenvironment.RootFsInstaller.LATEST_VERSION) return;

        com.winlator.cmod.container.ContainerManager manager =
                new com.winlator.cmod.container.ContainerManager(activity);
        boolean hasExistingContainers = !manager.getContainers().isEmpty();
        ContentsManager contentsManager = new ContentsManager(activity);
        boolean bundledRuntimeReady = isBundledRuntimeInstalled(activity, contentsManager);

        // A previous release marked first-run setup complete when any legacy
        // container existed. Still install the bundled runtime once, without
        // touching those containers.
        if (preferences.getBoolean(AUTO_SETUP_COMPLETE_KEY, false) && bundledRuntimeReady && hasExistingContainers) return;

        sAutomaticSetupAttemptedThisSession = true;
        sAutomaticSetupInProgress = true;
        sCreateDefaultContainerAfterBundledInstall = !hasExistingContainers;

        if (bundledRuntimeReady) {
            if (hasExistingContainers) {
                preferences.edit().putBoolean(AUTO_SETUP_COMPLETE_KEY, true)
                        .putBoolean("first_wine_prompt_shown", true).apply();
                sAutomaticSetupInProgress = false;
                notifyRuntimeSetupListeners(activity, true, "Bundled Proton 11 is ready.");
            } else {
                createDefaultContainerAutomatically(activity, BUNDLED_RUNTIME_INSTALL_ID);
            }
        } else {
            installBundledRuntime(activity);
        }
    }

    /** Retry the built-in runtime setup after a previous first-run attempt failed. */
    public static synchronized void retryBundledRuntimeSetup(Activity activity) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        if (sAutomaticSetupInProgress) {
            AppUtils.showToast(activity, "Built-in Proton 11 setup is already running.");
            return;
        }

        sAutomaticSetupAttemptedThisSession = false;
        PreferenceManager.getDefaultSharedPreferences(activity).edit()
                .putBoolean(AUTO_SETUP_COMPLETE_KEY, false)
                .apply();
        checkFirstLaunchWineSetup(activity);
    }

    private static boolean isBundledRuntimeInstalled(Context context, ContentsManager contentsManager) {
        ContentProfile expected = new ContentProfile();
        expected.type = ContentProfile.ContentType.CONTENT_TYPE_PROTON;
        expected.verName = BUNDLED_RUNTIME_VERSION_NAME;
        expected.verCode = BUNDLED_RUNTIME_VERSION_CODE;
        File installDir = ContentsManager.getInstallDir(context, expected);
        ContentProfile installed = contentsManager.readProfile(new File(installDir, ContentsManager.PROFILE_NAME));
        return isValidBundledRuntimePayload(installDir, installed);
    }

    private static boolean isValidBundledRuntimePayload(File runtimeDir, ContentProfile profile) {
        if (runtimeDir == null || profile == null
                || profile.type != ContentProfile.ContentType.CONTENT_TYPE_PROTON
                || profile.verCode != BUNDLED_RUNTIME_VERSION_CODE
                || profile.verName == null
                || !profile.verName.toLowerCase(Locale.ROOT).contains("x86_64")
                || profile.verName.toLowerCase(Locale.ROOT).contains("arm64ec")) return false;

        String binPath = profile.wineBinPath == null || profile.wineBinPath.isEmpty()
                ? "bin" : profile.wineBinPath;
        String libPath = profile.wineLibPath == null || profile.wineLibPath.isEmpty()
                ? "lib" : profile.wineLibPath;
        String prefixPack = profile.winePrefixPack == null || profile.winePrefixPack.isEmpty()
                ? "prefixPack.txz" : profile.winePrefixPack;

        if (new File(binPath).isAbsolute() || new File(libPath).isAbsolute()
                || new File(prefixPack).isAbsolute()
                || binPath.contains("..") || libPath.contains("..") || prefixPack.contains("..")) return false;

        // ContainerManager currently resolves the prefix from this exact root-level
        // filename, so validate the same path before registering the package.
        return new File(runtimeDir, binPath).isDirectory()
                && new File(runtimeDir, binPath + "/wine").isFile()
                && new File(runtimeDir, libPath).isDirectory()
                && new File(runtimeDir, prefixPack).isFile()
                && new File(runtimeDir, "prefixPack.txz").isFile();
    }

    private static void installBundledRuntime(Activity activity) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            sAutomaticSetupInProgress = false;
            return;
        }

        long availableBytes = new android.os.StatFs(activity.getFilesDir().getAbsolutePath()).getAvailableBytes();
        if (availableBytes < BUNDLED_RUNTIME_MIN_FREE_BYTES) {
            sAutomaticSetupInProgress = false;
            automaticSetupFailed(activity,
                    "Proton 11 needs about 313 MiB after extraction. Keep at least 350 MiB free in internal app storage, then retry.");
            return;
        }

        android.app.ProgressDialog progressDialog = new android.app.ProgressDialog(activity);
        progressDialog.setMessage("Preparing the built-in Proton 11 runtime...");
        progressDialog.setIndeterminate(true);
        progressDialog.setCancelable(false);
        progressDialog.show();

        Executors.newSingleThreadExecutor().execute(() -> {
            ContentsManager contentsManager = new ContentsManager(activity);
            File stagingDir = new File(activity.getCacheDir(), "bundled-proton11-stage");
            try {
                contentsManager.extraContentAsset(BUNDLED_RUNTIME_ASSET, stagingDir,
                        new ContentsManager.OnInstallFinishedCallback() {
                    @Override
                    public void onFailed(ContentsManager.InstallFailedReason reason, Exception error) {
                        FileUtils.delete(stagingDir);
                        activity.runOnUiThread(() -> {
                            if (progressDialog.isShowing()) progressDialog.dismiss();
                            automaticSetupFailed(activity,
                                    "The built-in Proton 11 archive could not be extracted (" + reason + ").");
                        });
                    }

                    @Override
                    public void onSucceed(ContentProfile profile) {
                        try {
                            if (profile == null
                                    || profile.type != ContentProfile.ContentType.CONTENT_TYPE_PROTON
                                    || profile.verCode != BUNDLED_RUNTIME_VERSION_CODE
                                    || profile.verName == null
                                    || !profile.verName.toLowerCase(Locale.ROOT).contains("x86_64")
                                    || profile.verName.toLowerCase(Locale.ROOT).contains("arm64ec")) {
                                throw new IllegalStateException("The bundled archive is not the expected Proton 11 x86_64 profile.");
                            }

                            if (!isValidBundledRuntimePayload(stagingDir, profile)) {
                                throw new IllegalStateException("The bundled Proton runtime is missing required bin, lib, wine, or prefix files.");
                            }

                            File profileFile = new File(stagingDir, ContentsManager.PROFILE_NAME);
                            String profileText = FileUtils.readString(profileFile);
                            if (profileText == null || profileText.isEmpty()) {
                                throw new IllegalStateException("The bundled runtime manifest is unreadable.");
                            }
                            JSONObject manifest = new JSONObject(profileText);
                            manifest.put("versionName", BUNDLED_RUNTIME_VERSION_NAME);
                            if (manifest.has("verName")) manifest.put("verName", BUNDLED_RUNTIME_VERSION_NAME);
                            manifest.put("versionCode", BUNDLED_RUNTIME_VERSION_CODE);
                            if (manifest.has("verCode")) manifest.put("verCode", BUNDLED_RUNTIME_VERSION_CODE);
                            if (!FileUtils.writeString(profileFile, manifest.toString())) {
                                throw new IllegalStateException("Unable to register the bundled runtime manifest.");
                            }

                            profile.verName = BUNDLED_RUNTIME_VERSION_NAME;
                            contentsManager.finishInstallContent(profile, stagingDir,
                                    new ContentsManager.OnInstallFinishedCallback() {
                                @Override
                                public void onFailed(ContentsManager.InstallFailedReason reason, Exception error) {
                                    FileUtils.delete(stagingDir);
                                    activity.runOnUiThread(() -> {
                                        if (progressDialog.isShowing()) progressDialog.dismiss();
                                        automaticSetupFailed(activity,
                                                "The built-in Proton 11 runtime could not be installed (" + reason + ").");
                                    });
                                }

                                @Override
                                public void onSucceed(ContentProfile installedProfile) {
                                    contentsManager.syncContents();
                                    activity.runOnUiThread(() -> {
                                        if (progressDialog.isShowing()) progressDialog.dismiss();
                                        if (sCreateDefaultContainerAfterBundledInstall) {
                                            createDefaultContainerAutomatically(activity, BUNDLED_RUNTIME_INSTALL_ID);
                                        } else {
                                            SharedPreferences preferences =
                                                    PreferenceManager.getDefaultSharedPreferences(activity);
                                            preferences.edit().putBoolean(AUTO_SETUP_COMPLETE_KEY, true)
                                                    .putBoolean("first_wine_prompt_shown", true).apply();
                                            sAutomaticSetupInProgress = false;
                                            AppUtils.showToast(activity, "Bundled Proton 11 is ready. Existing containers were preserved.");
                                            notifyRuntimeSetupListeners(activity, true, "Bundled Proton 11 is ready.");
                                        }
                                    });
                                }
                            });
                        } catch (Exception error) {
                            Log.e(TAG, "Bundled Proton 11 validation/install failed", error);
                            FileUtils.delete(stagingDir);
                            activity.runOnUiThread(() -> {
                                if (progressDialog.isShowing()) progressDialog.dismiss();
                                automaticSetupFailed(activity, "The built-in Proton 11 runtime failed validation: "
                                        + error.getMessage());
                            });
                        }
                    }
                });
            } catch (Exception error) {
                Log.e(TAG, "Unable to prepare built-in Proton 11 runtime", error);
                FileUtils.delete(stagingDir);
                activity.runOnUiThread(() -> {
                    if (progressDialog.isShowing()) progressDialog.dismiss();
                    automaticSetupFailed(activity, "Unable to prepare the built-in Proton 11 runtime: "
                            + error.getMessage());
                });
            }
        });
    }

    private static void createDefaultContainerAutomatically(Activity activity, String wineVersion) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            sAutomaticSetupInProgress = false;
            return;
        }
        if (wineVersion == null || wineVersion.trim().isEmpty()) {
            automaticSetupFailed(activity, "No compatible Wine/Proton runtime is available.");
            return;
        }

        com.winlator.cmod.container.ContainerManager manager =
                new com.winlator.cmod.container.ContainerManager(activity);
        SharedPreferences preferences = PreferenceManager.getDefaultSharedPreferences(activity);

        // Re-check immediately before creation; this prevents duplicate containers if startup
        // callbacks arrive from both MainActivity and ContainersFragment.
        if (!manager.getContainers().isEmpty()) {
            preferences.edit().putBoolean(AUTO_SETUP_COMPLETE_KEY, true)
                    .putBoolean("first_wine_prompt_shown", true).apply();
            sAutomaticSetupInProgress = false;
            return;
        }

        android.app.ProgressDialog progressDialog = new android.app.ProgressDialog(activity);
        progressDialog.setMessage("Creating the default Windows container...");
        progressDialog.setIndeterminate(true);
        progressDialog.setCancelable(false);
        progressDialog.show();

        try {
            ContentsManager contentsManager = new ContentsManager(activity);
            contentsManager.syncContents();

            com.winlator.cmod.core.WineInfo wineInfo =
                    com.winlator.cmod.core.WineInfo.fromIdentifier(activity, contentsManager, wineVersion);

            JSONObject data = new JSONObject();
            data.put("name", "Container-1");
            data.put("screenSize", "960x544");
            data.put("wineVersion", wineVersion);
            // Box64 path by design; don't auto-create FEXCore/ARM64EC containers.
            data.put("emulator", "Box64");
            data.put("startupSelection",
                    com.winlator.cmod.container.Container.STARTUP_SELECTION_ESSENTIAL);
            data.put("box64Preset", com.winlator.cmod.box64.Box64Preset.PERFORMANCE_STABILITY);

            manager.createContainerAsync(data, contentsManager, container -> {
                if (progressDialog.isShowing()) progressDialog.dismiss();

                if (container == null) {
                    automaticSetupFailed(activity,
                            "The runtime is installed, but its prefix template could not create a container.");
                    return;
                }

                manager.activateContainer(container);
                container.saveData();
                preferences.edit().putBoolean(AUTO_SETUP_COMPLETE_KEY, true)
                        .putBoolean("first_wine_prompt_shown", true)
                        .putString("auto_setup_wine_version", wineVersion).apply();

                sAutomaticSetupInProgress = false;
                AppUtils.showToast(activity, "Runtime and default container are ready.");
                notifyRuntimeSetupListeners(activity, true, "Bundled Proton 11 and the default container are ready.");
            });
        } catch (Exception error) {
            if (progressDialog.isShowing()) progressDialog.dismiss();
            Log.e(TAG, "Automatic container creation failed", error);
            automaticSetupFailed(activity, "Unable to create the default container: " + error.getMessage());
        }
    }

    private static void handleAutomaticSetupFailure(Activity activity, ContentDialog dialog, String message) {
        if (dialog != null && dialog.isShowing()) dialog.dismiss();
        automaticSetupFailed(activity, message);
    }

    private static void automaticSetupFailed(Activity activity, String message) {
        sAutomaticSetupInProgress = false;
        notifyRuntimeSetupListeners(activity, false, message);
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;

        new AlertDialog.Builder(activity)
                .setTitle("Built-in Proton 11 setup failed")
                .setMessage(message + "\n\nNo runtime was downloaded. Check available storage or reinstall the APK containing the verified runtime asset.")
                .setPositiveButton("OK", null)
                .show();
    }

    public static void showDownloadDialog(Activity activity, Runnable onInstalledCallback) {
        if (activity == null || activity.isFinishing()) return;

        SharedPreferences sp = PreferenceManager.getDefaultSharedPreferences(activity);
        boolean isDarkMode = ThemeManager.isDarkMode(activity);

        ContentDialog dialog = new ContentDialog(activity, R.layout.wine_downloader_dialog);
        dialog.setTitle("Windows Runtime Setup");
        dialog.setIcon(R.drawable.icon_wine);

        View contentView = dialog.getContentView();
        Spinner sCatalogSource = contentView.findViewById(R.id.SCatalogSource);
        ImageButton btRefreshSources = contentView.findViewById(R.id.BTRefreshSources);
        ProgressBar pbLoading = contentView.findViewById(R.id.PBSourcesLoading);
        TextView tvEmptyList = contentView.findViewById(R.id.TVEmptyList);
        ListView lvWineList = contentView.findViewById(R.id.LVWineList);

        LinearLayout llProgress = contentView.findViewById(R.id.LLDownloadProgressPanel);
        TextView tvProgressTitle = contentView.findViewById(R.id.TVProgressTitle);
        ProgressBar pbDownload = contentView.findViewById(R.id.PBDownload);
        TextView tvProgressStatus = contentView.findViewById(R.id.TVProgressStatus);
        TextView tvProgressPercent = contentView.findViewById(R.id.TVProgressPercent);

        // Catalog sources in Container Wine Downloader
        String[] catalogs = {
            "☁️ Bannerlator Nightlies",
            "☁️ WinNative Components",
            "☁️ StevenMXZ Contents",
            "🌐 Custom Catalog URL...",
            "📁 Installed on Device"
        };

        ArrayAdapter<String> catalogAdapter = new ArrayAdapter<String>(activity, R.layout.custom_spinner_item, catalogs) {
            @NonNull
            @Override
            public View getView(int position, @Nullable View convertView, @NonNull ViewGroup parent) {
                View v = super.getView(position, convertView, parent);
                if (v instanceof TextView) {
                    ((TextView) v).setTextColor(isDarkMode ? Color.WHITE : Color.BLACK);
                }
                return v;
            }
        };
        catalogAdapter.setDropDownViewResource(R.layout.custom_spinner_dropdown_item);
        sCatalogSource.setAdapter(catalogAdapter);
        sCatalogSource.setPopupBackgroundResource(isDarkMode ? R.drawable.content_dialog_background_dark : R.drawable.content_dialog_background);

        final String[] activeCatalogUrl = new String[]{ContentsManager.BANNERLATOR_PROFILES};

        Runnable[] loaderHolder = new Runnable[1];

        loaderHolder[0] = () -> {
            int pos = sCatalogSource.getSelectedItemPosition();
            if (pos == 4) {
                // Installed on device
                pbLoading.setVisibility(View.GONE);
                List<String> installed = getInstalledWineVersions(activity);
                if (installed.isEmpty()) {
                    tvEmptyList.setText("No Wine or Proton runtimes installed.");
                    tvEmptyList.setVisibility(View.VISIBLE);
                    lvWineList.setVisibility(View.GONE);
                } else {
                    tvEmptyList.setVisibility(View.GONE);
                    lvWineList.setVisibility(View.VISIBLE);
                    InstalledWineAdapter installedAdapter = new InstalledWineAdapter(activity, installed, (verName) -> {
                        new AlertDialog.Builder(activity)
                            .setTitle("Delete " + verName + "?")
                            .setMessage("Remove this Windows compatibility runtime from NXFORGE FUSION?")
                            .setPositiveButton("Delete", (d, w) -> {
                                deleteWineVersion(activity, verName);
                                AppUtils.showToast(activity, verName + " removed.");
                                loaderHolder[0].run();
                                if (onInstalledCallback != null) onInstalledCallback.run();
                            })
                            .setNegativeButton("Cancel", null)
                            .show();
                    });
                    lvWineList.setAdapter(installedAdapter);
                }
            } else {
                // Online Content Source
                pbLoading.setVisibility(View.VISIBLE);
                tvEmptyList.setVisibility(View.GONE);
                lvWineList.setVisibility(View.GONE);

                String fetchUrl = activeCatalogUrl[0];
                Executors.newSingleThreadExecutor().execute(() -> {
                    List<CloudWineOption> wineItems = fetchRemoteWineList(fetchUrl);
                    activity.runOnUiThread(() -> {
                        pbLoading.setVisibility(View.GONE);
                        if (wineItems.isEmpty()) {
                            tvEmptyList.setText("No Wine or Proton packages found in this source.");
                            tvEmptyList.setVisibility(View.VISIBLE);
                            lvWineList.setVisibility(View.GONE);
                        } else {
                            tvEmptyList.setVisibility(View.GONE);
                            lvWineList.setVisibility(View.VISIBLE);
                            List<String> currentInstalled = getInstalledWineVersions(activity);
                            WinePackageAdapter adapter = new WinePackageAdapter(activity, wineItems, currentInstalled, (option) -> {
                                startDownload(activity, option, dialog, llProgress, tvProgressTitle, pbDownload, tvProgressStatus, tvProgressPercent, onInstalledCallback);
                            });
                            lvWineList.setAdapter(adapter);
                        }
                    });
                });
            }
        };

        sCatalogSource.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (position == 0) {
                    activeCatalogUrl[0] = ContentsManager.BANNERLATOR_PROFILES;
                    loaderHolder[0].run();
                } else if (position == 1) {
                    activeCatalogUrl[0] = ContentsManager.WINNATIVE_PROFILES;
                    loaderHolder[0].run();
                } else if (position == 2) {
                    activeCatalogUrl[0] = ContentsManager.STEVENMXZ_PROFILES;
                    loaderHolder[0].run();
                } else if (position == 3) {
                    // Custom Catalog URL prompt
                    String saved = sp.getString("downloadable_contents_url", ContentsManager.BANNERLATOR_PROFILES);
                    final EditText input = new EditText(activity);
                    input.setHint("https://example.com/contents.json");
                    input.setText(saved);
                    new AlertDialog.Builder(activity)
                        .setTitle("Custom Catalog URL")
                        .setMessage("Enter the URL to a contents.json repository:")
                        .setView(input)
                        .setPositiveButton("Load", (d, w) -> {
                            String custom = input.getText().toString().trim();
                            if (!custom.isEmpty()) {
                                sp.edit().putString("downloadable_contents_url", custom).apply();
                                activeCatalogUrl[0] = custom;
                                loaderHolder[0].run();
                            }
                        })
                        .setNegativeButton("Cancel", (d, w) -> {
                            sCatalogSource.setSelection(0);
                        })
                        .show();
                } else if (position == 4) {
                    loaderHolder[0].run();
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });

        btRefreshSources.setOnClickListener(v -> loaderHolder[0].run());

        dialog.show();
    }

    private static void startDownload(Activity activity, CloudWineOption option, ContentDialog dialog,
                                      LinearLayout llProgress, TextView tvProgressTitle, ProgressBar pbDownload,
                                      TextView tvProgressStatus, TextView tvProgressPercent, Runnable onInstalledCallback) {

        String title = option.title;
        String versionName = option.targetVersionName;
        String urlStr = option.runtimeUrl;
        String patternUrl = option.patternUrl;

        llProgress.setVisibility(View.VISIBLE);
        tvProgressTitle.setText("Downloading " + title);
        pbDownload.setIndeterminate(false);
        pbDownload.setProgress(0);
        tvProgressStatus.setText("Connecting to repository...");
        tvProgressPercent.setText("0%");

        Executors.newSingleThreadExecutor().execute(() -> {
            File wcpFile = null;
            File patternFile = null;
            try {
                File cacheDir = activity.getCacheDir();
                String ext = urlStr.endsWith(".tzst") ? ".tzst" : (urlStr.endsWith(".tar.xz") ? ".tar.xz" : ".wcp");
                wcpFile = new File(cacheDir, versionName + "_" + System.currentTimeMillis() + ext);

                File finalWcpFile = wcpFile;
                downloadFileWithDetailedProgress(urlStr, wcpFile, (progress, readBytes, totalBytes) -> {
                    activity.runOnUiThread(() -> {
                        pbDownload.setProgress(progress);
                        tvProgressPercent.setText(progress + "%");
                        String statusStr = String.format(Locale.US, "%.1f MB / %.1f MB", (readBytes / (1024.0 * 1024.0)), (totalBytes / (1024.0 * 1024.0)));
                        tvProgressStatus.setText("Downloading runtime: " + statusStr);
                    });
                });

                // Download container pattern if URL provided
                if (patternUrl != null && !patternUrl.isEmpty()) {
                    activity.runOnUiThread(() -> {
                        tvProgressTitle.setText("Preparing the game runtime for " + title);
                        tvProgressStatus.setText("Connecting to pattern archive...");
                        pbDownload.setProgress(0);
                        tvProgressPercent.setText("0%");
                    });

                    patternFile = new File(cacheDir, versionName + "_container_pattern_" + System.currentTimeMillis() + ".tzst");
                    File finalPatternFile = patternFile;
                    downloadFileWithDetailedProgress(patternUrl, patternFile, (progress, readBytes, totalBytes) -> {
                        activity.runOnUiThread(() -> {
                            pbDownload.setProgress(progress);
                            tvProgressPercent.setText(progress + "%");
                            String statusStr = String.format(Locale.US, "%.1f MB / %.1f MB", (readBytes / (1024.0 * 1024.0)), (totalBytes / (1024.0 * 1024.0)));
                            tvProgressStatus.setText("Downloading pattern: " + statusStr);
                        });
                    });
                }

                File finalSavedPatternFile = patternFile;

                activity.runOnUiThread(() -> {
                    pbDownload.setIndeterminate(true);
                    tvProgressTitle.setText("Installing " + title);
                    tvProgressStatus.setText("Extracting & registering runtime packages...");
                });

                ContentsManager contentsManager = new ContentsManager(activity);
                contentsManager.extraContentFile(Uri.fromFile(wcpFile), new ContentsManager.OnInstallFinishedCallback() {
                    @Override
                    public void onFailed(ContentsManager.InstallFailedReason reason, Exception e) {
                        FileUtils.delete(finalWcpFile);
                        if (finalSavedPatternFile != null) FileUtils.delete(finalSavedPatternFile);
                        activity.runOnUiThread(() -> {
                            llProgress.setVisibility(View.GONE);
                            AppUtils.showToast(activity, "Installation failed: " + reason);
                            if (sAutomaticSetupInProgress) {
                                handleAutomaticSetupFailure(activity, dialog,
                                        "Runtime package installation failed (" + reason + ").");
                            }
                        });
                    }

                    @Override
                    public void onSucceed(ContentProfile profile) {
                        contentsManager.finishInstallContent(profile, new ContentsManager.OnInstallFinishedCallback() {
                            @Override
                            public void onFailed(ContentsManager.InstallFailedReason reason, Exception e) {
                                FileUtils.delete(finalWcpFile);
                                if (finalSavedPatternFile != null) FileUtils.delete(finalSavedPatternFile);
                                activity.runOnUiThread(() -> {
                                    llProgress.setVisibility(View.GONE);
                                    AppUtils.showToast(activity, "Installation failed: " + reason);
                                    if (sAutomaticSetupInProgress) {
                                        handleAutomaticSetupFailure(activity, dialog,
                                                "Runtime registration failed (" + reason + ").");
                                    }
                                });
                            }

                            @Override
                            public void onSucceed(ContentProfile profile) {
                                FileUtils.delete(finalWcpFile);

                                // Cache container pattern to disk
                                if (finalSavedPatternFile != null && finalSavedPatternFile.exists()) {
                                    File patternsDir = new File(activity.getFilesDir(), "contents/patterns");
                                    if (!patternsDir.exists()) patternsDir.mkdirs();
                                    FileUtils.copy(finalSavedPatternFile, new File(patternsDir, versionName + "_container_pattern.tzst"));

                                    File optDir = new File(com.winlator.cmod.xenvironment.RootFs.find(activity).getRootDir(), "opt/" + versionName);
                                    if (optDir.exists()) {
                                        FileUtils.copy(finalSavedPatternFile, new File(optDir, "prefixPack.tzst"));
                                        FileUtils.copy(finalSavedPatternFile, new File(optDir, "container_pattern.tzst"));
                                    }

                                    if (profile != null) {
                                        File installDir = ContentsManager.getInstallDir(activity, profile);
                                        if (installDir.exists()) {
                                            FileUtils.copy(finalSavedPatternFile, new File(installDir, "prefixPack.tzst"));
                                            FileUtils.copy(finalSavedPatternFile, new File(installDir, "container_pattern.tzst"));
                                        }
                                    }
                                    FileUtils.delete(finalSavedPatternFile);
                                }

                                contentsManager.syncContents();
                                activity.runOnUiThread(() -> {
                                    llProgress.setVisibility(View.GONE);
                                    AppUtils.showToast(activity, title + " installed successfully!");
                                    if (onInstalledCallback != null) onInstalledCallback.run();
                                    if (dialog != null && dialog.isShowing()) dialog.dismiss();
                                });
                            }
                        });
                    }
                });

            } catch (Exception e) {
                Log.e(TAG, "Download error", e);
                if (wcpFile != null) FileUtils.delete(wcpFile);
                if (patternFile != null) FileUtils.delete(patternFile);
                activity.runOnUiThread(() -> {
                    llProgress.setVisibility(View.GONE);
                    AppUtils.showToast(activity, "Download failed: " + e.getMessage());
                    if (sAutomaticSetupInProgress) {
                        handleAutomaticSetupFailure(activity, dialog,
                                "Runtime download failed: " + e.getMessage());
                    }
                });
            }
        });
    }

    private static List<CloudWineOption> fetchRemoteWineList(String repoUrl) {
        List<CloudWineOption> list = new ArrayList<>();
        try {
            URL url = new URL(repoUrl);
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 NXFORGE-FUSION");
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(20000);

            if (conn.getResponseCode() == HttpURLConnection.HTTP_OK) {
                BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) sb.append(line);
                reader.close();

                JSONArray array = new JSONArray(sb.toString());
                for (int i = 0; i < array.length(); i++) {
                    JSONObject obj = array.getJSONObject(i);
                    String remoteUrl = obj.optString("remoteUrl", obj.optString("url", ""));
                    if (remoteUrl.isEmpty()) continue;

                    String type = obj.optString("type", "").toLowerCase(Locale.US);
                    String verName = obj.optString("verName", obj.optString("versionName", obj.optString("name", "")));
                    String desc = obj.optString("description", obj.optString("desc", ""));

                    String lowerName = verName.toLowerCase(Locale.US);
                    String lowerType = type.toLowerCase(Locale.US);
                    String lowerUrl = remoteUrl.toLowerCase(Locale.US);

                    // STRICT FILTER: Exclude graphics wrappers, drivers, utilities that contain "proton" in their name (e.g. vkd3d-proton)
                    if (lowerName.contains("vkd3d") || lowerName.contains("dxvk") || lowerName.contains("d8vk") ||
                        lowerName.contains("d9vk") || lowerName.contains("d7vk") || lowerName.contains("box64") ||
                        lowerName.contains("wowbox64") || lowerName.contains("turnip") || lowerName.contains("mesa") ||
                        lowerName.contains("adreno") || lowerName.contains("driver") || lowerName.contains("soundfont") ||
                        lowerName.contains("fex") || lowerType.contains("vkd3d") || lowerType.contains("dxvk") ||
                        lowerType.contains("driver") || lowerType.contains("box64") || lowerType.contains("fex")) {
                        continue;
                    }

                    // Must genuinely be Wine or Proton runtime
                    boolean isWineOrProton = lowerType.equals("wine") || lowerType.equals("proton") ||
                                            lowerName.startsWith("proton") || lowerName.startsWith("wine") ||
                                            lowerName.startsWith("ge-proton") || lowerUrl.contains("/proton-") ||
                                            lowerUrl.contains("/wine-");

                    if (isWineOrProton) {
                        String cleanTitle = verName;
                        String cleanDesc = desc.isEmpty() ? (lowerName.contains("proton") ? "Proton Compatibility Runtime" : "Wine Runtime Package") : desc;
                        list.add(new CloudWineOption(cleanTitle, verName, remoteUrl, cleanDesc));
                    }
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Failed to fetch remote repository", e);
        }

        return list;
    }

    private static void deleteWineVersion(Context context, String verName) {
        File optDir = new File(com.winlator.cmod.xenvironment.RootFs.find(context).getRootDir(), "opt/" + verName);
        if (optDir.exists()) FileUtils.delete(optDir);

        File wineDir = new File(ContentsManager.getContentTypeDir(context, ContentProfile.ContentType.CONTENT_TYPE_WINE), verName);
        if (wineDir.exists()) FileUtils.delete(wineDir);

        File protonDir = new File(ContentsManager.getContentTypeDir(context, ContentProfile.ContentType.CONTENT_TYPE_PROTON), verName);
        if (protonDir.exists()) FileUtils.delete(protonDir);
    }

    private interface DetailedProgressCallback {
        void onProgress(int percent, long readBytes, long totalBytes);
    }

    private static void downloadFileWithDetailedProgress(String fileUrl, File destination, DetailedProgressCallback callback) throws Exception {
        URL url = new URL(fileUrl);
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setRequestProperty("User-Agent", "Mozilla/5.0 WinlatorMali");
        conn.setConnectTimeout(25000);
        conn.setReadTimeout(60000);

        // Follow redirects
        int status = conn.getResponseCode();
        if (status == HttpURLConnection.HTTP_MOVED_TEMP || status == HttpURLConnection.HTTP_MOVED_PERM || status == 307 || status == 308) {
            String newUrl = conn.getHeaderField("Location");
            conn = (HttpURLConnection) new URL(newUrl).openConnection();
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 WinlatorMali");
        }

        long contentLength = conn.getContentLengthLong();
        try (InputStream is = conn.getInputStream(); FileOutputStream fos = new FileOutputStream(destination)) {
            byte[] buffer = new byte[65536];
            int read;
            long totalRead = 0;
            long lastNotify = 0;

            while ((read = is.read(buffer)) != -1) {
                fos.write(buffer, 0, read);
                totalRead += read;
                long now = System.currentTimeMillis();
                if (now - lastNotify > 100 || totalRead == contentLength) {
                    lastNotify = now;
                    int percent = contentLength > 0 ? (int) ((totalRead * 100) / contentLength) : 0;
                    if (callback != null) callback.onProgress(percent, totalRead, contentLength);
                }
            }
        }
    }

    // Wine Packages Adapter
    private static class WinePackageAdapter extends ArrayAdapter<CloudWineOption> {
        private final List<String> installedVersions;
        private final CuratedCallback onAction;

        public interface CuratedCallback {
            void call(CloudWineOption item);
        }

        public WinePackageAdapter(Context context, List<CloudWineOption> items, List<String> installedVersions, CuratedCallback onAction) {
            super(context, 0, items);
            this.installedVersions = installedVersions;
            this.onAction = onAction;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            if (convertView == null) {
                convertView = LayoutInflater.from(getContext()).inflate(R.layout.wine_downloader_list_item, parent, false);
            }

            CloudWineOption item = getItem(position);
            if (item == null) return convertView;

            TextView tvTitle = convertView.findViewById(R.id.TVWineItemTitle);
            TextView tvSub = convertView.findViewById(R.id.TVWineItemSubtitle);
            Button btAction = convertView.findViewById(R.id.BTWineItemAction);
            ImageButton btDelete = convertView.findViewById(R.id.BTWineItemDelete);
            ImageView ivIcon = convertView.findViewById(R.id.IVWineItemIcon);

            tvTitle.setText(item.title);
            tvSub.setText(item.description);

            boolean isInstalled = false;
            for (String inst : installedVersions) {
                if (inst.equalsIgnoreCase(item.targetVersionName) || inst.contains(item.targetVersionName) || item.targetVersionName.contains(inst)) {
                    isInstalled = true;
                    break;
                }
            }

            if (isInstalled) {
                btAction.setText("Installed");
                btAction.setEnabled(false);
                btAction.setAlpha(0.5f);
            } else {
                btAction.setText("Get");
                btAction.setEnabled(true);
                btAction.setAlpha(1.0f);
                btAction.setOnClickListener(v -> {
                    if (onAction != null) onAction.call(item);
                });
            }

            btDelete.setVisibility(View.GONE);
            return convertView;
        }
    }

    // Installed List Adapter
    private static class InstalledWineAdapter extends ArrayAdapter<String> {
        private final InstalledCallback onDelete;

        public interface InstalledCallback {
            void call(String item);
        }

        public InstalledWineAdapter(Context context, List<String> items, InstalledCallback onDelete) {
            super(context, 0, items);
            this.onDelete = onDelete;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            if (convertView == null) {
                convertView = LayoutInflater.from(getContext()).inflate(R.layout.wine_downloader_list_item, parent, false);
            }

            String verName = getItem(position);
            if (verName == null) return convertView;

            TextView tvTitle = convertView.findViewById(R.id.TVWineItemTitle);
            TextView tvSub = convertView.findViewById(R.id.TVWineItemSubtitle);
            Button btAction = convertView.findViewById(R.id.BTWineItemAction);
            ImageButton btDelete = convertView.findViewById(R.id.BTWineItemDelete);

            tvTitle.setText(verName);
            tvSub.setText("Active runtime in rootfs/opt or contents folder");

            btAction.setVisibility(View.GONE);
            btDelete.setVisibility(View.VISIBLE);
            btDelete.setOnClickListener(v -> {
                if (onDelete != null) onDelete.call(verName);
            });

            return convertView;
        }
    }
}
