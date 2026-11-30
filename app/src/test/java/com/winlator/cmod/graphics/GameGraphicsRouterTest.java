package com.winlator.cmod.graphics;

import com.winlator.cmod.execution.DependencyDetector;
import org.junit.Test;
import java.util.EnumSet;
import static org.junit.Assert.*;

public class GameGraphicsRouterTest {
    private GraphicsCapabilities capableMali() {
        return new GraphicsCapabilities("Mali-G715", "1.3", 0x13B5,
                new String[]{"VK_KHR_swapchain", "VK_KHR_synchronization2"});
    }

    @Test
    public void d3d11SelectsDxvkWhenVulkanBaselineIsPresent() {
        GameGraphicsRouter.Route route = GameGraphicsRouter.select(
                EnumSet.of(DependencyDetector.GraphicsApi.DIRECT3D11),
                capableMali(), null, null, null);
        assertEquals("DXVK", route.backend);
        assertTrue(route.wrapper.startsWith("dxvk-"));
        assertTrue(route.wrapper.contains(";None;"));
    }

    @Test
    public void d3d12SelectsVkd3dWithoutInstallingDxvk() {
        GameGraphicsRouter.Route route = GameGraphicsRouter.select(
                EnumSet.of(DependencyDetector.GraphicsApi.DIRECT3D12),
                capableMali(), null, "None", "none");
        assertEquals("VKD3D", route.backend);
        assertTrue(route.wrapper.startsWith("vkd3d-2.14.1;"));
        assertFalse(route.wrapper.contains("dxvk-"));
    }

    @Test
    public void mixedD3d11AndD3d12SelectsBothLayers() {
        GameGraphicsRouter.Route route = GameGraphicsRouter.select(
                EnumSet.of(DependencyDetector.GraphicsApi.DIRECT3D11,
                        DependencyDetector.GraphicsApi.DIRECT3D12),
                capableMali(), "1.10.3", "2.14.1", "none");
        assertEquals("DXVK + VKD3D", route.backend);
        assertTrue(route.wrapper.contains("dxvk-1.10.3;vkd3d-2.14.1;"));
    }

    @Test
    public void missingVulkanBaselineFallsBackToWineD3d() {
        GraphicsCapabilities unknown = new GraphicsCapabilities("Unknown", "Unavailable", new String[0]);
        GameGraphicsRouter.Route route = GameGraphicsRouter.select(
                EnumSet.of(DependencyDetector.GraphicsApi.DIRECT3D11),
                unknown, null, null, null);
        assertEquals("WineD3D", route.backend);
        assertEquals("wined3d", route.wrapper);
    }
}
