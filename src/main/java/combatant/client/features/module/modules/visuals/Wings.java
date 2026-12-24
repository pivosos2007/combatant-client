/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;

import combatant.client.config.CommonSetting;
import combatant.client.config.SettingId;
import combatant.client.config.values.NumberValue;
import combatant.client.config.values.RGBAColorValue;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.render.engine.pipeline.world.WorldRenderPipelines;
import combatant.client.render.engine.renderer.Renderer3D;
import combatant.client.render.engine.uniform.MeshBuilder;
import combatant.client.render.engine.world.WorldRenderContributions;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

import static combatant.client.render.engine.animation.AnimatedRenderColors.mixArgb;

@ModuleInfo(id = "wings", displayName = "Wings", category = ModuleCategory.VISUALS,
        subcategory = ModuleSubcategory.COSMETIC, description = "module.wings.description")
public final class Wings extends Module implements WorldRenderContributions.TerrainIntegrated {
    @CommonSetting("render.primary_color") @SettingId private final RGBAColorValue primaryColor =
            new RGBAColorValue("primary_color", "#EE6542CF");
    @CommonSetting("render.secondary_color") @SettingId private final RGBAColorValue secondaryColor =
            new RGBAColorValue("secondary_color", "#ED70F5FF");
    @CommonSetting({"render.scale", "scale"}) @SettingId private final NumberValue<Float> scale =
            new NumberValue<>("scale", 1.0f, 0.5f, 1.5f);
    @SettingId private final NumberValue<Float> flapStrength =
            new NumberValue<>("flap_strength", 1.0f, 0.0f, 1.75f);

    @Override
    public void renderWorld(Renderer3D renderer, Renderer3D depthRenderer, float tickDelta) {
        Minecraft mc = Minecraft.getInstance();
        var player = mc.player;
        if (!isEnabled() || player == null || mc.level == null || mc.options.getCameraType().isFirstPerson()
                || !player.isAlive() || player.isInvisible() || player.isSpectator() || player.isSleeping()
                || player.isVisuallySwimming() || player.isFallFlying()
                || player.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA)) return;

        MeshBuilder mesh = renderer.batch(WorldRenderPipelines.WORLD_COLORED_DEPTH, Renderer3D.DepthMode.PRE_DEPTH);
        if (mesh == null) return;
        Vec3 origin = player.getPosition(tickDelta).add(0, player.getBbHeight() * 0.73, 0);
        double yaw = Math.toRadians(Mth.rotLerp(tickDelta, player.yBodyRotO, player.yBodyRot));
        double gait = Math.min(1, player.getDeltaMovement().horizontalDistance() * 4);
        double size = scale.get();
        var pose = WingsGeometry.Pose.at(yaw, player.tickCount + (double) tickDelta, gait, flapStrength.get(), size);
        int base = primaryColor.getArgb(), tip = secondaryColor.getArgb();
        int light = mixArgb(base, tip, 0.65f), shade = mixArgb(base, tip, 0.14f);
        int ridge = mixArgb(light, (light & 0xff000000) | 0xffffff, 0.48f);
        mesh.ensureCapacity(WingsGeometry.BLADES * 10, WingsGeometry.BLADES * 24);
        WingsGeometry.emit(pose, (a, b, c, d, e) -> {
            int root = vertex(mesh, origin, a, base);
            int upper = vertex(mesh, origin, b, light);
            int end = vertex(mesh, origin, c, tip);
            int lower = vertex(mesh, origin, d, shade);
            int peak = vertex(mesh, origin, e, ridge);
            mesh.triangle(root, upper, peak);
            mesh.triangle(upper, end, peak);
            mesh.triangle(end, lower, peak);
            mesh.triangle(lower, root, peak);
        });
    }

    private static int vertex(MeshBuilder mesh, Vec3 origin, WingsGeometry.Point p, int color) {
        mesh.vec3(origin.x + p.x(), origin.y + p.y(), origin.z + p.z())
                .color(color >>> 16 & 255, color >>> 8 & 255, color & 255, color >>> 24);
        return mesh.next();
    }
}

