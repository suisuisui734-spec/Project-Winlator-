package com.winlator.cmod.xenvironment.components;

import android.app.Service;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.net.ConnectivityManager;
import android.os.Process;
import android.util.Log;

import androidx.preference.PreferenceManager;

import com.winlator.cmod.box64.Box64Preset;
import com.winlator.cmod.box64.Box64PresetManager;
import com.winlator.cmod.container.Container;
import com.winlator.cmod.container.Shortcut;
import com.winlator.cmod.contents.ContentProfile;
import com.winlator.cmod.contents.ContentsManager;
import com.winlator.cmod.core.Callback;
import com.winlator.cmod.core.EnvVars;
import com.winlator.cmod.core.FileUtils;
import com.winlator.cmod.core.GPUInformation;
import com.winlator.cmod.core.KeyValueSet;
import com.winlator.cmod.core.ProcessHelper;
import com.winlator.cmod.core.TarCompressorUtils;
import com.winlator.cmod.core.WineInfo;
import com.winlator.cmod.maliforge.gx.GXGuestVulkanLayerConfig;
import com.winlator.cmod.maliforge.gx.GXGuestVulkanLayerInstaller;
import com.winlator.cmod.fexcore.FEXCoreManager;
import com.winlator.cmod.fexcore.FEXCorePreset;
import com.winlator.cmod.fexcore.FEXCorePresetManager;
import com.winlator.cmod.xconnector.UnixSocketConfig;
import com.winlator.cmod.xenvironment.EnvironmentComponent;
import com.winlator.cmod.xenvironment.RootFs;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;

public class GuestProgramLauncherComponent extends EnvironmentComponent {
    private String guestExecutable;
    private static int pid = -1;
    private String[] bindingPaths;
    private EnvVars envVars;
    private WineInfo wineInfo;
    private String box64Preset = Box64Preset.COMPATIBILITY;
    private String fexcorePreset = FEXCorePreset.INTERMEDIATE;
    private Callback<Integer> terminationCallback;
    private static final Object lock = new Object();
    private final ContentsManager contentsManager;
    private final ContentProfile wineProfile;
    private Container container;
    private final Shortcut shortcut;

    public void setWineInfo(WineInfo wineInfo) {
        this.wineInfo = wineInfo;
    }
    public WineInfo getWineInfo() {
        return this.wineInfo;
    }

    public Container getContainer() { return this.container; }
    public void setContainer(Container container) { this.container = container; }

    private static boolean isUsableBox64Binary(File file) {
        return file != null && file.isFile() && file.length() > 0;
    }

