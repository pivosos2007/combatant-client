/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;

import combatant.client.config.SettingId;
import combatant.client.config.values.NumberValue;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.WorldChangeEvent;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.render.engine.renderer.Renderer3D;
import combatant.client.render.engine.world.WorldRenderContributions;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.List;

@ModuleInfo(
        id = "lightoverlay",
        displayName = "LightOverlay",
        aliases = {"LightDebug"},
        category = ModuleCategory.VISUALS, subcategory = ModuleSubcategory.ESP,
        description = "module.lightoverlay.description")
public final class LightOverlay extends Module implements WorldRenderContributions.Contributor {
    @SettingId("radius") private final NumberValue<Integer> radius = new NumberValue<>("lightoverlay_radius", 6, 1, 10);
    @SettingId("threshold") private final NumberValue<Integer> threshold = new NumberValue<>("lightoverlay_threshold", 7, 0, 15);

    private final Minecraft mc = Minecraft.getInstance();
    private final List<LightOverlayMarker> markers = new ArrayList<>();
    private int cooldown;

    @Override
    public void onDisable() {
        clearMarkers();
    }

    @EventHandler
    private void onWorldChange(WorldChangeEvent event) {
        clearMarkers();
    }

    private void clearMarkers() {
        markers.clear();
        cooldown = 0;
    }

    @Override
    public void onTick() {
        ClientLevel level = mc.level;
        if (!isEnabled() || level == null || mc.player == null) {
            clearMarkers();
            return;
        }
        if (cooldown-- > 0) return;
        cooldown = 3;
        markers.clear();
        BlockPos center = mc.player.blockPosition();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int r = radius.get();
        int limit = threshold.get();
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                if (dx * dx + dz * dz > r * r) continue;
                int x = center.getX() + dx;
                int z = center.getZ() + dz;
                if (!level.hasChunkAt(pos.set(x, center.getY(), z))) continue;
                for (int y = center.getY() - 2; y <= center.getY() + 2; y++) {
                    pos.set(x, y - 1, z);
                    if (!level.getBlockState(pos).isFaceSturdy(level, pos, Direction.UP)) continue;
                    if (!level.isEmptyBlock(pos.set(x, y + 1, z)) || !level.isEmptyBlock(pos.set(x, y, z))) continue;
                    int light = level.getBrightness(LightLayer.BLOCK, pos);
                    LightOverlayMarker marker = LightOverlayMarker.at(x, y, z, light, limit);
                    if (marker != null) markers.add(marker);
                }
            }
        }
    }

    @Override
    public void renderWorld(Renderer3D renderer, Renderer3D depthRenderer, float tickDelta) {
        if (!isEnabled() || depthRenderer == null || mc.level == null || mc.player == null) return;
        for (LightOverlayMarker marker : markers) {
            if (!Renderer3D.Culling.isInFrustum(marker.bounds())) continue;
            drawStroke(depthRenderer, marker.dash(), marker.color());
            if (marker.cross() != null) drawStroke(depthRenderer, marker.cross(), marker.color());
        }
    }

    private static void drawStroke(Renderer3D renderer, AABB box, int color) {
        double y = box.maxY;
        renderer.quad(box.minX, y, box.minZ, box.minX, y, box.maxZ,
                box.maxX, y, box.maxZ, box.maxX, y, box.minZ,
                color >>> 16 & 255, color >>> 8 & 255, color & 255, color >>> 24);
    }
}
