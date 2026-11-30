package com.winlator.cmod.graphics;

import com.winlator.cmod.core.DefaultVersion;
import com.winlator.cmod.container.Container;
import com.winlator.cmod.execution.DependencyDetector;

import java.util.Set;

/**
 * Builds the concrete DXVK/VKD3D/WineD3D route for one executable.
 * It uses the executable's imported graphics APIs plus a conservative probe of
 * the active Android Vulkan driver. It never selects an Adreno-only driver on Mali.
 */
public final class GameGraphicsRouter {
    public static final class Route {
        public final String wrapper;
        public final String backend;
        public final String reason;

        private Route(String wrapper, String backend, String reason) {
            this.wrapper = wrapper;
            this.backend = backend;
            this.reason = reason;
        }
    }

    private GameGraphicsRouter() {}

    public static Route select(Set<DependencyDetector.GraphicsApi> apis,
                               GraphicsCapabilities capabilities,
                               String dxvkVersion,
                               String vkd3dVersion,
                               String ddrawrapper) {
        String dxvk = usable(dxvkVersion) ? dxvkVersion : DefaultVersion.DXVK;
        String vkd3d = usable(vkd3dVersion) && !"none".equalsIgnoreCase(vkd3dVersion)
                ? vkd3dVersion : "2.14.1";
        String draw = usable(ddrawrapper) ? ddrawrapper : Container.DEFAULT_DDRAWRAPPER;

        boolean useDxvk = false;
        boolean useVkd3d = false;
        boolean sawKnownApi = false;
        StringBuilder reasons = new StringBuilder();

        if (apis != null) {
            for (DependencyDetector.GraphicsApi api : apis) {
                if (api == null || api == DependencyDetector.GraphicsApi.UNKNOWN
                        || api == DependencyDetector.GraphicsApi.VULKAN) continue;
                sawKnownApi = true;
                MaliBackendSelector.Recommendation recommendation =
                        GraphicsBackendSelector.select(capabilities, api);
                if (recommendation.backend == MaliBackendSelector.Backend.DXVK) useDxvk = true;
                if (recommendation.backend == MaliBackendSelector.Backend.VKD3D) useVkd3d = true;
                if (reasons.length() > 0) reasons.append(" ");
                reasons.append(api.name()).append(": ").append(recommendation.reason);
            }
        }

        if (!useDxvk && !useVkd3d) {
            String reason = reasons.length() == 0
                    ? "No reliable Direct3D import information; preserve compatibility with WineD3D."
                    : reasons.toString();
            return new Route("wined3d", "WineD3D", reason);
        }

        // The launcher stores DXVK/VKD3D/DirectDraw choices as one semicolon-delimited
        // route. "None" explicitly disables the layer not required by this executable.
        String wrapper;
        if (useDxvk) {
            wrapper = "dxvk-" + dxvk + ";" + (useVkd3d ? "vkd3d-" + vkd3d : "None")
                    + ";" + draw + ";2";
        } else {
            // VKD3D-only path is recognized separately by XServerDisplayActivity.
            wrapper = "vkd3d-" + vkd3d + ";None;" + draw + ";2";
        }

        String backend = useDxvk && useVkd3d ? "DXVK + VKD3D"
                : useDxvk ? "DXVK" : "VKD3D";
        return new Route(wrapper, backend,
                (sawKnownApi ? reasons.toString() : "Graphics API detected") +
                " Vulkan=" + (capabilities != null ? capabilities.getVulkanVersion() : "Unavailable") +
                " renderer=" + (capabilities != null ? capabilities.getRenderer() : "Unavailable"));
    }

    private static boolean usable(String value) {
        return value != null && !value.trim().isEmpty();
    }
}