    private void extractBox64Files() throws IOException {
        RootFs rootFs = environment.getRootFs();
        Context context = environment.getContext();

        // Preserve a shortcut-specific choice, but never let an empty override erase the container choice.
        String box64Version = container.getBox64Version();
        if (shortcut != null) {
            String shortcutVersion = shortcut.getExtra("box64Version", box64Version);
            if (shortcutVersion != null && !shortcutVersion.trim().isEmpty()) {
                box64Version = shortcutVersion.trim();
            }
        }

        File rootDir = rootFs.getRootDir();
        File box64File = new File(rootFs.getBinDir(), "box64");
        String installedVersion = container.getExtra("box64Version");
        boolean versionMatches = box64Version.equals(installedVersion);
        boolean binaryWasUsable = isUsableBox64Binary(box64File);

        Log.i("GuestProgramLauncherComponent",
                "Preparing Box64 " + box64Version + " (markerMatches=" + versionMatches
                        + ", binaryPresent=" + binaryWasUsable + ")");

        // The old code wrote the version marker even when profile application or archive extraction failed.
        // That made a missing/partial Box64 installation look complete and prevented all future repair attempts.
        if (!versionMatches || !binaryWasUsable) {
            long previousLength = box64File.isFile() ? box64File.length() : -1L;
            long previousModified = box64File.isFile() ? box64File.lastModified() : -1L;
            boolean installedFromProfile = false;

            ContentProfile profile = contentsManager.getProfileByEntryName("Box64-" + box64Version);
            if (profile == null) profile = contentsManager.getProfileByEntryName("box64-" + box64Version);
            if (profile != null) {
                contentsManager.applyContent(profile);
                installedFromProfile = isUsableBox64Binary(box64File)
                        && (!binaryWasUsable
                        || box64File.length() != previousLength
                        || box64File.lastModified() != previousModified);
            }

            boolean extractedFromAsset = false;
            if (!installedFromProfile) {
                extractedFromAsset = TarCompressorUtils.extract(
                        TarCompressorUtils.Type.ZSTD,
                        context,
                        "box64/box64-" + box64Version + ".tzst",
                        rootDir);
            }

            boolean installationSucceeded = isUsableBox64Binary(box64File)
                    && (installedFromProfile || extractedFromAsset);
            if (installationSucceeded) {
                if (!box64File.canExecute()) FileUtils.chmod(box64File, 0755);
                if (!box64File.canExecute()) {
                    throw new IOException("Box64 binary was installed but is not executable: "
                            + box64File.getAbsolutePath());
                }

                // Commit the version marker only after the binary has been verified on disk.
                container.putExtra("box64Version", box64Version);
                container.saveData();
                Log.i("GuestProgramLauncherComponent",
                        "Box64 " + box64Version + " installed and verified at " + box64File.getAbsolutePath());
            } else if (binaryWasUsable) {
                // Keep the previous working binary rather than blocking the container when an optional update
                // payload is unavailable. Do not update the marker; the requested version will be retried later.
                Log.w("GuestProgramLauncherComponent",
                        "Could not install Box64 " + box64Version
                                + "; retaining the existing Box64 binary and retrying the update on next launch.");
            } else {
                throw new IOException("Box64 " + box64Version
                        + " is unavailable: profile application and bundled archive extraction did not produce "
                        + box64File.getAbsolutePath());
            }
        }

        if (!isUsableBox64Binary(box64File)) {
            throw new IOException("Required Box64 executable is missing or empty: "
                    + box64File.getAbsolutePath());
        }
        if (!box64File.canExecute()) FileUtils.chmod(box64File, 0755);
        if (!box64File.canExecute()) {
            throw new IOException("Required Box64 executable cannot be marked executable: "
                    + box64File.getAbsolutePath());
        }
    }

    private void extractEmulatorsDlls() {;
        Context context = environment.getContext();
        File rootDir = environment.getRootFs().getRootDir();
        File system32dir = new File(rootDir + "/home/xuser/.wine/drive_c/windows/system32");
        boolean containerDataChanged = false;

        String wowbox64Version = container.getBox64Version();
        String fexcoreVersion = container.getFEXCoreVersion();

        if (shortcut != null) {
            wowbox64Version = shortcut.getExtra("box64Version", shortcut.container.getBox64Version());
            fexcoreVersion = shortcut.getExtra("fexcoreVersion", shortcut.container.getFEXCoreVersion());
        }

        Log.d("GuestProgramLauncherComponent", "box64Version in use: " + wowbox64Version);
        Log.d("GuestProgramLauncherComponent", "fexcoreVersion in use: " + fexcoreVersion);

        if (!wowbox64Version.equals(container.getExtra("box64Version"))) {
            ContentProfile profile = contentsManager.getProfileByEntryName("WOWBox64-" + wowbox64Version);
            if (profile == null) profile = contentsManager.getProfileByEntryName("wowbox64-" + wowbox64Version);
            if (profile != null)
                contentsManager.applyContent(profile);
            else
                TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, environment.getContext(), "wowbox64/wowbox64-" + wowbox64Version + ".tzst", system32dir);
            container.putExtra("box64Version", wowbox64Version);
            containerDataChanged = true;
        }

