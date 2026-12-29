/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;

import combatant.client.config.SettingId;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.NumberValue;
import combatant.client.config.values.RGBAColorValue;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.features.relations.CategoryService;
import combatant.client.render.engine.RenderState;
import combatant.client.render.engine.pipeline.world.WorldRenderPipelines;
import combatant.client.render.engine.renderer.Renderer3D;
import combatant.client.render.engine.uniform.MeshBuilder;
import combatant.client.render.engine.world.WorldRenderContributions;
import combatant.client.render.helpers.PlayerPoseCapture;
import combatant.client.render.helpers.PlayerPoseCapture.PartId;
import combatant.client.render.helpers.PlayerPoseCapture.Pose;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;

@ModuleInfo(
        id = "skeleton",
        displayName = "Skeleton",
        aliases = {"bones"},
        category = ModuleCategory.VISUALS, subcategory = ModuleSubcategory.ESP,
        description = "module.skeleton.description")
public final class Skeleton extends Module implements WorldRenderContributions.Contributor, WorldRenderContributions.PlayerPoseDemand {
    @SettingId("color") private final RGBAColorValue color = new RGBAColorValue("skeleton_color", "#FFFFFFFF");
    @SettingId("relation_color") private final BooleanValue relationColor = new BooleanValue("skeleton_relation_color", true);
    @SettingId("line_width") private final NumberValue<Float> lineWidth = new NumberValue<Float>("skeleton_line_width", 1.5f, 0.5f, 6.0f);
    @SettingId("max_distance") private final NumberValue<Integer> maxDistance = new NumberValue<Integer>("skeleton_max_distance", 64, 8, 256);
    @SettingId("through_walls") private final BooleanValue throughWalls = new BooleanValue("skeleton_through_walls", true);
    @SettingId("show_self") private final BooleanValue showSelf = new BooleanValue("skeleton_show_self", false);
    private static final int HEAD_TOP = 0;
    private static final int NECK = 3;
    private static final int PELVIS = 6;
    private static final int RIGHT_SHOULDER = 9;
    private static final int LEFT_SHOULDER = 12;
    private static final int RIGHT_HAND = 15;
    private static final int LEFT_HAND = 18;
    private static final int RIGHT_HIP = 21;
    private static final int LEFT_HIP = 24;
    private static final int RIGHT_FOOT = 27;
    private static final int LEFT_FOOT = 30;
    private final double[] posePoints = new double[33];

    @Override
    public boolean requiresPlayerPose() {
        return true;
    }

    @Override
    public void renderWorld(Renderer3D renderer, Renderer3D depthRenderer, float tickDelta) {
        Minecraft mc = Minecraft.getInstance();
        if (renderer == null || mc.level == null || mc.player == null) return;

        float previous = RenderState.lineWidth;
        MeshBuilder lines;
        try {
            RenderState.lineWidth = lineWidth.get();
            lines = renderer.batch(WorldRenderPipelines.WORLD_COLORED_LINES,
                    throughWalls.get() ? Renderer3D.DepthMode.NONE : Renderer3D.DepthMode.MAIN);
        } finally {
            RenderState.lineWidth = previous;
        }
        if (lines == null) return;

        double maxSq = (double) maxDistance.get() * maxDistance.get();
        boolean firstPerson = mc.options.getCameraType().isFirstPerson();
        for (Player player : mc.level.players()) {
            if (player == mc.player && (!showSelf.get() || firstPerson)) continue;
            if (player.isInvisible() || player.distanceToSqr(mc.player) > maxSq) continue;
            Pose pose = PlayerPoseCapture.latest(player.getId());
            if (pose == null) continue;
            int argb = relationColor.get() ? CategoryService.getColor(player) : color.getArgb();
            draw(lines, pose, argb);
        }
    }

    private void draw(MeshBuilder lines, Pose pose, int argb) {
        var head = pose.part(PartId.HEAD);
        var body = pose.part(PartId.BODY);
        var rArm = pose.part(PartId.RIGHT_ARM);
        var lArm = pose.part(PartId.LEFT_ARM);
        var rLeg = pose.part(PartId.RIGHT_LEG);
        var lLeg = pose.part(PartId.LEFT_LEG);
        double[] points = posePoints;

        pose.writeWorld(head, head.centerX(), head.minY(), head.centerZ(), points, HEAD_TOP);
        pose.writeWorld(body, body.centerX(), body.minY(), body.centerZ(), points, NECK);
        pose.writeWorld(body, body.centerX(), body.maxY(), body.centerZ(), points, PELVIS);
        pose.writeWorld(rArm, 0, 0, 0, points, RIGHT_SHOULDER);
        pose.writeWorld(lArm, 0, 0, 0, points, LEFT_SHOULDER);
        pose.writeWorld(rArm, rArm.centerX(), rArm.maxY(), rArm.centerZ(), points, RIGHT_HAND);
        pose.writeWorld(lArm, lArm.centerX(), lArm.maxY(), lArm.centerZ(), points, LEFT_HAND);
        pose.writeWorld(rLeg, 0, 0, 0, points, RIGHT_HIP);
        pose.writeWorld(lLeg, 0, 0, 0, points, LEFT_HIP);
        pose.writeWorld(rLeg, rLeg.centerX(), rLeg.maxY(), rLeg.centerZ(), points, RIGHT_FOOT);
        pose.writeWorld(lLeg, lLeg.centerX(), lLeg.maxY(), lLeg.centerZ(), points, LEFT_FOOT);

        line(lines, points, HEAD_TOP, NECK, argb);
        line(lines, points, NECK, PELVIS, argb);
        line(lines, points, RIGHT_SHOULDER, LEFT_SHOULDER, argb);
        line(lines, points, RIGHT_SHOULDER, RIGHT_HAND, argb);
        line(lines, points, LEFT_SHOULDER, LEFT_HAND, argb);
        line(lines, points, RIGHT_HIP, LEFT_HIP, argb);
        line(lines, points, RIGHT_HIP, RIGHT_FOOT, argb);
        line(lines, points, LEFT_HIP, LEFT_FOOT, argb);
    }

    private static void line(MeshBuilder mesh, double[] points, int a, int b, int argb) {
        int al = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int bl = argb & 0xFF;
        mesh.ensureLineCapacity();
        int i1 = mesh.vec3(points[a], points[a + 1], points[a + 2]).color(r, g, bl, al).next();
        int i2 = mesh.vec3(points[b], points[b + 1], points[b + 2]).color(r, g, bl, al).next();
        mesh.line(i1, i2);
    }
}
