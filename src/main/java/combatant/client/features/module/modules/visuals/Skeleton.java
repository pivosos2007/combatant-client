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
import org.joml.Vector3f;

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
    private final Vector3f poseTransformScratch = new Vector3f();
    private final double[] posePointsScratch = new double[11 * 3];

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

        double[] points = posePointsScratch;
        writeWorldPoint(points, 0, pose, head, head.centerX(), head.minY(), head.centerZ());
        writeWorldPoint(points, 1, pose, body, body.centerX(), body.minY(), body.centerZ());
        writeWorldPoint(points, 2, pose, body, body.centerX(), body.maxY(), body.centerZ());
        writeWorldPoint(points, 3, pose, rArm, 0, 0, 0);
        writeWorldPoint(points, 4, pose, lArm, 0, 0, 0);
        writeWorldPoint(points, 5, pose, rArm, rArm.centerX(), rArm.maxY(), rArm.centerZ());
        writeWorldPoint(points, 6, pose, lArm, lArm.centerX(), lArm.maxY(), lArm.centerZ());
        writeWorldPoint(points, 7, pose, rLeg, 0, 0, 0);
        writeWorldPoint(points, 8, pose, lLeg, 0, 0, 0);
        writeWorldPoint(points, 9, pose, rLeg, rLeg.centerX(), rLeg.maxY(), rLeg.centerZ());
        writeWorldPoint(points, 10, pose, lLeg, lLeg.centerX(), lLeg.maxY(), lLeg.centerZ());

        line(lines, points, 0, 1, argb);
        line(lines, points, 1, 2, argb);
        line(lines, points, 3, 4, argb);
        line(lines, points, 3, 5, argb);
        line(lines, points, 4, 6, argb);
        line(lines, points, 7, 8, argb);
        line(lines, points, 7, 9, argb);
        line(lines, points, 8, 10, argb);
    }

    private void writeWorldPoint(double[] points, int index, Pose pose, PlayerPoseCapture.Part part,
                                 float lx, float ly, float lz) {
        Vector3f v = part.frame().transformPosition(lx, ly, lz, poseTransformScratch);
        int offset = index * 3;
        points[offset] = pose.origin().x + v.x;
        points[offset + 1] = pose.origin().y + v.y;
        points[offset + 2] = pose.origin().z + v.z;
    }

    private static void line(MeshBuilder mesh, double[] points, int a, int b, int argb) {
        int al = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int bl = argb & 0xFF;
        int ao = a * 3;
        int bo = b * 3;
        mesh.ensureLineCapacity();
        int i1 = mesh.vec3(points[ao], points[ao + 1], points[ao + 2]).color(r, g, bl, al).next();
        int i2 = mesh.vec3(points[bo], points[bo + 1], points[bo + 2]).color(r, g, bl, al).next();
        mesh.line(i1, i2);
    }
}