        if (!fexcoreVersion.equals(container.getExtra("fexcoreVersion"))) {
            ContentProfile profile = contentsManager.getProfileByEntryName("FEXCore-" + fexcoreVersion);
            if (profile == null) profile = contentsManager.getProfileByEntryName("fexcore-" + fexcoreVersion);
            if (profile != null)
                contentsManager.applyContent(profile);
            else
                TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, environment.getContext(), "fexcore/fexcore-" + fexcoreVersion + ".tzst", system32dir);
            container.putExtra("fexcoreVersion", fexcoreVersion);
            containerDataChanged = true;
        }

        // Re-stamp the shared FEX unixlib .so slot to match the effective FEXCore version
        reconcileFexUnixlib(fexcoreVersion);

        if (containerDataChanged) container.saveData();
    }

    private static final String[] FEX_UNIXLIB_SO_NAMES = {
            "libarm64ecfex.so", "libwow64fex.so", "libarm64ecfe.so", "libwow64fe.so"
    };

    /**
     * Materialize the effective FEXCore version's native unixlib. A small state
     * marker avoids deleting and copying the same .so on every game launch.
     * Source path, size and mtime invalidate the marker when the installed
     * payload changes; missing or unexpected destination files also force repair.
     */
    private void reconcileFexUnixlib(String fexcoreVersion) {
        Context context = environment.getContext();
        RootFs rootFs = environment.getRootFs();
        File soDir = new File(rootFs.getLibDir(), "wine/aarch64-unix");
        File stateFile = new File(rootFs.getConfigDir(), ".fex-unixlib-state");

        try {
            ContentProfile profile = contentsManager.getProfileByEntryName("fexcore-" + fexcoreVersion);
            ArrayList<File> sourceFiles = new ArrayList<>();
            ArrayList<String> sourceNames = new ArrayList<>();
            ArrayList<Long> sourceSizes = new ArrayList<>();

            if (profile != null && profile.fileList != null) {
                File installDir = ContentsManager.getInstallDir(context, profile);
                for (ContentProfile.ContentFile contentFile : profile.fileList) {
                    String base = new File(contentFile.target).getName();
                    if (!base.equals("libarm64ecfex.so") && !base.equals("libwow64fex.so")) continue;

                    File src = new File(installDir, contentFile.source);
                    if (!src.isFile() || FileUtils.isSymlink(src)) continue;

                    // Preserve the prior last-entry-wins behavior if a profile lists
                    // the same unixlib target more than once.
                    int existingIndex = sourceNames.indexOf(base);
                    if (existingIndex >= 0) {
                        sourceFiles.set(existingIndex, src);
                        sourceSizes.set(existingIndex, src.length());
                    } else {
                        sourceNames.add(base);
                        sourceFiles.add(src);
                        sourceSizes.add(src.length());
                    }
                }
            }

            StringBuilder signatureBuilder = new StringBuilder("v1|").append(fexcoreVersion);
            if (sourceFiles.isEmpty()) {
                signatureBuilder.append("\nDLL_ONLY");
            } else {
                for (int i = 0; i < sourceFiles.size(); i++) {
                    File src = sourceFiles.get(i);
                    signatureBuilder.append('\n')
                            .append(sourceNames.get(i)).append('|')
                            .append(src.getAbsolutePath()).append('|')
                            .append(src.length()).append('|')
                            .append(src.lastModified());
                }
            }
            String signature = signatureBuilder.toString();

            if (FexUnixlibCache.isCurrent(stateFile, soDir, signature,
                    FEX_UNIXLIB_SO_NAMES, sourceNames, sourceSizes)) {
                Log.d("GuestProgramLauncherComponent",
                        "FEX unixlib unchanged for " + fexcoreVersion + "; skipping materialization");
                return;
            }

            if (!soDir.isDirectory() && !soDir.mkdirs() && !soDir.isDirectory()) {
                throw new IOException("Unable to create FEX unixlib directory");
            }

            // Remove only FEX-owned unixlib names. Real Wine unixlibs stay untouched.
            for (String name : FEX_UNIXLIB_SO_NAMES) {
                File stale = new File(soDir, name);
                if (stale.exists() && !stale.delete()) {
                    throw new IOException("Unable to remove stale FEX unixlib: " + name);
                }
            }

            boolean copied = false;
            for (int i = 0; i < sourceFiles.size(); i++) {
                File src = sourceFiles.get(i);
                File dst = new File(soDir, sourceNames.get(i));
                if (!src.isFile() || !FileUtils.copy(src, dst)
                        || !dst.isFile() || dst.length() != sourceSizes.get(i)) {
                    throw new IOException("Unable to verify installed FEX unixlib: " + dst.getName());
                }
                FileUtils.chmod(dst, 0755);
                copied = true;
            }

            if (!FexUnixlibCache.writeState(stateFile, signature)) {
                Log.w("GuestProgramLauncherComponent", "Unable to persist FEX unixlib cache marker");
            }

            Log.d("GuestProgramLauncherComponent", "FEX unixlib reconcile: " + fexcoreVersion
                    + " -> " + (copied ? "installed updated .so" : "DLL-only, cleared"));
        } catch (Exception e) {
            Log.e("GuestProgramLauncherComponent", "FEX unixlib reconcile failed: " + e.getMessage());
        }
    }

    public GuestProgramLauncherComponent(ContentsManager contentsManager, ContentProfile wineProfile, Shortcut shortcut) {
        this.contentsManager = contentsManager;
        this.wineProfile = wineProfile;
        this.shortcut = shortcut;
    }

    public static int getPid() {
        synchronized (lock) {
            return pid;
        }
    }

    @Override
    public void start() {
        synchronized (lock) {
            try {
                if (wineInfo.isArm64EC())
                    extractEmulatorsDlls();
                else
                    extractBox64Files();

                // The previous standalone ldd probe only wrote diagnostic logs and never affected runtime selection.
                pid = execGuestProgram();
                if (pid > 0) {
                    com.winlator.cmod.perf.PerformanceManager.updateGuestPid(null, pid);
                } else {
                    Log.e("GuestProgramLauncherComponent",
                            "Wine/Box64 process could not be started; reporting startup failure to the container activity.");
                    if (terminationCallback != null) terminationCallback.call(-1);
                }
            } catch (Exception error) {
                pid = -1;
                Log.e("GuestProgramLauncherComponent",
                        "Runtime preparation failed before Wine/Box64 could start.", error);
                if (terminationCallback != null) terminationCallback.call(-1);
            }
        }
    }


    @Override
    public void stop() {
        synchronized (lock) {
            if (pid != -1) {
                Process.killProcess(pid);
                pid = -1;
            }
        }
    }

    private static String mergePreloadValue(String baseValue, String overrideValue) {
        if (overrideValue == null || overrideValue.isEmpty()) {
            return baseValue == null ? "" : baseValue;
        }
        if (baseValue == null || baseValue.isEmpty()) {
            return overrideValue;
        }
        if (overrideValue.equals(baseValue)) {
            return baseValue;
        }
        return baseValue + ":" + overrideValue;
    }

    private static String appendFirstExistingPreload(String ldPreload, File[] candidates) {
        for (File candidate : candidates) {
            if (candidate.exists()) {
                return mergePreloadValue(ldPreload, candidate.getAbsolutePath());
            }
        }
        return ldPreload;
    }

    public Callback<Integer> getTerminationCallback() {
        return terminationCallback;
    }

    public void setTerminationCallback(Callback<Integer> terminationCallback) {
        this.terminationCallback = terminationCallback;
    }

    public String getGuestExecutable() {
        return guestExecutable;
    }

    public void setGuestExecutable(String guestExecutable) {
        this.guestExecutable = guestExecutable;
    }

    public String[] getBindingPaths() {
        return bindingPaths;
    }

    public void setBindingPaths(String[] bindingPaths) {
        this.bindingPaths = bindingPaths;
    }

    public EnvVars getEnvVars() {
        return envVars;
    }

    public void setEnvVars(EnvVars envVars) {
        this.envVars = envVars;
    }

    public String getBox64Preset() {
        return box64Preset;
    }

    public void setBox64Preset(String box64Preset) {
        this.box64Preset = box64Preset;
    }

    public void setFEXCorePreset (String fexcorePreset) { this.fexcorePreset = fexcorePreset; }

    private int execGuestProgram() throws IOException {
        Context context = environment.getContext();
        RootFs rootFs = environment.getRootFs();
        File rootDir = rootFs.getRootDir();

        SharedPreferences preferences = PreferenceManager.getDefaultSharedPreferences(context);
        boolean enableBox64Logs = com.winlator.cmod.logs.LogFiles.isOn(environment.getContext(), "enable_box64_logs");
        boolean openWithAndroidBrowser = preferences.getBoolean("open_with_android_browser", false);
        boolean shareAndroidClipboard = preferences.getBoolean("share_android_clipboard", false);

        if (openWithAndroidBrowser)
            this.envVars.put("WINE_OPEN_WITH_ANDROID_BROWSER", "1");
        if (shareAndroidClipboard) {
            this.envVars.put("WINE_FROM_ANDROID_CLIPBOARD", "1");
            this.envVars.put("WINE_TO_ANDROID_CLIPBOARD", "1");
        }

        EnvVars execEnvVars = new EnvVars();

        addBox64EnvVars(execEnvVars, enableBox64Logs);
        execEnvVars.putAll(FEXCorePresetManager.getEnvVars(context, fexcorePreset));

        String renderer = GPUInformation.getRenderer(null, null);

        if (renderer.contains("Mali"))
            execEnvVars.put("BOX64_MMAP32", "0");

        if (execEnvVars.get("BOX64_MMAP32").equals("1") && !wineInfo.isArm64EC()) {
            Log.d("GuestProgramLauncherComponent", "Disabling map memory placed");
            execEnvVars.put("WRAPPER_DISABLE_PLACED", "1");
        }

        // Setting up essential environment variables for Wine
        execEnvVars.put("HOME", rootFs.home_path);
        execEnvVars.put("USER", RootFs.USER);
        execEnvVars.put("TMPDIR", rootDir.getPath() + "/usr/tmp");
        execEnvVars.put("XDG_DATA_DIRS", rootDir.getPath() + "/usr/share");
        execEnvVars.put("LD_LIBRARY_PATH", rootDir.getPath() + "/usr/lib" + ":" + "/system/lib64");
        execEnvVars.put("XDG_CONFIG_DIRS", rootDir.getPath() + "/usr/etc/xdg");
        execEnvVars.put("GST_PLUGIN_PATH", rootDir.getPath() + "/usr/lib/gstreamer-1.0");
        execEnvVars.put("FONTCONFIG_PATH", rootDir.getPath() + "/usr/etc/fonts");
        execEnvVars.put("VK_LAYER_PATH", rootDir.getPath() + "/usr/share/vulkan/implicit_layer.d" + ":" + rootDir.getPath() + "/usr/share/vulkan/explicit_layer.d");
        execEnvVars.put("WRAPPER_LAYER_PATH", rootDir.getPath() + "/usr/lib");
        execEnvVars.put("WRAPPER_CACHE_PATH", rootDir.getPath() + "/usr/var/cache");
        execEnvVars.put("WINE_NO_DUPLICATE_EXPLORER", "1");
        execEnvVars.put("PREFIX", rootDir.getPath() + "/usr");
        execEnvVars.put("DISPLAY", ":0");
        execEnvVars.put("WINE_DISABLE_FULLSCREEN_HACK", "1");
        execEnvVars.put("GST_PLUGIN_FEATURE_RANK", "ximagesink:3000");
        execEnvVars.put("ALSA_CONFIG_PATH", rootDir.getPath() + "/usr/share/alsa/alsa.conf" + ":" + rootDir.getPath() + "/usr/etc/alsa/conf.d/android_aserver.conf");
        execEnvVars.put("ALSA_PLUGIN_DIR", rootDir.getPath() + "/usr/lib/alsa-lib");
        execEnvVars.put("OPENSSL_CONF", rootDir.getPath() + "/usr/etc/tls/openssl.cnf");
        execEnvVars.put("SSL_CERT_FILE", rootDir.getPath() + "/usr/etc/tls/cert.pem");
        execEnvVars.put("SSL_CERT_DIR", rootDir.getPath() + "/usr/etc/tls/certs");
        execEnvVars.put("WINE_X11FORCEGLX", "1");
        execEnvVars.put("WINE_GST_NO_GL", "1");
        execEnvVars.put("SteamGameId", "0");
        execEnvVars.put("PROTON_AUDIO_CONVERT", "0");
        execEnvVars.put("PROTON_VIDEO_CONVERT", "0");
        execEnvVars.put("PROTON_DEMUX", "0");

        String winePath = rootFs.getWinePath() + "/bin";

        Log.d("GuestProgramLauncherComponent", "WinePath is " + winePath);

        execEnvVars.put("PATH", winePath + ":" +
                rootDir.getPath() + "/usr/bin");

        execEnvVars.put("ANDROID_SYSVSHM_SERVER", rootDir.getPath() + UnixSocketConfig.SYSVSHM_SERVER_PATH);

        String primaryDNS = "8.8.4.4";
        try {
            ConnectivityManager connectivityManager = (ConnectivityManager) context.getSystemService(Service.CONNECTIVITY_SERVICE);
            if (connectivityManager != null && connectivityManager.getActiveNetwork() != null) {
                android.net.LinkProperties linkProps = connectivityManager.getLinkProperties(connectivityManager.getActiveNetwork());
                if (linkProps != null) {
                    for (InetAddress dns : linkProps.getDnsServers()) {
                        if (dns instanceof java.net.Inet4Address && !dns.isLoopbackAddress()) {
                            primaryDNS = dns.getHostAddress();
                            break;
                        }
                    }
                }
            }
        } catch (Exception ignored) {}
        execEnvVars.put("ANDROID_RESOLV_DNS", primaryDNS);
        execEnvVars.put("WINE_NEW_NDIS", "1");

        String ld_preload = "";

        // Check for specific shared memory libraries
        if ((new File(rootFs.getLibDir(), "libandroid-sysvshm.so")).exists()){
            ld_preload = rootFs.getLibDir() + "/libandroid-sysvshm.so";
        }

        // Copy libfakeinput.so
        File fakeinputDest = new File(rootFs.getLibDir(), "libfakeinput.so");
        String nativeLibDir = environment.getContext().getApplicationInfo().nativeLibraryDir;
        File fakeinputSrc = new File(nativeLibDir, "libfakeinput.so");

        Log.d("GuestLauncher", "nativeLibDir: " + nativeLibDir);
        Log.d("GuestLauncher", "fakeinputSrc exists: " + fakeinputSrc.exists());
        Log.d("GuestLauncher", "fakeinputDest: " + fakeinputDest.getAbsolutePath());

        try {
            if (fakeinputSrc.exists()) {
                FileUtils.copy(fakeinputSrc, fakeinputDest);
                Log.d("GuestLauncher", "Copied libfakeinput.so to imagefs");
            } else {
                Log.e("GuestLauncher", "libfakeinput.so NOT FOUND in APK: " + fakeinputSrc.getAbsolutePath());
            }
        } catch (Exception e) {
            Log.e("GuestLauncher", "Failed to copy libfakeinput.so: " + e.getMessage());
            e.printStackTrace();
        }

        Log.d("GuestLauncher", "fakeinputDest exists after copy: " + fakeinputDest.exists());
        if (fakeinputDest.exists()) {
            if (!ld_preload.isEmpty()) ld_preload += ":";
            ld_preload += fakeinputDest.getAbsolutePath();
        }

        File[] jpegCandidates = new File[] {
                new File("/system/lib64/libjpeg.so"),
                new File("/system_ext/lib64/libjpeg.so"),
        };

        ld_preload = appendFirstExistingPreload(ld_preload, jpegCandidates);

        File[] cryptoCandidates = new File[] {
                new File("/system/lib64/libcrypto.so"),
                new File("/system_ext/lib64/libcrypto.so"),
                new File(rootFs.getLibDir(), "libcrypto.so.3"),
        };

        ld_preload = appendFirstExistingPreload(ld_preload, cryptoCandidates);

        // As in Bannerlator: no discovery node here. event<N> exists only while a controller holds slot N (WinHandler's
        // slot writers create it). An always-present event0 was a pad with nothing behind it; on x86_64 Wine the bundled
        // wfm.exe spun forever on its HID device entry (wfm + wineserver at 100%, File Manager never opened).
        File devInputDir = new File(rootFs.getRootDir(), "dev/input");
        devInputDir.mkdirs();

        execEnvVars.put("FAKE_EVDEV_DIR", devInputDir.getAbsolutePath());
        execEnvVars.put("FAKE_EVDEV_VIBRATION", "1");

        Log.d("GuestLauncher", "Final LD_PRELOAD: " + ld_preload);
        execEnvVars.put("LD_PRELOAD", ld_preload);

        if (this.envVars.has("MANGOHUD")) {
            this.envVars.remove("MANGOHUD");
        }

        if (this.envVars.has("MANGOHUD_CONFIG")) {
            this.envVars.remove("MANGOHUD_CONFIG");
        }

        // Merge any additional environment variables from external sources
        if (this.envVars != null) {
            execEnvVars.putAll(this.envVars);
        }

        // Implicit per-container opt-in. The layer is installed into ImageFS and is never
        // injected into ARM64EC or 32-bit guests; the existing Vulkan driver/ICD is unchanged.
        String gxLayerRequest = execEnvVars.get(GXGuestVulkanLayerConfig.ENABLE_ENV);
        if (!gxLayerRequest.isEmpty()) {
            // Consume the container request; re-add it only after the guest layer is installed.
            execEnvVars.remove(GXGuestVulkanLayerConfig.ENABLE_ENV);
            if (GXGuestVulkanLayerConfig.isRequested(gxLayerRequest)) {
                String guestArch = wineInfo == null ? null : wineInfo.getArch();
                if (!"x86_64".equalsIgnoreCase(guestArch == null ? "" : guestArch.trim())) {
                    Log.w("MaliForgeGX", "Vulkan diagnostics layer supports x86_64 guests only; not installed for "
                            + (guestArch == null ? "unknown" : guestArch) + ".");
                } else {
                    GXGuestVulkanLayerInstaller.InstallResult gxInstall =
                            new GXGuestVulkanLayerInstaller().install(context, rootFs);
                    GXGuestVulkanLayerConfig.Activation gxActivation =
                            GXGuestVulkanLayerConfig.prepare(
                                    gxLayerRequest, guestArch, gxInstall.available,
                                    execEnvVars.get(GXGuestVulkanLayerConfig.ADD_PATH_ENV),
                                    execEnvVars.get(GXGuestVulkanLayerConfig.DISABLE_ENV),
                                    gxInstall.manifestDirectory == null ? null
                                            : gxInstall.manifestDirectory.getAbsolutePath(),
                                    gxInstall.logFile == null ? null : gxInstall.logFile.getAbsolutePath());
                    if (gxActivation.enabled) {
                        execEnvVars.put(GXGuestVulkanLayerConfig.ADD_PATH_ENV,
                                gxActivation.addImplicitLayerPaths);
                        execEnvVars.put(GXGuestVulkanLayerConfig.ENABLE_ENV, "1");
                        execEnvVars.put(GXGuestVulkanLayerConfig.LOG_ENV, gxActivation.logPath);
                        Log.i("MaliForgeGX", "Experimental implicit Vulkan diagnostics layer enabled for x86_64 guest.");
                    } else {
                        Log.w("MaliForgeGX", "Vulkan diagnostics layer not enabled: "
                                + (gxInstall.available ? gxActivation.reason : gxInstall.reason));
                    }
                }
            }
        }

        String emulator = container.getEmulator();
        if (shortcut != null)
            emulator = shortcut.getExtra("emulator", container.getEmulator());

        if (wineInfo.isArm64EC()) {
            // ARM64EC defaults to FEXCore, while the saved setting may select Box64 (WOWBox64)
            // as the 32-bit x86 translator. Preserve supported choices and safely default to FEXCore.
            emulator = "box64".equalsIgnoreCase(emulator == null ? "" : emulator.trim())
                    ? "box64" : "fexcore";
        }

        // Construct the command without Box64 to the Wine executable
        String command = "";
        String overriddenCommand = execEnvVars.get("GUEST_PROGRAM_LAUNCHER_COMMAND");
        if (!overriddenCommand.isEmpty()) {
            String[] parts = overriddenCommand.split(";");
            for (String part : parts)
                command += part + " ";
            command = command.trim();
        }
        else {
            if (wineInfo.isArm64EC()) {
                command = winePath + "/" + guestExecutable;
                if (emulator.toLowerCase().equals("fexcore"))
                    execEnvVars.put("HODLL", "libwow64fex.dll");
                else
                    execEnvVars.put("HODLL", "wowbox64.dll");
            } else
                command = rootFs.getBinDir() + "/box64 " + guestExecutable;
        }

        // Set execute permissions for Wine and emulator binaries, then verify the executable we will invoke.
        File wineBinDir = new File(winePath);
        if (!wineBinDir.isDirectory()) {
            throw new IOException("Selected Wine runtime bin directory is missing: "
                    + wineBinDir.getAbsolutePath());
        }
        File[] binFiles = wineBinDir.listFiles();
        if (binFiles != null) {
            for (File f : binFiles) {
                if (f.isFile() && !f.canExecute()) FileUtils.chmod(f, 0755);
            }
        }
        File wineExecutable = new File(wineBinDir, "wine");
        if (!wineExecutable.isFile()) {
            throw new IOException("Selected Wine runtime does not contain bin/wine: "
                    + wineExecutable.getAbsolutePath());
        }
        if (!wineExecutable.canExecute()) FileUtils.chmod(wineExecutable, 0755);
        if (!wineExecutable.canExecute()) {
            throw new IOException("Wine executable is not executable: " + wineExecutable.getAbsolutePath());
        }

        if (!wineInfo.isArm64EC()) {
            File box64File = new File(rootFs.getBinDir(), "box64");
            if (!isUsableBox64Binary(box64File) || !box64File.canExecute()) {
                throw new IOException("Box64 is not ready to launch Wine: " + box64File.getAbsolutePath());
            }
        }

        // As in Bannerlator: bring a stale prefix up to date before the session, with Wine Mono's download prompt off.
        String wineLauncher = wineInfo.isArm64EC() ? winePath + "/wine" : rootFs.getBinDir() + "/box64 wine";
        updatePrefixBeforeSession(execEnvVars, wineLauncher, rootDir, rootFs);

        Log.d("GuestLauncher", "Executing command: " + command);
        return ProcessHelper.exec(command, execEnvVars.toStringArray(), rootDir, (status) -> {
            synchronized (lock) {
                pid = -1;
            }

            if (terminationCallback != null)
                terminationCallback.call(status);
        });
    }

    /**
     * From Bannerlator: run Wine's prefix update (the wine.inf install ntdll otherwise starts inside the session) in a
     * session of its own before the real launch, whenever the prefix's .update-timestamp doesn't match the layer's
     * wine.inf. mscoree=d for this step only keeps the Wine Mono download dialog away; the game keeps its own overrides.
     */
    private void updatePrefixBeforeSession(EnvVars guestEnv, String wineLauncher, File rootDir, RootFs rootFs) {
        final String tag = "GuestProgramLauncherComponent";
        try {
            File wineInf = new File(rootFs.getWinePath(), "share/wine/wine.inf");
            File stamp = new File(rootDir, RootFs.WINEPREFIX + "/.update-timestamp");
            if (!wineInf.isFile()) return;
            long infMtime = wineInf.lastModified() / 1000L;
            String current = stamp.isFile() ? FileUtils.readString(stamp) : "";
            if (current == null) current = "";
            current = current.trim();
            if (current.startsWith("disable")) return;
            long stamped = -1;
            int i = 0;
            while (i < current.length() && Character.isDigit(current.charAt(i))) i++;
            if (i > 0) {
                try { stamped = Long.parseLong(current.substring(0, i)); } catch (NumberFormatException ignored) {}
            }
            if (stamped == infMtime) return;

            EnvVars env = new EnvVars();
            env.putAll(guestEnv);
            String overrides = env.get("WINEDLLOVERRIDES").trim();
            while (overrides.endsWith(";")) overrides = overrides.substring(0, overrides.length() - 1).trim();
            env.put("WINEDLLOVERRIDES", overrides.isEmpty() ? "mscoree=d" : overrides + ";mscoree=d");
            Log.i(tag, "prefix update: .update-timestamp \"" + current + "\" != wine.inf mtime " + infMtime + "; running it before the session");
            long t0 = System.currentTimeMillis();
            int status = ProcessHelper.execAndWait(wineLauncher + " wineboot -h", env.toStringArray(), rootDir, 180_000);
            // Let the wineserver wind down on its own (it flushes the registry on exit).
            long deadline = System.currentTimeMillis() + 30_000;
            while (!ProcessHelper.listRunningWineProcesses().isEmpty() && System.currentTimeMillis() < deadline) {
                try { Thread.sleep(200); } catch (InterruptedException e) { Thread.currentThread().interrupt(); break; }
            }
            if (!ProcessHelper.listRunningWineProcesses().isEmpty()) ProcessHelper.terminateAllWineProcessesAndWait(3000, true);
            Log.i(tag, "prefix update: finished in " + (System.currentTimeMillis() - t0) + " ms (wineboot exit " + status + ")");
        } catch (Throwable t) {
            Log.w(tag, "prefix update: the step before the session failed; launching anyway", t);
        }
    }

    private void addBox64EnvVars(EnvVars envVars, boolean enableLogs) {
        envVars.put("BOX64_NOBANNER", ProcessHelper.PRINT_DEBUG && enableLogs ? "0" : "1");
        envVars.put("BOX64_DYNAREC", "1");

        if (enableLogs) {
            envVars.put("BOX64_LOG", "1");
            envVars.put("BOX64_DYNAREC_MISSING", "1");
        }

        envVars.putAll(Box64PresetManager.getEnvVars("box64", environment.getContext(), box64Preset));
        envVars.put("BOX64_X11GLX", "1");
        envVars.put("BOX64_NORCFILES", "1");
    }

    public void suspendProcess() {
        synchronized (lock) {
            if (pid != -1) ProcessHelper.suspendProcess(pid);
        }
    }

    public void resumeProcess() {
        synchronized (lock) {
            if (pid != -1) ProcessHelper.resumeProcess(pid);
        }
    }
}
