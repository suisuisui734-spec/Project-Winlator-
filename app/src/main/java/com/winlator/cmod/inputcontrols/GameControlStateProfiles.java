package com.winlator.cmod.inputcontrols;

import android.content.Context;

import com.winlator.cmod.container.Shortcut;

/**
 * Resolves separate touch layouts for menu, gameplay, and cinematic moments.
 * The profiles are game-specific; a missing state profile safely falls back to the
 * legacy per-game controls profile (except CUTSCENE, which intentionally hides controls).
 */
public final class GameControlStateProfiles {
    public enum State { MENU, GAMEPLAY, CUTSCENE }

    private GameControlStateProfiles() {}

    public static String extraKey(State state) {
        switch (state) {
            case GAMEPLAY: return "controlsProfileGameplay";
            case CUTSCENE: return "controlsProfileCutscene";
            case MENU:
            default: return "controlsProfileMenu";
        }
    }

    public static ControlsProfile resolve(Context context, InputControlsManager manager,
                                          Shortcut shortcut, State state) {
        if (context == null || manager == null || shortcut == null || state == null) return null;
        String configured = shortcut.getExtra(extraKey(state));
        if (!configured.isEmpty()) {
            try {
                int id = Integer.parseInt(configured);
                return id > 0 ? manager.getProfile(id) : null;
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        if (state == State.CUTSCENE) return null;
        return GameProfileManager.resolve(context, manager, shortcut);
    }

    public static boolean hasExplicitProfiles(Shortcut shortcut) {
        return shortcut != null && (!shortcut.getExtra("controlsProfileMenu").isEmpty()
                || !shortcut.getExtra("controlsProfileGameplay").isEmpty()
                || !shortcut.getExtra("controlsProfileCutscene").isEmpty());
    }
}
