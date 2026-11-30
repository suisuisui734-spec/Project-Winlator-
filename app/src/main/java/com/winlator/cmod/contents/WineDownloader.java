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
import android.app.ProgressDialog;

import com.winlator.cmod.box64.Box64Preset;
import com.winlator.cmod.container.Container;
import com.winlator.cmod.container.ContainerManager;
import com.winlator.cmod.core.FileUtils;
import com.winlator.cmod.fexcore.FEXCorePreset;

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
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.concurrent.Executors;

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

    private static boolean sAutomaticSetupPromptShown = false;
    private static boolean sAutomaticSetupInProgress = false;
    private static boolean sDefaultContainerCreationInProgress = false;
    private static final String PREF_AUTO_SETUP_COMPLETE = "first_runtime_container_setup_complete";

    /**
     * First-run setup: after RootFS is ready, install one ARM64EC Proton runtime and
     * create a usable default container. The user only confirms the one-time download;
     * no runtime selection or manual container form is required.
     */
    /**
     * Backward-compatible entry point used by MainActivity and RootFsInstaller.
     * It shares the same idempotent setup path and creates a fresh manager from the
     * already-initialized app-private RootFS.
     */
    public static void checkFirstLaunchWineSetup(Activity activity) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        checkFirstLaunchWineSetup(activity, new ContainerManager(activity), null);
    }

    public static void checkFirstLaunchWineSetup(Activity activity, ContainerManager manager, Runnable onReady) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed() || manager == null) return;
        if (sAutomaticSetupInProgress) return;

        com.winlator.cmod.xenvironment.RootFs rootFs = com.winlator.cmod.xenvironment.RootFs.find(activity);
        if (!rootFs.isValid() || rootFs.getVersion() < com.winlator.cmod.xenvironment.RootFsInstaller.LATEST_VERSION) return;

        SharedPreferences preferences = PreferenceManager.getDefaultSharedPreferences(activity);
        if (!manager.getContainers().isEmpty()) {
            preferences.edit().putBoolean(PREF_AUTO_SETUP_COMPLETE, true).apply();
            return;
        }
        if (preferences.getBoolean(PREF_AUTO_SETUP_COMPLETE, false)) return;

        // If a compatible ARM64EC runtime was already installed, create the container
        // automatically instead of downloading another copy.
        String installedRuntime = chooseInstalledArm64EcRuntime(getInstalledWineVersions(activity));
        if (installedRuntime != null) {
            sAutomaticSetupInProgress = true;
            createDefaultContainer(activity, manager, installedRuntime, onReady);
            return;
        }

        if (sAutomaticSetupPromptShown) return;
        sAutomaticSetupPromptShown = true;
        new AlertDialog.Builder(activity)
            .setTitle("Prepare Winlator automatically")
            .setMessage("Winlator will download the recommended Proton ARM64EC runtime and create a default container for this device. The download can be large; Wi-Fi and enough free storage are recommended.")
            .setPositiveButton("Set up automatically", (dialog, which) -> startAutomaticFirstRunSetup(activity, manager, onReady))
            .setNeutralButton("Choose runtime manually", (dialog, which) -> showDownloadDialog(activity, null))
            .setNegativeButton("Later", null)
            .show();
    }

    private static void startAutomaticFirstRunSetup(Activity activity, ContainerManager manager, Runnable onReady) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed() || sAutomaticSetupInProgress) return;
        sAutomaticSetupInProgress = true;

        ContentDialog progressDialog = new ContentDialog(activity, R.layout.wine_downloader_dialog);
        progressDialog.setTitle("Automatic Winlator Setup");
        progressDialog.setIcon(R.drawable.icon_wine);

        View contentView = progressDialog.getContentView();
        TextView subtitle = contentView.findViewById(R.id.TVWineDownloaderSubtitle);
        if (subtitle != null) subtitle.setText("Finding a compatible Proton ARM64EC runtime. This step needs an internet connection.");
        Spinner sourceSpinner = contentView.findViewById(R.id.SCatalogSource);
        ImageButton refreshButton = contentView.findViewById(R.id.BTRefreshSources);
        ProgressBar sourceLoading = contentView.findViewById(R.id.PBSourcesLoading);
        TextView emptyList = contentView.findViewById(R.id.TVEmptyList);
        ListView runtimeList = contentView.findViewById(R.id.LVWineList);
        LinearLayout progressPanel = contentView.findViewById(R.id.LLDownloadProgressPanel);
        TextView progressTitle = contentView.findViewById(R.id.TVProgressTitle);
        ProgressBar downloadProgress = contentView.findViewById(R.id.PBDownload);
        TextView progressStatus = contentView.findViewById(R.id.TVProgressStatus);
        TextView progressPercent = contentView.findViewById(R.id.TVProgressPercent);

        if (sourceSpinner != null) sourceSpinner.setVisibility(View.GONE);
        if (refreshButton != null) refreshButton.setVisibility(View.GONE);
        if (sourceLoading != null) sourceLoading.setVisibility(View.GONE);
        if (emptyList != null) emptyList.setVisibility(View.GONE);
        if (runtimeList != null) runtimeList.setVisibility(View.GONE);
        if (progressPanel != null) progressPanel.setVisibility(View.VISIBLE);
        if (progressTitle != null) progressTitle.setText("Finding recommended Proton ARM64EC...");
        if (downloadProgress != null) downloadProgress.setIndeterminate(true);
        if (progressStatus != null) progressStatus.setText("Checking Bannerlator Nightlies and fallback catalog...");
        if (progressPercent != null) progressPercent.setText("");

        progressDialog.setCanceledOnTouchOutside(false);
        progressDialog.setOnDismissListener(dialog -> {
            if (!sDefaultContainerCreationInProgress) sAutomaticSetupInProgress = false;
        });
        progressDialog.show();

        Executors.newSingleThreadExecutor().execute(() -> {
            CloudWineOption recommended = chooseRecommendedRuntime(fetchRemoteWineList(ContentsManager.BANNERLATOR_PROFILES));
            if (recommended == null) {
                recommended = chooseRecommendedRuntime(fetchRemoteWineList(ContentsManager.WINNATIVE_PROFILES));
            }
            if (recommended == null) {
                recommended = chooseRecommendedRuntime(fetchRemoteWineList(ContentsManager.STEVENMXZ_PROFILES));
            }

            final CloudWineOption selected = recommended;
            activity.runOnUiThread(() -> {
                if (activity.isFinishing() || activity.isDestroyed()) {
                    if (progressDialog.isShowing()) progressDialog.dismiss();
                    return;
                }
                if (selected == null) {
                    if (progressDialog.isShowing()) progressDialog.dismiss();
                    new AlertDialog.Builder(activity)
                        .setTitle("No compatible runtime found")
                        .setMessage("The available catalogs did not return a Proton ARM64EC package. You can retry later or inspect the runtime sources.")
                        .setPositiveButton("Open runtime sources", (d, w) -> showDownloadDialog(activity, null))
                        .setNegativeButton("Close", null)
                        .show();
                    return;
                }

                if ((selected.patternUrl == null || selected.patternUrl.isEmpty())) {
                    selected.patternUrl = ContainerManager.getPatternUrlForWineVersion(selected.targetVersionName);
                }
                if (progressTitle != null) progressTitle.setText("Installing " + selected.title);
                startDownload(activity, selected, progressDialog, progressPanel, progressTitle,
                    downloadProgress, progressStatus, progressPercent, () -> {
                        String installed = findInstalledRuntime(activity, selected.targetVersionName);
                        if (installed == null) {
                            installed = chooseInstalledArm64EcRuntime(getInstalledWineVersions(activity));
                        }
                        if (installed == null) {
                            sAutomaticSetupInProgress = false;
                            AppUtils.showToast(activity, "Runtime installed, but it could not be located. Open Runtime Setup to check the installation.");
                            return;
                        }
                        createDefaultContainer(activity, manager, installed, onReady);
                    });
            });
        });
    }

    private static CloudWineOption chooseRecommendedRuntime(List<CloudWineOption> options) {
        CloudWineOption best = null;
        if (options == null) return null;
        for (CloudWineOption option : options) {
            if (option == null || option.targetVersionName == null) continue;
            String name = option.targetVersionName.toLowerCase(Locale.US);
            if (!name.contains("proton") || !name.contains("arm64ec")) continue;
            if (name.contains("x86_64") || name.contains("steam") || name.contains("unix")) continue;
            if (best == null || compareRuntimeVersions(option.targetVersionName, best.targetVersionName) > 0) best = option;
        }
        return best;
    }

    private static String chooseInstalledArm64EcRuntime(List<String> installed) {
        String best = null;
        if (installed == null) return null;
        for (String version : installed) {
            if (version == null) continue;
            String name = version.toLowerCase(Locale.US);
            if (!name.contains("arm64ec") || name.contains("x86_64")) continue;
            if (best == null || compareRuntimeVersions(version, best) > 0) best = version;
        }
        return best;
    }

    private static String findInstalledRuntime(Context context, String expectedName) {
        if (expectedName == null) return null;
        String expected = expectedName.toLowerCase(Locale.US);
        for (String installed : getInstalledWineVersions(context)) {
            if (installed != null && installed.toLowerCase(Locale.US).startsWith(expected)) return installed;
        }
        return chooseInstalledArm64EcRuntime(getInstalledWineVersions(context));
    }

    private static int compareRuntimeVersions(String left, String right) {
        int[] a = runtimeVersionParts(left);
        int[] b = runtimeVersionParts(right);
        for (int i = 0; i < a.length; i++) {
            if (a[i] != b[i]) return Integer.compare(a[i], b[i]);
        }
        String l = left.toLowerCase(Locale.US);
        String r = right.toLowerCase(Locale.US);
        if (l.contains("proton") != r.contains("proton")) return l.contains("proton") ? 1 : -1;
        return left.compareToIgnoreCase(right);
    }

    private static int[] runtimeVersionParts(String name) {
        int[] parts = new int[]{0, 0, 0};
        Matcher matcher = Pattern.compile("\\d+").matcher(name == null ? "" : name);
        for (int i = 0; i < parts.length && matcher.find(); i++) {
            try { parts[i] = Integer.parseInt(matcher.group()); }
            catch (NumberFormatException ignored) { parts[i] = 0; }
        }
        return parts;
    }

    private static void createDefaultContainer(Activity activity, ContainerManager manager, String runtimeVersion, Runnable onReady) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed() || manager == null || runtimeVersion == null) {
            sAutomaticSetupInProgress = false;
            return;
        }

        sDefaultContainerCreationInProgress = true;
        sAutomaticSetupInProgress = true;
        final ProgressDialog creating = new ProgressDialog(activity);
        creating.setMessage("Creating the default Hot 50 container...");
        creating.setCancelable(false);
        creating.show();

        try {
            JSONObject data = new JSONObject();
            data.put("name", "Hot 50 - Default");
            data.put("screenSize", "960x540");
            data.put("envVars", Container.DEFAULT_ENV_VARS);
            data.put("cpuList", Container.getFallbackCPUList());
            data.put("cpuListWoW64", Container.getFallbackCPUListWoW64());
            data.put("graphicsDriver", Container.DEFAULT_GRAPHICS_DRIVER);
            data.put("graphicsDriverConfig", Container.DEFAULT_GRAPHICSDRIVERCONFIG);
            data.put("dxwrapper", Container.DEFAULT_DXWRAPPER);
            data.put("dxwrapperConfig", Container.DEFAULT_DXWRAPPERCONFIG);
            data.put("audioDriver", Container.DEFAULT_AUDIO_DRIVER);
            data.put("emulator", Container.DEFAULT_EMULATOR);
            data.put("wincomponents", Container.DEFAULT_WINCOMPONENTS);
            data.put("drives", Container.DEFAULT_DRIVES);
            data.put("showFPS", false);
            data.put("fullscreenStretched", false);
            data.put("startupSelection", Container.STARTUP_SELECTION_ESSENTIAL);
            data.put("box64Preset", Box64Preset.STABILITY);
            data.put("fexcorePreset", FEXCorePreset.STABILITY);
            data.put("wineVersion", runtimeVersion);
            data.put("midiSoundFont", "");
            data.put("lc_all", "");

            manager.createContainerAsync(data, new ContentsManager(activity), container -> {
                if (creating.isShowing()) creating.dismiss();
                sDefaultContainerCreationInProgress = false;
                sAutomaticSetupInProgress = false;
                if (container != null) {
                    PreferenceManager.getDefaultSharedPreferences(activity).edit()
                        .putBoolean(PREF_AUTO_SETUP_COMPLETE, true).apply();
                    AppUtils.showToast(activity, "Recommended runtime and default container are ready.");
                    if (onReady != null) onReady.run();
                } else {
                    AppUtils.showToast(activity, "Runtime installed, but its package did not provide a usable prefix template. The container was not created.");
                    new AlertDialog.Builder(activity)
                        .setTitle("Container setup could not finish")
                        .setMessage("The runtime is installed, but Winlator could not find its prefix template (prefixPack). Choose a runtime package that includes a compatible prefix template, then create the container.")
                        .setPositiveButton("Open runtime sources", (d, w) -> showDownloadDialog(activity, null))
                        .setNegativeButton("Close", null)
                        .show();
                }
            });
        } catch (Exception e) {
            if (creating.isShowing()) creating.dismiss();
            sDefaultContainerCreationInProgress = false;
            sAutomaticSetupInProgress = false;
            Log.e(TAG, "Failed to create first-run container", e);
            AppUtils.showToast(activity, "Could not create the default container: " + e.getMessage());
        }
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
                        String patternUrl = obj.optString("patternUrl", obj.optString("containerPatternUrl", ""));
                        if (patternUrl.isEmpty()) patternUrl = ContainerManager.getPatternUrlForWineVersion(verName);
                        list.add(new CloudWineOption(cleanTitle, verName, remoteUrl, cleanDesc,
                                patternUrl.isEmpty() ? null : patternUrl));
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
