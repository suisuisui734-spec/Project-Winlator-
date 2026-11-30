package com.winlator.cmod;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.view.View;
import android.view.ViewGroup;
import android.view.LayoutInflater;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.preference.PreferenceManager;

/**
 * NXForge-branded thermal and efficiency control center.
 * Thermal information comes from Android's qualitative thermal-status API; this screen
 * deliberately does not invent a CPU/GPU temperature or claim to cap a game's FPS.
 */
public final class ThermalPerformanceFragment extends Fragment {
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private PowerManager powerManager;
    private PowerManager.OnThermalStatusChangedListener thermalListener;
    private TextView thermalValue;
    private TextView thermalDescription;
    private TextView selectedProfile;
    private CheckBox thermalGuardToggle;
    private CheckBox leanModeToggle;
    private CheckBox gameModeToggle;
    private boolean updatingControls;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        Context context = requireContext();
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);

        ScrollView scroll = new ScrollView(context);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(ThemeManager.getSurfaceColor(context));

        LinearLayout page = new LinearLayout(context);
        page.setOrientation(LinearLayout.VERTICAL);
        int edge = dp(context, 16);
        page.setPadding(edge, edge, edge, dp(context, 28));
        scroll.addView(page, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView kicker = text(context, "NXFORGE  /  THERMAL ENGINE", 11, ThemeManager.getAccentColor(context), true);
        page.addView(kicker, matchWrap());
        TextView title = text(context, "Thermal & Power", 26, ThemeManager.getOnSurfaceTextColor(context), true);
        LinearLayout.LayoutParams titleParams = matchWrap();
        titleParams.topMargin = dp(context, 5);
        page.addView(title, titleParams);
        TextView subtitle = text(context,
                "Long-session efficiency controls for Android game emulation. Profiles adjust Winlator hints; Android keeps final control of device thermals.",
                13, ThemeManager.getOnSurfaceTextColor(context), false);
        subtitle.setAlpha(0.76f);
        LinearLayout.LayoutParams subtitleParams = matchWrap();
        subtitleParams.topMargin = dp(context, 6);
        page.addView(subtitle, subtitleParams);

        LinearLayout stateCard = card(context);
        addSectionTitle(context, stateCard, "LIVE THERMAL STATE");
        thermalValue = text(context, "Checking Android thermal status…", 22, ThemeManager.getOnSurfaceTextColor(context), true);
        stateCard.addView(thermalValue, matchWrap());
        thermalDescription = text(context, "Status is qualitative, not a temperature reading in °C.", 12,
                ThemeManager.getOnSurfaceTextColor(context), false);
        thermalDescription.setAlpha(0.75f);
        LinearLayout.LayoutParams descParams = matchWrap();
        descParams.topMargin = dp(context, 5);
        stateCard.addView(thermalDescription, descParams);
        page.addView(stateCard, cardParams());

        LinearLayout profileCard = card(context);
        addSectionTitle(context, profileCard, "SESSION PROFILES");
        selectedProfile = text(context, "Current global profile: " + profileName(prefs.getString(
                com.winlator.cmod.perf.PerformanceManager.PREF_PROFILE, "balanced")), 13,
                ThemeManager.getAccentColor(context), true);
        profileCard.addView(selectedProfile, matchWrap());
        TextView profileHelp = text(context,
                "Used when a game shortcut has no per-game performance profile. Per-game profiles take priority; changes apply on the next game launch.",
                11, ThemeManager.getOnSurfaceTextColor(context), false);
        profileHelp.setAlpha(0.72f);
        LinearLayout.LayoutParams profileHelpParams = matchWrap();
        profileHelpParams.topMargin = dp(context, 4);
        profileCard.addView(profileHelp, profileHelpParams);
        addProfileButton(context, profileCard, "Cool & Efficient",
                "Reduce optional boosts and keep thermal protection active.",
                com.winlator.cmod.perf.PerformanceManager.PROFILE_COOL);
        addProfileButton(context, profileCard, "Balanced",
                "A balanced baseline for everyday game sessions.",
                com.winlator.cmod.perf.PerformanceManager.PROFILE_BALANCED);
        addProfileButton(context, profileCard, "Sustained Performance",
                "Request Android sustained-performance mode when the device supports it.",
                com.winlator.cmod.perf.PerformanceManager.PROFILE_SUSTAINED);
        page.addView(profileCard, cardParams());

        LinearLayout controlsCard = card(context);
        addSectionTitle(context, controlsCard, "MANUAL GUARDS");
        thermalGuardToggle = addToggle(context, controlsCard, "Thermal Guard",
                "Pauses optional Winlator boosts at Android Moderate thermal status or higher.",
                com.winlator.cmod.perf.PerformanceManager.PREF_THERMAL_GUARD, true);
        leanModeToggle = addToggle(context, controlsCard, "Winlator Lean Mode",
                "Skips optional process scans, big-core affinity, sustained hints and OEM boost hooks.",
                com.winlator.cmod.perf.PerformanceManager.PREF_LEAN_MODE, true);
        gameModeToggle = addToggle(context, controlsCard, "Android Game Mode Signal",
                "Signals Android that a game session is active, where supported.",
                com.winlator.cmod.perf.PerformanceManager.PREF_GAME_MODE_SIGNAL, true);
        page.addView(controlsCard, cardParams());

        LinearLayout supportCard = card(context);
        addSectionTitle(context, supportCard, "DEVICE CAPABILITIES");
        boolean sustainedSupported = false;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            try {
                PowerManager pm = (PowerManager)context.getSystemService(Context.POWER_SERVICE);
                sustainedSupported = pm != null && pm.isSustainedPerformanceModeSupported();
            } catch (Throwable ignored) {}
        }
        TextView supported = text(context,
                "Sustained performance API: " + (sustainedSupported ? "supported by Android device" : "not reported as supported")
                + "\nThermal status API: " + (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ? "available (Android 10+)" : "not available on this Android version")
                + "\nGame FPS and GPU load: not exposed by a universal Winlator hook in this build.",
                12, ThemeManager.getOnSurfaceTextColor(context), false);
        supported.setAlpha(0.78f);
        supportCard.addView(supported, matchWrap());
        page.addView(supportCard, cardParams());

        refreshControls(prefs);
        refreshThermalStatus();
        return scroll;
    }

    @Override
    public void onResume() {
        super.onResume();
        registerThermalListener();
        refreshThermalStatus();
    }

    @Override
    public void onPause() {
        unregisterThermalListener();
        super.onPause();
    }

    private void registerThermalListener() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || getContext() == null) return;
        powerManager = (PowerManager)requireContext().getSystemService(Context.POWER_SERVICE);
        if (powerManager == null) return;
        unregisterThermalListener();
        thermalListener = status -> mainHandler.post(() -> updateThermalStatus(status));
        try {
            powerManager.addThermalStatusListener(command -> mainHandler.post(command), thermalListener);
        } catch (Throwable ignored) {
            thermalListener = null;
            updateThermalStatus(-1);
        }
    }

    private void unregisterThermalListener() {
        if (powerManager != null && thermalListener != null) {
            try { powerManager.removeThermalStatusListener(thermalListener); } catch (Throwable ignored) {}
        }
        thermalListener = null;
        powerManager = null;
    }

    private void refreshThermalStatus() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            updateThermalStatus(-1);
            return;
        }
        try {
            PowerManager pm = (PowerManager)requireContext().getSystemService(Context.POWER_SERVICE);
            updateThermalStatus(pm == null ? -1 : pm.getCurrentThermalStatus());
        } catch (Throwable error) {
            updateThermalStatus(-1);
        }
    }

    private void updateThermalStatus(int status) {
        if (thermalValue == null || thermalDescription == null) return;
        String name;
        String description;
        switch (status) {
            case PowerManager.THERMAL_STATUS_NONE:
                name = "Normal";
                description = "Android reports no thermal throttling pressure.";
                break;
            case PowerManager.THERMAL_STATUS_LIGHT:
                name = "Light";
                description = "Low thermal pressure. Keep the selected session profile.";
                break;
            case PowerManager.THERMAL_STATUS_MODERATE:
                name = "Moderate";
                description = "Thermal pressure is rising. Thermal Guard pauses optional performance hints.";
                break;
            case PowerManager.THERMAL_STATUS_SEVERE:
                name = "Severe";
                description = "High thermal pressure. Reduce game workload or end the session to cool the device.";
                break;
            case PowerManager.THERMAL_STATUS_CRITICAL:
                name = "Critical";
                description = "Critical thermal state. Stop the game and let the device cool.";
                break;
            case PowerManager.THERMAL_STATUS_EMERGENCY:
                name = "Emergency";
                description = "Android reports an emergency thermal state. Stop the session.";
                break;
            case PowerManager.THERMAL_STATUS_SHUTDOWN:
                name = "Shutdown";
                description = "Android reports a shutdown thermal state.";
                break;
            default:
                name = "Unavailable";
                description = "This Android version or device does not expose thermal status.";
                break;
        }
        thermalValue.setText("Device status: " + name);
        thermalDescription.setText(description);
    }

    private void addProfileButton(Context context, LinearLayout parent, String title,
                                  String description, String profile) {
        LinearLayout item = new LinearLayout(context);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setPadding(dp(context, 10), dp(context, 9), dp(context, 10), dp(context, 9));
        item.setBackground(selectableBackground(context));
        item.setClickable(true);
        item.setFocusable(true);
        TextView heading = text(context, title, 15, ThemeManager.getOnSurfaceTextColor(context), true);
        item.addView(heading, matchWrap());
        TextView detail = text(context, description, 11, ThemeManager.getOnSurfaceTextColor(context), false);
        detail.setAlpha(0.74f);
        LinearLayout.LayoutParams detailParams = matchWrap();
        detailParams.topMargin = dp(context, 2);
        item.addView(detail, detailParams);
        LinearLayout.LayoutParams itemParams = matchWrap();
        itemParams.topMargin = dp(context, 7);
        parent.addView(item, itemParams);
        item.setOnClickListener(v -> applyProfile(profile));
    }

    private void applyProfile(String profile) {
        if (getContext() == null) return;
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(requireContext());
        SharedPreferences.Editor editor = prefs.edit().putString(
                com.winlator.cmod.perf.PerformanceManager.PREF_PROFILE, profile);
        editor.putBoolean(com.winlator.cmod.perf.PerformanceManager.PREF_THERMAL_GUARD, true);
        editor.putBoolean(com.winlator.cmod.perf.PerformanceManager.PREF_GAME_MODE_SIGNAL, true);
        switch (profile) {
            case com.winlator.cmod.perf.PerformanceManager.PROFILE_COOL:
                editor.putBoolean(com.winlator.cmod.perf.PerformanceManager.PREF_LEAN_MODE, true);
                editor.putBoolean(com.winlator.cmod.perf.PerformanceManager.PREF_THREAD_PRIORITY_BOOST, false);
                editor.putBoolean(com.winlator.cmod.perf.PerformanceManager.PREF_PREFER_BIG_CORES, false);
                editor.putBoolean(com.winlator.cmod.perf.PerformanceManager.PREF_SUSTAINED_PERFORMANCE, false);
                editor.putBoolean(com.winlator.cmod.perf.PerformanceManager.PREF_SAMSUNG_PERF_BOOST, false);
                break;
            case com.winlator.cmod.perf.PerformanceManager.PROFILE_SUSTAINED:
                editor.putBoolean(com.winlator.cmod.perf.PerformanceManager.PREF_LEAN_MODE, false);
                editor.putBoolean(com.winlator.cmod.perf.PerformanceManager.PREF_THREAD_PRIORITY_BOOST, true);
                editor.putBoolean(com.winlator.cmod.perf.PerformanceManager.PREF_PREFER_BIG_CORES, false);
                editor.putBoolean(com.winlator.cmod.perf.PerformanceManager.PREF_SUSTAINED_PERFORMANCE, true);
                editor.putBoolean(com.winlator.cmod.perf.PerformanceManager.PREF_SAMSUNG_PERF_BOOST, false);
                break;
            default:
                editor.putBoolean(com.winlator.cmod.perf.PerformanceManager.PREF_LEAN_MODE, false);
                editor.putBoolean(com.winlator.cmod.perf.PerformanceManager.PREF_THREAD_PRIORITY_BOOST, true);
                editor.putBoolean(com.winlator.cmod.perf.PerformanceManager.PREF_PREFER_BIG_CORES, false);
                editor.putBoolean(com.winlator.cmod.perf.PerformanceManager.PREF_SUSTAINED_PERFORMANCE, false);
                editor.putBoolean(com.winlator.cmod.perf.PerformanceManager.PREF_SAMSUNG_PERF_BOOST, false);
                break;
        }
        editor.apply();
        refreshControls(prefs);
    }

    private CheckBox addToggle(Context context, LinearLayout parent, String title, String detail,
                               String preferenceKey, boolean defaultValue) {
        CheckBox toggle = new CheckBox(context);
        toggle.setText(title);
        toggle.setTextSize(14);
        toggle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        toggle.setTextColor(ThemeManager.getOnSurfaceTextColor(context));
        toggle.setButtonTintList(android.content.res.ColorStateList.valueOf(ThemeManager.getAccentColor(context)));
        parent.addView(toggle, matchWrap());

        TextView helper = text(context, detail, 11, ThemeManager.getOnSurfaceTextColor(context), false);
        helper.setAlpha(0.72f);
        helper.setPadding(dp(context, 32), 0, 0, dp(context, 8));
        parent.addView(helper, matchWrap());

        toggle.setChecked(PreferenceManager.getDefaultSharedPreferences(context).getBoolean(preferenceKey, defaultValue));
        toggle.setOnCheckedChangeListener((button, checked) -> {
            if (updatingControls) return;
            SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
            prefs.edit().putBoolean(preferenceKey, checked)
                    .putString(com.winlator.cmod.perf.PerformanceManager.PREF_PROFILE, "custom")
                    .apply();
            if (selectedProfile != null) selectedProfile.setText("Current global profile: Custom");
        });
        return toggle;
    }

    private void refreshControls(SharedPreferences prefs) {
        updatingControls = true;
        if (thermalGuardToggle != null) thermalGuardToggle.setChecked(prefs.getBoolean(
                com.winlator.cmod.perf.PerformanceManager.PREF_THERMAL_GUARD, true));
        if (leanModeToggle != null) leanModeToggle.setChecked(prefs.getBoolean(
                com.winlator.cmod.perf.PerformanceManager.PREF_LEAN_MODE, true));
        if (gameModeToggle != null) gameModeToggle.setChecked(prefs.getBoolean(
                com.winlator.cmod.perf.PerformanceManager.PREF_GAME_MODE_SIGNAL, true));
        String profile = prefs.getString(com.winlator.cmod.perf.PerformanceManager.PREF_PROFILE, "balanced");
        if (selectedProfile != null) selectedProfile.setText("Current global profile: " + profileName(profile));
        updatingControls = false;
    }

    private String profileName(String profile) {
        if ("cool".equals(profile)) return "Cool & Efficient";
        if ("sustained".equals(profile)) return "Sustained Performance";
        if ("balanced".equals(profile)) return "Balanced";
        return "Custom";
    }

    private void addSectionTitle(Context context, LinearLayout parent, String title) {
        TextView label = text(context, title, 11, ThemeManager.getAccentColor(context), true);
        label.setLetterSpacing(0.08f);
        LinearLayout.LayoutParams params = matchWrap();
        params.bottomMargin = dp(context, 10);
        parent.addView(label, params);
    }

    private LinearLayout card(Context context) {
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(context, 14), dp(context, 14), dp(context, 14), dp(context, 14));
        GradientDrawable background = new GradientDrawable();
        background.setColor(ThemeManager.getPrimaryColor(context));
        background.setCornerRadius(dp(context, 16));
        background.setStroke(dp(context, 1), ThemeManager.getDividerColor(context));
        card.setBackground(background);
        return card;
    }

    private android.graphics.drawable.Drawable selectableBackground(Context context) {
        android.util.TypedValue value = new android.util.TypedValue();
        context.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, value, true);
        return value.resourceId != 0 ? context.getDrawable(value.resourceId) : null;
    }

    private TextView text(Context context, String value, int size, int color, boolean bold) {
        TextView view = new TextView(context);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private LinearLayout.LayoutParams cardParams() {
        LinearLayout.LayoutParams params = matchWrap();
        params.topMargin = dp(requireContext(), 12);
        return params;
    }

    private int dp(Context context, int value) {
        return (int)(value * context.getResources().getDisplayMetrics().density + 0.5f);
    }
}
