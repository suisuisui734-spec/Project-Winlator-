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
            GXGameProfile.Mode adaptiveRecommendation = current.getMode() == GXGameProfile.Mode.ADAPTIVE
                    ? GXAdaptiveProfileStore.loadRecommendedMode(context, shortcut) : null;
            String resolvedBox64 = GXRuntimePolicy.resolveBox64Preset(current.getMode(), adaptiveRecommendation);
            currentText += "\nBox64 preset on next launch: "
                    + (resolvedBox64 != null ? resolvedBox64 : "Keep container/shortcut preset")
                    + "\nAndroid power policy: "
                    + current.getAndroidPerformanceProfile().toUpperCase(java.util.Locale.ROOT);
            if (current.getMode() == GXGameProfile.Mode.ADAPTIVE) {
                currentText += "\n\n" + GXAdaptiveProfileStore.describeRecommendation(context, shortcut);
            }
        }

        String message = currentText + "\n\n"
                + "The selected preset is applied on the next game launch. FPS targets cap X Present output "
                + "when no explicit Screen Effects FPS limit is set and frame generation is off; they do not "
                + "force the game's internal simulation rate. Render-scale values remain advisory. "
                + "Performance hints never change CPU/GPU clocks or voltages, and Android thermal protection stays active.";

        String[] options = {
                "ECO — conservative power policy (30 FPS output cap / 75% scale reference)",
                "BALANCED — balanced policy (60 FPS output cap / 85% scale reference)",
                "PERFORMANCE — sustained Android hint; no forced FPS cap",
                "COMPATIBILITY — conservative policy (60 FPS output cap; keep graphics backend)",
                "ADAPTIVE — adjust the next-launch output cap from measured frame pacing and device state",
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
