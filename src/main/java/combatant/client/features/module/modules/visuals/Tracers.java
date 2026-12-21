/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;

import combatant.client.config.SettingId;
import combatant.client.render.engine.hud.HudRenderContributions;
import combatant.client.render.engine.hud.HudPlacement;
import combatant.client.render.engine.hud.HudAnchor;
import combatant.client.render.engine.world.WorldRenderContributions;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.ModeValue;
import combatant.client.config.values.NumberValue;
import combatant.client.config.values.RGBAColorValue;
import combatant.client.features.module.*;
import combatant.client.features.module.Module;
import combatant.client.features.relations.CategoryService;
import combatant.client.mixininterface.IEntity;
import combatant.client.runtime.animation.interpolation.ScalarInterpolation;
import combatant.client.util.FastFps;
import combatant.client.render.engine.core.ViewportContext;
import combatant.client.render.engine.pipeline.ui.UiTexturePipelines;
import combatant.client.render.engine.renderer.MeshRenderer;
import combatant.client.render.engine.renderer.Renderer3D;
import combatant.client.render.engine.renderer.ui.UiDeferredScheduler;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.text.TextRenderer;
import combatant.client.render.engine.uniform.MeshBuilder;
import combatant.client.util.render.ArrowPlacement;
import combatant.client.util.screen.ClientScreen;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

@ModuleInfo(id = "tracers", displayName = "Tracers", aliases = {"arrows", "lines"}, category = ModuleCategory.VISUALS, subcategory = ModuleSubcategory.ESP,
        description = "module.tracers.description")
@HudPlacement(HudAnchor.BEFORE_HOTBAR)
public class Tracers extends Module implements WorldRenderContributions.Contributor, HudRenderContributions.Foreground {

    private static final String SETTING_TRACE_FRIENDS = "trace_friends";
    private static final String SETTING_MOVE_RADIUS_BONUS = "move_radius_bonus";
    private static final String SETTING_MODE = "mode";
    private static final String SETTING_ARROW_TEXTURE = "arrow_texture";
    private static final String SETTING_ARROW_RADIUS = "arrow_radius";
    private static final String SETTING_ARROW_SIZE = "arrow_size";
    private static final Identifier ARROW_1 = Identifier.fromNamespaceAndPath("combatant", "textures/hud/elements/arrow.png");
    private static final Identifier ARROW_2 = Identifier.fromNamespaceAndPath("combatant", "textures/hud/elements/arrow2.png");
    private static final Identifier ARROW_3 = Identifier.fromNamespaceAndPath("combatant", "textures/hud/elements/arrow3.png");
    private static final Identifier ARROW_4 = Identifier.fromNamespaceAndPath("combatant", "textures/hud/elements/arrow4.png");
    private static final float BASE_RADIUS = 48.0f;
    private static final float INVENTORY_RADIUS_BONUS = 50.0f;
    private static final float MOVE_RADIUS_BONUS = 1.5f;
    private static final float ARROW_W = 10.0f;
    private static final float ARROW_H = 10.0f;
    private static final float ARROW_OFFSET_X = -5.0f;
    private static final float ARROW_OFFSET_Y = -6.0f;
    private static final int ARROW_ALPHA = 235;
    private static final float ARROW_ROTATION_OFFSET_DEG = 90.0f;
    private static final float ARROW_DISTANCE_NEAR = 6.0f;
    private static final float ARROW_DISTANCE_FAR = 60.0f;
    private static final float ARROW_RADIUS_MIN_FACTOR = 0.55f;
    private static final float ARROW_RADIUS_MAX_FACTOR = 1.0f;
    private static final MeshBuilder ARROW_MESH =
            new MeshBuilder(UiTexturePipelines.UI_TEXTURED_ADDITIVE_TRANSFORMED);
    private static final Matrix4f IDENTITY = new Matrix4f();
    private static final int ARROW_STRIDE = 4;
    private static float[] arrowData = new float[64 * ARROW_STRIDE];
    private static int[] arrowArgb = new int[64];
    private static int arrowCount;
    private final Minecraft mc = Minecraft.getInstance();
    @SettingId(SETTING_TRACE_FRIENDS) private final BooleanValue traceFriendsValue = new BooleanValue("tracersTraceFriends", false);
    @SettingId(SETTING_MODE) private final ModeValue tracersMode =
            new ModeValue("tracersMode", "Lines", "Lines", "Arrows");
    @SettingId(SETTING_MOVE_RADIUS_BONUS) private final BooleanValue moveRadiusBonusValue =
            new BooleanValue("tracersMoveRadiusBonus", false).visibleWhen(this::isArrowsMode);
    @SettingId(SETTING_ARROW_TEXTURE) private final ModeValue arrowTexture =
            new ModeValue("tracersArrowTexture", "Arrow", "Arrow", "Arrow2", "Arrow3", "Arrow4").visibleWhen(this::isArrowsMode);
    @SettingId(SETTING_ARROW_RADIUS) private final NumberValue<Float> arrowRadius =
            new NumberValue<Float>("tracersArrowRadius", BASE_RADIUS, 20.0f, 140.0f).visibleWhen(this::isArrowsMode);
    @SettingId(SETTING_ARROW_SIZE) private final NumberValue<Float> arrowSize =
            new NumberValue<Float>("tracersArrowSize", 1.0f, 0.5f, 2.0f).visibleWhen(this::isArrowsMode);
    @SettingId("arrow_distance_color") private final BooleanValue arrowDistanceColor =
            new BooleanValue("tracersArrowDistanceColor", false).visibleWhen(this::isArrowsMode);
    @SettingId("arrow_near_color") private final RGBAColorValue arrowNearColor =
            new RGBAColorValue("tracersArrowNearColor", "#FFFF3B30").visibleWhen(() -> isArrowsMode() && arrowDistanceColor.get());
    @SettingId("arrow_far_color") private final RGBAColorValue arrowFarColor =
            new RGBAColorValue("tracersArrowFarColor", "#FF34C759").visibleWhen(() -> isArrowsMode() && arrowDistanceColor.get());
    private float animationStep;
    private float animatedYaw;
    private float animatedPitch;
    private float yaw;

