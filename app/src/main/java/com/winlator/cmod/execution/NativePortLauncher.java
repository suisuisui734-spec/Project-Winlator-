package com.winlator.cmod.execution;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.util.Log;

/** Resolves and launches a user-linked, already-installed Android game build. */
public final class NativePortLauncher {
    private static final String TAG = "NativePortLauncher";

    private NativePortLauncher() {}

    public static Intent resolveLaunchIntent(Context context, NativePortDescriptor descriptor) {
        if (context == null || descriptor == null) return null;
        try {
            PackageManager packageManager = context.getPackageManager();
            Intent intent = packageManager.getLaunchIntentForPackage(descriptor.packageName);
            if (intent == null) return null;
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            intent.putExtra("com.nxforge.extra.LAUNCHED_FROM_GAME_LIBRARY", true);
            return intent;
        } catch (RuntimeException error) {
            Log.w(TAG, "Could not resolve native port " + descriptor.packageName, error);
            return null;
        }
    }

    public static boolean launch(Context context, Intent launchIntent) {
        if (context == null || launchIntent == null) return false;
        try {
            context.startActivity(launchIntent);
            return true;
        } catch (ActivityNotFoundException | SecurityException | IllegalArgumentException error) {
            Log.w(TAG, "Native port launch failed; compatibility fallback may be used.", error);
            return false;
        }
    }
}
