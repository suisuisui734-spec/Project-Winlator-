package com.winlator.cmod.graphics;

import com.winlator.cmod.core.DefaultVersion;
import com.winlator.cmod.execution.DependencyDetector;

import java.util.Set;

/**
 * Conservative per-game graphics plan. It recommends a route from PE imports and the
 * active Android Vulkan probe; it does not claim that a baseline probe guarantees game
 * compatibility.
 */
public final class GameGraphicsAutoProfile {
    public enum Backend { DXVK_VKD3D, WINED3D, KEEP_CURRENT }

    public static final class Recommendation {
        public final Backend backend;
        public final String wrapperId;
        public final String dxvkVersion;
        public final String vkd3dVersion;
        public final String reason;

        private Recommendation(Backend backend, String wrapperId, String dxvkVersion,
                               String vkd3dVersion, String reason) {
            this.backend = backend;
            this.wrapperId = wrapperId;
            this.dxvkVersion = dxvkVersion;
            this.vkd3dVersion = vkd3dVersion;
            this.reason = reason;
        }
    }

    private static final String VKD3D_BASELINE_VERSION = "2.14.1";

    private GameGraphicsAutoProfile() {}

    public static Recommendation recommend(GraphicsCapabilities caps,
                                           Set<DependencyDetector.GraphicsApi> apis) {
        if (caps == null || apis == null || apis.isEmpty()
                || apis.contains(DependencyDetector.GraphicsApi.UNKNOWN)
                || apis.contains(DependencyDetector.GraphicsApi.VULKAN)) {
            return keep("The executable API or active GPU capability probe is unknown; keep the saved game profile.");
        }

        boolean d3d12 = apis.contains(DependencyDetector.GraphicsApi.DIRECT3D12);
        boolean d3d8To11 = apis.contains(DependencyDetector.GraphicsApi.DIRECT3D8)
                || apis.contains(DependencyDetector.GraphicsApi.DIRECT3D9)
                || apis.contains(DependencyDetector.GraphicsApi.DIRECT3D10)
                || apis.contains(DependencyDetector.GraphicsApi.DIRECT3D11);
        boolean dxvkSupported = caps.supportsDxvkBaseline();
        boolean vkd3dSupported = caps.supportsVkd3dBaseline();

        if (d3d12 && vkd3dSupported) {
            String dxvk = dxvkSupported ? DefaultVersion.DXVK : "None";
            return new Recommendation(Backend.DXVK_VKD3D, "dxvk+vkd3d", dxvk,
                    VKD3D_BASELINE_VERSION,
                    "D3D12 imports and the conservative VKD3D Vulkan baseline were detected. Per-game feature support still needs testing.");
        }

        if (d3d8To11 && dxvkSupported) {
            return new Recommendation(Backend.DXVK_VKD3D, "dxvk+vkd3d",
                    DefaultVersion.DXVK, "None",
                    "Direct3D 8–11 imports and the conservative DXVK Vulkan baseline were detected. Per-game extension support still needs testing.");
        }

        if (d3d12 || d3d8To11) {
            return new Recommendation(Backend.WINED3D, "wined3d", "None", "None",
                    "The active Vulkan probe did not confirm the required baseline; use the existing WineD3D/OpenGL fallback.");
        }

        if (apis.contains(DependencyDetector.GraphicsApi.DIRECTDRAW)
                || apis.contains(DependencyDetector.GraphicsApi.OPENGL)) {
            return new Recommendation(Backend.WINED3D, "wined3d", "None", "None",
                    "The executable imports DirectDraw/OpenGL rather than a Direct3D Vulkan path; keep the WineD3D-compatible route.");
        }

        return keep("No supported graphics API was identified; keep the saved game profile.");
    }

    private static Recommendation keep(String reason) {
        return new Recommendation(Backend.KEEP_CURRENT, "", "", "", reason);
    }
}