    private static boolean isMoving(Vec2 move) {
        if (move == null) return false;
        return move.x != 0.0f || move.y != 0.0f;
    }

    private static boolean isNameValid(String name) {
        if (name == null) return false;
        int len = name.length();
        if (len < 3 || len > 16) return false;
        for (int i = 0; i < len; i++) {
            char c = name.charAt(i);
            if (c == '_') continue;
            if (!Character.isLetterOrDigit(c)) return false;
        }
        return true;
    }

    private static int withAlpha(int argb, int alpha) {
        int a = Mth.clamp(alpha, 0, 255);
        return (argb & 0x00FFFFFF) | (a << 24);
    }

    private static float radiusFactorForDistance(double distance) {
        return ArrowPlacement.radiusFactor(distance, ARROW_DISTANCE_NEAR, ARROW_DISTANCE_FAR,
                ARROW_RADIUS_MIN_FACTOR, ARROW_RADIUS_MAX_FACTOR);
    }

    private static void queueArrow(double x, double y, float angleRad, int argb, float scale) {
        if (arrowCount == arrowData.length) {
            arrowData = java.util.Arrays.copyOf(arrowData, arrowData.length * 2);
            arrowArgb = java.util.Arrays.copyOf(arrowArgb, arrowArgb.length * 2);
        }
        int base = arrowCount * ARROW_STRIDE;
        arrowData[base] = (float) x;
        arrowData[base + 1] = (float) y;
        arrowData[base + 2] = angleRad;
        arrowData[base + 3] = scale;
        arrowArgb[arrowCount++] = argb;
    }

    /** Submits the queued arrow geometry as one batched draw for the frame. */
    private static void flushArrows(Identifier textureId, int count) {
        if (textureId == null || count <= 0) return;
        UiDeferredScheduler.deferAction(() -> drawArrows(textureId, count));
    }

