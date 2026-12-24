/*
 * Combatant Client, copyright (c) 2026 pivosos2007. GPL-3.0-only.
 */
package combatant.client.features.module.modules.visuals;

import combatant.client.config.SettingId;
import combatant.client.config.values.NumberValue;
import combatant.client.config.values.RGBAColorValue;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.BlockPlacedEvent;
import combatant.client.events.impl.WorldChangeEvent;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.render.engine.math.ColorMath;
import combatant.client.render.engine.renderer.Renderer3D;
import combatant.client.render.engine.world.WorldRenderContributions;
import java.util.LinkedHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Util;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.AABB;

@ModuleInfo(
        id = "placeanimation",
        displayName = "PlaceAnimation",
        category = ModuleCategory.VISUALS, subcategory = ModuleSubcategory.COSMETIC,
        description = "module.placeanimation.description")
public final class PlaceAnimation extends Module implements WorldRenderContributions.Contributor {
    @SettingId("duration") private final NumberValue<Integer> duration =
            new NumberValue<>("placeAnimationDuration", 420, 100, 1500);
    @SettingId("outline_color") private final RGBAColorValue outline =
            new RGBAColorValue("placeAnimationOutlineColor", "#FFB5FAFF");
    @SettingId("glow_color") private final RGBAColorValue glow =
            new RGBAColorValue("placeAnimationGlowColor", "#905FA8FF");

    private record Pulse(Block block, AABB bounds, long start) {}
    private final LinkedHashMap<BlockPos, Pulse> pulses = new LinkedHashMap<>();

    @EventHandler
    private void onPlaced(BlockPlacedEvent event) {
        var level = Minecraft.getInstance().level;
        if (!isEnabled() || level == null) return;
        BlockPos pos = event.getPos();
        var state = level.getBlockState(pos);
        if (state.isAir()) return;
        var shape = state.getShape(level, pos);
        AABB bounds = shape.isEmpty() ? new AABB(pos) : shape.bounds().move(pos);
        pulses.putLast(pos, new Pulse(state.getBlock(), bounds, Util.getMillis()));
        if (pulses.size() > 24) pulses.pollFirstEntry();
    }

    @Override
    public void renderWorld(Renderer3D renderer, Renderer3D depthRenderer, float tickDelta) {
        if (!isEnabled() || pulses.isEmpty()) return;
        var level = Minecraft.getInstance().level;
        if (level == null || depthRenderer == null) return;
        long now = Util.getMillis();
        int edge = outline.getArgb();
        int halo = glow.getArgb();
        var iterator = pulses.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            Pulse pulse = entry.getValue();
            float fade = opacity(now - pulse.start(), duration.get());
            if (fade <= 0 || level.getBlockState(entry.getKey()).getBlock() != pulse.block()) {
                iterator.remove();
                continue;
            }

            // Start just outside the block faces and let the rim drift outward as it fades.
            AABB box = pulse.bounds().inflate(0.003 + (1 - fade) * 0.085);
            depthRenderer.filledBox(box, ColorMath.scaleAlpha(halo, fade * fade * 0.32f));
            depthRenderer.outlineBox(box, ColorMath.scaleAlpha(halo, fade * 0.55f), 5f);
            depthRenderer.outlineBox(box, ColorMath.scaleAlpha(edge, fade), 1.5f);
        }
    }

    static float opacity(long elapsed, int duration) {
        if (elapsed < 0 || elapsed >= duration) return 0;
        float remaining = 1 - (float) elapsed / duration;
        return remaining * remaining;
    }

    @EventHandler
    private void onWorldChange(WorldChangeEvent event) {
        pulses.clear();
    }

    @Override
    public void onDisable() {
        pulses.clear();
    }
}
