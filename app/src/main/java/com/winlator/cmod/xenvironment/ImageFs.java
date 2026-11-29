package com.winlator.cmod.xenvironment;

import android.content.Context;

import java.io.File;

/**
 * @deprecated Use RootFs. This compatibility adapter preserves existing
 * Winlator component APIs while all filesystem paths resolve to files/rootfs.
 */
@Deprecated
public class ImageFs extends RootFs {
    private ImageFs(File rootDir) {
        super(rootDir);
    }

    public static ImageFs find(Context context) {
        RootFs rootFs = RootFs.find(context);
        return new ImageFs(rootFs.getRootDir());
    }

    public static ImageFs find(File rootDir) {
        if (rootDir != null && "imagefs".equals(rootDir.getName()) && rootDir.getParentFile() != null) {
            RootFs rootFs = RootFs.findInFilesDir(rootDir.getParentFile());
            return new ImageFs(rootFs.getRootDir());
        }
        return new ImageFs(rootDir);
    }
}
