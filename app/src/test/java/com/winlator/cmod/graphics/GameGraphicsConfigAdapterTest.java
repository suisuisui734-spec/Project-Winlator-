package com.winlator.cmod.graphics;

import org.junit.Test;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import static org.junit.Assert.*;

public class GameGraphicsConfigAdapterTest {
    @Test
    public void updatesOnlyUnrealEngineSystemSettings() throws Exception {
        File root = Files.createTempDirectory("devil-game").toFile();
        File exe = new File(root, "Binaries/Win64/Game.exe");
        assertTrue(exe.getParentFile().mkdirs());
        assertTrue(exe.createNewFile());
        File config = new File(root, "Saved/Config/WindowsNoEditor/Engine.ini");
        assertTrue(config.getParentFile().mkdirs());
        Files.write(config.toPath(), ("[Core.System]\nPaths=../../../Engine/Content\n\n"
                + "[SystemSettings]\nr.ShadowQuality=1\nr.VSync=0\n").getBytes(StandardCharsets.UTF_8));

        GameGraphicsConfigAdapter.Result result = GameGraphicsConfigAdapter.apply(exe, 4, 1, 2);
        assertEquals(GameGraphicsConfigAdapter.Status.APPLIED, result.status);
        String text = new String(Files.readAllBytes(config.toPath()), StandardCharsets.UTF_8);
        assertTrue(text.contains("r.ShadowQuality=4"));
        assertTrue(text.contains("r.VSync=1"));
        assertTrue(text.contains("r.FXAA.Quality=2"));
        assertTrue(text.contains("Paths=../../../Engine/Content"));
    }

    @Test
    public void leavesNonUnrealGamesUntouched() throws Exception {
        File root = Files.createTempDirectory("devil-non-unreal").toFile();
        File exe = new File(root, "Game.exe");
        assertTrue(exe.createNewFile());
        GameGraphicsConfigAdapter.Result result = GameGraphicsConfigAdapter.apply(exe, 3, 1, 2);
        assertEquals(GameGraphicsConfigAdapter.Status.UNSUPPORTED_ENGINE_LAYOUT, result.status);
    }

    @Test
    public void gameDefaultDoesNotWriteOverrides() throws Exception {
        File root = Files.createTempDirectory("devil-default").toFile();
        File exe = new File(root, "Game/Binaries/Win64/Game.exe");
        assertTrue(exe.getParentFile().mkdirs());
        assertTrue(exe.createNewFile());
        File config = new File(root, "Game/Saved/Config/WindowsNoEditor/Engine.ini");
        assertTrue(config.getParentFile().mkdirs());
        Files.write(config.toPath(), "[SystemSettings]\nr.VSync=0\n".getBytes(StandardCharsets.UTF_8));

        GameGraphicsConfigAdapter.Result result = GameGraphicsConfigAdapter.apply(exe,
                GameGraphicsConfigAdapter.GAME_DEFAULT,
                GameGraphicsConfigAdapter.GAME_DEFAULT,
                GameGraphicsConfigAdapter.GAME_DEFAULT);
        assertEquals(GameGraphicsConfigAdapter.Status.NO_SETTINGS, result.status);
        String text = new String(Files.readAllBytes(config.toPath()), StandardCharsets.UTF_8);
        assertTrue(text.contains("r.VSync=0"));
    }
}
