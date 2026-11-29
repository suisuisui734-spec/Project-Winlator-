package com.winlator.cmod.xenvironment;

import com.winlator.cmod.MainActivity;

/**
 * @deprecated Use RootFsInstaller. Kept for source compatibility with
 * extensions that still reference the historical installer class name.
 */
@Deprecated
public abstract class ImageFsInstaller {
    public static final byte LATEST_VERSION = RootFsInstaller.LATEST_VERSION;

    public static void installWineFromAssets(MainActivity activity) {
        RootFsInstaller.installWineFromAssets(activity);
    }

    public static void installDriversFromAssets(MainActivity activity) {
        RootFsInstaller.installDriversFromAssets(activity);
    }

    public static void installFromAssets(MainActivity activity) {
        RootFsInstaller.installFromAssets(activity);
    }

    public static boolean installIfNeeded(MainActivity activity) {
        return RootFsInstaller.installIfNeeded(activity);
    }
}
