package com.winlator.cmod.inputcontrols;

import java.util.Locale;

/**
 * Routes virtual controls using game-window title/class hints configured per shortcut.
 * It intentionally does not claim to detect cutscenes from video pixels or game memory.
 */
public final class GameControlProfileRouter {
    public enum State { UNKNOWN, GAMEPLAY, MENU, CUTSCENE }

    private GameControlProfileRouter() {}

    public static State detectState(String windowTitle, String windowClass,
                                    String menuKeywords, String cutsceneKeywords) {
        String target = normalize(windowTitle) + " " + normalize(windowClass);
        if (target.trim().isEmpty()) return State.UNKNOWN;

        if (matchesAny(target, cutsceneKeywords,
                "cutscene,cinematic,movie,opening,intro,credits")) return State.CUTSCENE;
        if (matchesAny(target, menuKeywords,
                "menu,options,settings,pause,configuration,controls")) return State.MENU;
        return State.GAMEPLAY;
    }

    private static boolean matchesAny(String target, String customKeywords, String defaults) {
        String source = customKeywords == null || customKeywords.trim().isEmpty() ? defaults : customKeywords;
        for (String keyword : source.split("[,;\\n]")) {
            String normalized = normalize(keyword);
            if (!normalized.isEmpty() && target.contains(normalized)) return true;
        }
        return false;
    }

    private static String normalize(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }
}
