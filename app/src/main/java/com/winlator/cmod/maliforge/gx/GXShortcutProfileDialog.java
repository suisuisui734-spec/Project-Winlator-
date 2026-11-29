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
 * Profiles are persisted per container and game. The selected preset is applied to the
 * existing Android thermal/performance hint path when the shortcut starts. FPS and render
 * scale stay advisory until a verified guest-renderer hook exists.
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

        if (current != null) {
            currentText += "\nAndroid power policy: " + current.getAndroidPerformanceProfile().toUpperCase(java.util.Locale.ROOT);
            if (current.getMode() == GXGameProfile.Mode.ADAPTIVE) {
                currentText += "\n\n" + GXAdaptiveProfileStore.describeRecommendation(context, shortcut);
            }
        }

        String message = currentText + "\n\n"
                + "The selected preset is applied on the next game launch through supported Android "
                + "thermal/performance hints. FPS and render-scale values are reference targets only; "
                + "they are not forced because this build has no verified universal Wine game-renderer hook. "
                + "No CPU/GPU clock or voltage is changed, and Android thermal protection remains active.";

        String[] options = {
                "ECO — conservative power policy (75% scale / 30 FPS reference)",
                "BALANCED — balanced policy (85% scale / 60 FPS reference)",
                "PERFORMANCE — sustained Android hint (100% scale reference)",
                "COMPATIBILITY — conservative policy; keep current graphics backend",
                "ADAPTIVE — learn from real frame pacing and Android device state",
                "Clear saved profile"
        };

        new AlertDialog.Builder(context)
                .setTitle(R.string.maliforge_game_profile)
                .setMessage(message)
                .setItems(options, (dialog, which) -> {
                    if (which == 5) {
                        boolean removed = store.delete(containerId, gameId);
                        if (removed) GXAdaptiveProfileStore.clear(context, shortcut);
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
                        case 4: mode = GXGameProfile.Mode.ADAPTIVE; break;
                        case 1:
                        default: mode = GXGameProfile.Mode.BALANCED; break;
                    }

                    boolean saved = store.save(containerId, gameId, GXGameProfile.forMode(mode));
                    if (saved) GXAdaptiveProfileStore.clear(context, shortcut);
                    Toast.makeText(context,
                            saved ? mode.name() + " profile saved for " + shortcut.name
                                    : "Unable to save the game profile.",
                            Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    /** Loads the saved per-game profile without modifying the shortcut or container. */
    public static GXGameProfile loadSavedProfile(Context context, Shortcut shortcut) {
        if (context == null || shortcut == null || shortcut.container == null || shortcut.file == null) {
            return null;
        }
        String gameId = buildGameId(shortcut);
        return new GXProfileStore(context.getApplicationContext())
                .load(shortcut.container.id, gameId);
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