    private static void drawArrows(Identifier textureId, int count) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.gameRenderer == null || mc.gameRenderer.mainRenderTarget() == null) return;
        AbstractTexture tex = mc.getTextureManager().getTexture(textureId);
        if (tex == null) return;
        GpuTextureView view = tex.getTextureView();
        GpuSampler sampler = tex.getSampler();
        if (view == null || sampler == null) return;

        ARROW_MESH.begin();
        for (int n = 0; n < count; n++) {
            int base = n * ARROW_STRIDE;
            float cx = arrowData[base];
            float cy = arrowData[base + 1];
            float cos = Mth.cos(arrowData[base + 2]);
            float sin = Mth.sin(arrowData[base + 2]);
            float scale = arrowData[base + 3];
            int argb = arrowArgb[n];
            float x0 = ARROW_OFFSET_X * scale;
            float y0 = ARROW_OFFSET_Y * scale;
            float x1 = (ARROW_OFFSET_X + ARROW_W) * scale;
            float y1 = (ARROW_OFFSET_Y + ARROW_H) * scale;
            ARROW_MESH.ensureQuadCapacity();
            int i1 = ARROW_MESH.vec2(cx + x0 * cos - y0 * sin, cy + x0 * sin + y0 * cos)
                    .vec2(0, 0).colorArgb(argb).next();
            int i2 = ARROW_MESH.vec2(cx + x0 * cos - y1 * sin, cy + x0 * sin + y1 * cos)
                    .vec2(0, 1).colorArgb(argb).next();
            int i3 = ARROW_MESH.vec2(cx + x1 * cos - y1 * sin, cy + x1 * sin + y1 * cos)
                    .vec2(1, 1).colorArgb(argb).next();
            int i4 = ARROW_MESH.vec2(cx + x1 * cos - y0 * sin, cy + x1 * sin + y0 * cos)
                    .vec2(1, 0).colorArgb(argb).next();
            ARROW_MESH.quad(i1, i2, i3, i4);
        }
        ARROW_MESH.end();

        MeshRenderer.begin()
                .attachments(mc.gameRenderer.mainRenderTarget())
                .pipeline(UiTexturePipelines.UI_TEXTURED_ADDITIVE_TRANSFORMED)
                .mesh(ARROW_MESH)
                .transform(IDENTITY)
                .sampler("u_Texture", view, sampler)
                .end();
    }

    @Override
    public void renderWorld(Renderer3D renderer, Renderer3D depthRenderer, float tickDelta) {
        if (!isEnabled() || mc.level == null || mc.player == null) return;
        if (!isLinesMode()) return;

        Vec3 camPos = getActiveCameraPos(tickDelta);
        Vec3 look = getActiveCameraLook(tickDelta);
        Vec3 start = camPos.add(look.scale(10.0));

        MeshBuilder mesh = null;
        for (Player p : mc.level.players()) {
            if (p == mc.player) continue;
            if (!traceFriendsValue.get() && CategoryService.isFriend(p)) continue;

            int c = resolveColor(p);
            Vec3 targetWorld = obtainEntityLerpedPos(p, tickDelta);

            if (mesh == null) {
                mesh = renderer.lines();
                if (mesh == null) return;
            }
            mesh.ensureLineCapacity();
            int i1 = mesh.vec3(start.x, start.y, start.z).color((c >> 16) & 255, (c >> 8) & 255, c & 255, (c >> 24) & 255).next();
            int i2 = mesh.vec3(targetWorld.x, targetWorld.y, targetWorld.z).color((c >> 16) & 255, (c >> 8) & 255, c & 255, (c >> 24) & 255).next();
            mesh.line(i1, i2);
        }
    }

    @Override
    public void renderHudForeground(UiDrawContext renderer, TextRenderer textRenderer, net.minecraft.client.gui.GuiGraphicsExtractor ctx, float tickDelta) {
        if (!isEnabled() || mc.level == null || mc.player == null) return;
        if (!isArrowsMode()) return;
        if (!mc.options.getCameraType().isFirstPerson()) return;

        Vec2 move = mc.player.input != null ? mc.player.input.getMoveVector() : Vec2.ZERO;
        float moveX = move.x;
        float moveZ = move.y;

        float scale = ViewportContext.getScaleFactor();
        float moveScale = moveRadiusBonusValue.get() ? 10.0f : 0.0f;
        animatedYaw = ScalarInterpolation.stepByRateIeee(animatedYaw, moveX * moveScale * scale, FastFps.frameTiming().frameDeltaSeconds(), 5.0f);
        animatedPitch = ScalarInterpolation.stepByRateIeee(animatedPitch, moveZ * moveScale * scale, FastFps.frameTiming().frameDeltaSeconds(), 5.0f);

        yaw = ScalarInterpolation.stepByRateIeee(yaw, getActiveCameraYaw(), FastFps.frameTiming().frameDeltaSeconds(), 10.0f);

        float size = arrowRadius.get();
        if (ClientScreen.current() instanceof InventoryScreen) {
            size += INVENTORY_RADIUS_BONUS;
        }
        if (moveRadiusBonusValue.get() && isMoving(move)) {
            size += MOVE_RADIUS_BONUS;
        }
        animationStep = ScalarInterpolation.stepByRateIeee(animationStep, size * scale, FastFps.frameTiming().frameDeltaSeconds(), 6.0f);

        double centerX = mc.getWindow().getWidth() * 0.5;
        double centerY = mc.getWindow().getHeight() * 0.5;

        Vec3 camPos = getActiveCameraPos(tickDelta);
        Identifier textureId = resolveArrowTexture();
        arrowCount = 0;
        for (Player player : mc.level.players()) {
            if (player == mc.player) continue;
            if (!traceFriendsValue.get() && CategoryService.isFriend(player)) continue;

            Vec3 targetWorld = obtainEntityLerpedPos(player, tickDelta);
            double relX = targetWorld.x - camPos.x;
            double relZ = targetWorld.z - camPos.z;

            double angleDeg = ArrowPlacement.screenAngleDeg(relX, relZ, yaw);

            double dist = targetWorld.distanceTo(camPos);
            float radiusFactor = shouldUseAdaptiveRadius() ? radiusFactorForDistance(dist) : 1.0f;
            double radius = animationStep * radiusFactor;
            ArrowPlacement.Point point = ArrowPlacement.onCircle(angleDeg, radius, centerX + animatedYaw, centerY + animatedPitch);

            int baseColor = arrowDistanceColor.get()
                    ? ArrowPlacement.distanceColor(dist, ARROW_DISTANCE_NEAR, ARROW_DISTANCE_FAR,
                    arrowNearColor.getArgb(), arrowFarColor.getArgb())
                    : resolveColor(player);
            int color = withAlpha(baseColor, ARROW_ALPHA);
            float rotRad = (float) Math.toRadians(angleDeg + ARROW_ROTATION_OFFSET_DEG);
            queueArrow(point.x(), point.y(), rotRad, color, scale * arrowSize.get());
        }
        flushArrows(textureId, arrowCount);
    }

    private Vec3 getActiveCameraPos(float tickDelta) {
        Freecam fc = Modules.get(Freecam.class);
        if (fc != null && fc.isEnabled()) {
            return new Vec3(
                    Mth.lerp(tickDelta, fc.camPosPrev.x, fc.camPos.x),
                    Mth.lerp(tickDelta, fc.camPosPrev.y, fc.camPos.y),
                    Mth.lerp(tickDelta, fc.camPosPrev.z, fc.camPos.z)
            );
        }
        return mc.gameRenderer.mainCamera().position();
    }

    private Vec3 getActiveCameraLook(float tickDelta) {
        Freecam fc = Modules.get(Freecam.class);
        if (fc != null && fc.isEnabled()) {
            float yaw = (float) Math.toRadians(fc.camYaw);
            float pitch = (float) Math.toRadians(fc.camPitch);

            return new Vec3(
                    -Math.sin(yaw) * Math.cos(pitch),
                    -Math.sin(pitch),
                    Math.cos(yaw) * Math.cos(pitch)
            ).normalize();
        }
        return mc.player.getViewVector(tickDelta).normalize();
    }

    private float getActiveCameraYaw() {
        Freecam fc = Modules.get(Freecam.class);
        if (fc != null && fc.isEnabled()) {
            return fc.camYaw;
        }
        return mc.gameRenderer.mainCamera().yRot();
    }

    public void render3DTracersRaw(
            Renderer3D renderer,
            float tickDelta,
            List<Vec3> targets,
            int argb
    ) {
        if (mc.player == null || mc.level == null || targets == null || targets.isEmpty()) return;

        Vec3 camPos = getActiveCameraPos(tickDelta);
        Vec3 look = getActiveCameraLook(tickDelta);
        Vec3 start = camPos.add(look.scale(10.0));

        int a = (argb >> 24) & 255;
        int r = (argb >> 16) & 255;
        int g = (argb >> 8) & 255;
        int b = argb & 255;

        MeshBuilder mesh = null;
        for (Vec3 targetWorld : targets) {
            if (mesh == null) {
                mesh = renderer.lines();
                if (mesh == null) return;
            }
            mesh.ensureLineCapacity();
            int i1 = mesh.vec3(start.x, start.y, start.z).color(r, g, b, a).next();
            int i2 = mesh.vec3(targetWorld.x, targetWorld.y, targetWorld.z).color(r, g, b, a).next();
            mesh.line(i1, i2);
        }
    }

    private Vec3 obtainEntityLerpedPos(Entity e, float f) {
        try {
            return e.getPosition(f);
        } catch (Throwable t) {
            if (e instanceof IEntity a) {
                return a.get$InstantRenderPos().lerp(e.position(), f);
            }
            return e.position();
        }
    }

    private int resolveColor(Player p) {
        return CategoryService.getColor(p);
    }

    private boolean shouldUseAdaptiveRadius() {
        if (mc.player == null) return true;
        return !(ClientScreen.current() instanceof InventoryScreen);
    }

    private Identifier resolveArrowTexture() {
        String mode = arrowTexture.get();
        if ("Arrow2".equalsIgnoreCase(mode)) return ARROW_2;
        if ("Arrow3".equalsIgnoreCase(mode)) return ARROW_3;
        if ("Arrow4".equalsIgnoreCase(mode)) return ARROW_4;
        return ARROW_1;
    }

    private boolean isLinesMode() {
        return "Lines".equalsIgnoreCase(tracersMode.get());
    }

    private boolean isArrowsMode() {
        return "Arrows".equalsIgnoreCase(tracersMode.get());
    }

}
