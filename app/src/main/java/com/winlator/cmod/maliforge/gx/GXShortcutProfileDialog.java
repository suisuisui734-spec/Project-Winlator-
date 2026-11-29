package com.winlator.cmod.maliforge.gx;

import android.app.AlertDialog;
import android.content.Context;
import android.widget.Toast;

import com.winlator.cmod.R;
import com.winlator.cmod.container.Shortcut;

import java.io.File;

/**
 * Per-game MaliForge profile selector.
 *
 * Profiles are persisted per container and game. They are currently advisory metadata:
 * this dialog does not silently change a container, driver, Wine, Box64, CPU affinity,
 * GPU clocks, or Android thermal policy.
 */
public final class GXShortcutProfileDialog {
    private GXShortcutProfileDialog() {}

    public static void show(Context context, Shortcut shortcut) {
        if (context == null || shortcut == null || shortcut.container == null || shortcut.file == null) {
            return;
        }

        final int containerId = shortcut.container.id;
        final String gameId = buildGameId(shortcut);
        final GXProfileStore store = new GXProfileStore(context.getApplicationContext());
        final GXGameProfile current = store.load(containerId, gameId);

        String currentText;
        if (current == null) {
            currentText = "No saved profile for this game.";
        } else {
            String fps = current.getTargetFps() > 0
                    ? current.getTargetFps() + " FPS target"
                    : "No FPS target";
            currentText = "Saved profile: " + current.getMode().name()
                    + " · " + current.getRenderScalePercent() + "% render-scale reference"
                    + " · " + fps;
        }

        String message = currentText + "\n\n"
                + "Choose a per-game profile to save. These values are currently stored as "
                + "recommendations; they are not yet applied to the Wine/Box64 launch pipeline. "
                + "No driver, clock, CPU affinity, or thermal setting will be changed.";

        String[] options = {
                "ECO — 75% render-scale reference, 30 FPS target",
                "BALANCED — 85% render-scale reference, 60 FPS target",
                "PERFORMANCE — 100% render-scale reference, no FPS target",
                "COMPATIBILITY — keep current backend, 100% render-scale reference",
                "Clear saved profile"
        };

        new AlertDialog.Builder(context)
                .setTitle(R.string.maliforge_game_profile)
                .setMessage(message)
                .setItems(options, (dialog, which) -> {
                    if (which == 4) {
                        boolean removed = store.delete(containerId, gameId);
                        Toast.makeText(context,
                                removed ? "Saved game profile cleared." : "Unable to clear the saved game profile.",
                                Toast.LENGTH_SHORT).show();
                        return;
                    }

                    GXGameProfile.Mode mode;
                    switch (which) {
                        case 0: mode = GXGameProfile.Mode.ECO; break;
                        case 2: mode = GXGameProfile.Mode.PERFORMANCE; break;
                        case 3: mode = GXGameProfile.Mode.COMPATIBILITY; break;
                        case 1:
                        default: mode = GXGameProfile.Mode.BALANCED; break;
                    }

                    boolean saved = store.save(containerId, gameId, GXGameProfile.forMode(mode));
                    Toast.makeText(context,
                            saved ? mode.name() + " profile saved for " + shortcut.name
                                    : "Unable to save the game profile.",
                            Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    static String buildGameId(Shortcut shortcut) {
        String steamId = shortcut.getSteamId();
        if (steamId != null && !steamId.trim().isEmpty()) {
            return "steam:" + steamId.trim();
        }
        File file = shortcut.file;
        return "shortcut:" + file.getAbsolutePath();
    }
}
