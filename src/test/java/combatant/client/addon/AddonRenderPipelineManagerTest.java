package combatant.client.addon;

import combatant.client.api.v0.render.CombatantRenderStage;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AddonRenderPipelineManagerTest {
    @Test
    void unloadReleasesOnlyTheRequestedAddonsCallbacks() {
        var stage = CombatantRenderStage.HUD_RAW;
        try {
            assertTrue(AddonRenderPipelineManager.register("snap-a", "hud", stage, ctx -> {}));
            assertTrue(AddonRenderPipelineManager.register("snap-b", "hud", stage, ctx -> {}));
            assertFalse(AddonRenderPipelineManager.register("snap-a", "hud", stage, ctx -> {}));
            AddonRenderPipelineManager.unregisterAddon("snap-a");
            assertTrue(AddonRenderPipelineManager.register("snap-a", "hud", stage, ctx -> {}));
            assertFalse(AddonRenderPipelineManager.register("snap-b", "hud", stage, ctx -> {}));
        } finally {
            AddonRenderPipelineManager.unregisterAddon("snap-a");
            AddonRenderPipelineManager.unregisterAddon("snap-b");
        }
    }
}
