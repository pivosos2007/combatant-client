/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;

import combatant.client.config.CommonSetting;
import combatant.client.config.SettingId;
import combatant.client.config.values.BooleanValue;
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
import combatant.client.render.helpers.HeadAnchor;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

import static combatant.client.render.engine.animation.AnimatedRenderColors.mixArgb;

@ModuleInfo(id = "halo", displayName = "Halo", category = ModuleCategory.VISUALS,
        subcategory = ModuleSubcategory.COSMETIC, description = "module.halo.description")
public final class Halo extends Module implements WorldRenderContributions.TerrainIntegrated {
    private static final int SEGMENTS = 48;
    private static final int VERTICES_PER_SLICE = 6;
    private static final double[] COS = new double[SEGMENTS];
    private static final double[] SIN = new double[SEGMENTS];
    private static final float[] GLINT = new float[SEGMENTS];
    static {
        for (int i = 0; i < SEGMENTS; i++) {
            double angle = i * 2 * Math.PI / SEGMENTS;
            COS[i] = Math.cos(angle);
            SIN[i] = Math.sin(angle);
            GLINT[i] = (float) Math.pow(0.5 + 0.5 * Math.cos(3 * angle), 4);
        }
    }

    @CommonSetting("render.primary_color") @SettingId private final RGBAColorValue primaryColor =
            new RGBAColorValue("primary_color", "#FFFFB253");
    @CommonSetting("render.secondary_color") @SettingId private final RGBAColorValue secondaryColor =
            new RGBAColorValue("secondary_color", "#FFFFFACB");
    @CommonSetting({"render.scale", "scale"}) @SettingId private final NumberValue<Float> scale =
            new NumberValue<>("scale", 1f, 0.65f, 1.5f);
    @SettingId("animate") private final BooleanValue animate = new BooleanValue("haloAnimate", true);

    static double height(double time, boolean moving) {
        return 0.48 + (moving ? 0.028 * Math.sin(time * 0.08) : 0);
    }

    @Override
    public void renderWorld(Renderer3D renderer, Renderer3D depthRenderer, float tickDelta) {
        Minecraft mc = Minecraft.getInstance();
        var player = mc.player;
        if (!isEnabled() || player == null || mc.level == null || mc.options.getCameraType().isFirstPerson()
                || !player.isAlive() || player.isInvisible() || player.isSpectator() || player.isSleeping()
                || player.isVisuallySwimming() || player.isFallFlying()) return;
        MeshBuilder mesh = renderer.batch(WorldRenderPipelines.WORLD_COLORED_DEPTH, Renderer3D.DepthMode.PRE_DEPTH);
        if (mesh == null) return;
        double time = player.tickCount + (double) tickDelta;
        boolean moving = animate.get();
        HeadAnchor head = HeadAnchor.of(player, tickDelta, height(time, moving), -0.05, 0);
        int base = primaryColor.getArgb(), shine = secondaryColor.getArgb();
        double size = scale.get();
        double phase = moving ? time * 0.045 : 0;
        double cos = Math.cos(phase), sin = Math.sin(phase);

        // Six shared vertices per slice form a bevelled tube and two feathered edges.
        mesh.ensureCapacity(SEGMENTS * VERTICES_PER_SLICE, SEGMENTS * 6 * 6);
        int first = -1, previous = -1;
        for (int i = 0; i < SEGMENTS; i++) {
            double x = (COS[i] * cos - SIN[i] * sin) * size;
            double z = (SIN[i] * cos + COS[i] * sin) * size;
            int rim = mixArgb(base, shine, GLINT[i]);
            int start = vertex(mesh, head, x, z, 0.330, 0, rim);
            vertex(mesh, head, x, z, 0.345, 0.014 * size, shine);
            vertex(mesh, head, x, z, 0.360, 0, rim);
            vertex(mesh, head, x, z, 0.345, -0.014 * size, shine);
            vertex(mesh, head, x, z, 0.300, 0, rim & 0xFFFFFF);
            vertex(mesh, head, x, z, 0.390, 0, rim & 0xFFFFFF);
            if (i == 0) first = start;
            else connect(mesh, previous, start);
            previous = start;
        }
        connect(mesh, previous, first);
    }

    private static void connect(MeshBuilder mesh, int a, int b) {
        for (int i = 0; i < 4; i++) {
            int next = (i + 1) % 4;
            mesh.quad(a + i, b + i, b + next, a + next);
        }
        mesh.quad(a + 4, b + 4, b, a);
        mesh.quad(a + 2, b + 2, b + 5, a + 5);
    }

    private static int vertex(MeshBuilder mesh, HeadAnchor head, double x, double z, double radius, double y, int color) {
        Vec3 o = head.origin(), r = head.right(), u = head.up(), f = head.forward();
        x *= radius;
        z *= radius;
        mesh.vec3(o.x + x * r.x + y * u.x + z * f.x,
                  o.y + x * r.y + y * u.y + z * f.y,
                  o.z + x * r.z + y * u.z + z * f.z)
                .color(color >>> 16 & 255, color >>> 8 & 255, color & 255, color >>> 24);
        return mesh.next();
    }
}
