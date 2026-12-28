/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.world;

import combatant.client.render.engine.RenderState;
import combatant.client.render.engine.color.RenderColor;
import combatant.client.render.engine.core.CombatantWorldMatrices;
import combatant.client.render.engine.pipeline.world.WorldRenderPipelines;
import combatant.client.render.engine.renderer.Renderer3D;
import combatant.client.render.engine.renderer.ui.ItemBatchRenderer;
import combatant.client.render.engine.text.TextRenderer;
import combatant.client.render.engine.text.WorldTextRenderer;
import combatant.client.render.engine.uniform.MeshBuilder;
import combatant.client.render.helpers.MatteHudStyle;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Flat, camera-facing world UI primitives. Local coordinates are logical pixels. */
public enum WorldBillboardRenderer {
    ;

    /** Shared placeholder for Options.shadowColor when the text has no shadow (never read in that case). */
    private static final RenderColor SHADOW_UNUSED = new RenderColor(0, 0, 0, 0);
    private static final Matrix4f POSITION_SCRATCH = new Matrix4f();
    private static final Vector3f RIGHT_SCRATCH = new Vector3f();
    private static final Vector3f DOWN_SCRATCH = new Vector3f();
    private static CombatantWorldMatrices.Snapshot cachedSnapshot;
    private static Basis cachedBasis;

    public static Basis currentBasis() {
        // Billboard orientation must never depend on the mutable ambient RenderSystem
        // model-view stack. GuiItemAtlas and other off-screen passes legitimately change
        // that stack while preparing textures. Use the immutable camera view captured at
        // the beginning of the world frame, exactly like ScreenProjection does.
        CombatantWorldMatrices.Snapshot snapshot = CombatantWorldMatrices.snapshot();
        if (snapshot != null) {
            if (snapshot == cachedSnapshot && cachedBasis != null) return cachedBasis;
            snapshot.copyPosition(POSITION_SCRATCH).invert();
            RIGHT_SCRATCH.set(1f, 0f, 0f);
            POSITION_SCRATCH.transformDirection(RIGHT_SCRATCH).normalize();
            DOWN_SCRATCH.set(0f, -1f, 0f);
            POSITION_SCRATCH.transformDirection(DOWN_SCRATCH).normalize();
            if (Float.isFinite(RIGHT_SCRATCH.x) && Float.isFinite(RIGHT_SCRATCH.y) && Float.isFinite(RIGHT_SCRATCH.z)
                    && Float.isFinite(DOWN_SCRATCH.x) && Float.isFinite(DOWN_SCRATCH.y) && Float.isFinite(DOWN_SCRATCH.z)
                    && RIGHT_SCRATCH.lengthSquared() > 1.0e-8f && DOWN_SCRATCH.lengthSquared() > 1.0e-8f) {
                Basis basis = new Basis(
                        new Vec3(RIGHT_SCRATCH.x, RIGHT_SCRATCH.y, RIGHT_SCRATCH.z),
                        new Vec3(DOWN_SCRATCH.x, DOWN_SCRATCH.y, DOWN_SCRATCH.z)
                );
                cachedSnapshot = snapshot;
                cachedBasis = basis;
                return basis;
            }
        }

        RIGHT_SCRATCH.set(1f, 0f, 0f).rotate(RenderState.cameraRotation).normalize();
        DOWN_SCRATCH.set(0f, 1f, 0f).rotate(RenderState.cameraRotation).normalize();
        return new Basis(
                new Vec3(RIGHT_SCRATCH.x, RIGHT_SCRATCH.y, RIGHT_SCRATCH.z),
                new Vec3(-DOWN_SCRATCH.x, -DOWN_SCRATCH.y, -DOWN_SCRATCH.z)
        );
    }

    public static void softShadow(Renderer3D renderer,
                                  Basis basis,
                                  Vec3 anchor,
                                  double x,
                                  double y,
                                  double width,
                                  double height,
                                  double radius,
                                  double blur,
                                  double worldScale,
                                  int argb) {
        int sourceAlpha = (argb >>> 24) & 0xFF;
        if (sourceAlpha <= 0 || blur <= 0.0) return;
        emitSdfQuad(renderer, basis, anchor, x, y, width, height, radius, blur,
                worldScale, argb, 1.0f, 0.08f);
    }

    public static void roundedRect(Renderer3D renderer,
                                   Basis basis,
                                   Vec3 anchor,
                                   double x,
                                   double y,
                                   double width,
                                   double height,
                                   double radius,
                                   double worldScale,
                                   int argb) {
        if (renderer == null || basis == null || anchor == null || width <= 0.0 || height <= 0.0
                || worldScale <= 0.0 || ((argb >>> 24) & 0xFF) <= 0) {
            return;
        }

        emitSdfQuad(renderer, basis, anchor, x, y, width, height, radius, 0.0,
                worldScale, argb, 0.0f, 0.0f);
    }

    public static void roundedRectStroke(Renderer3D renderer,
                                         Basis basis,
                                         Vec3 anchor,
                                         double x,
                                         double y,
                                         double width,
                                         double height,
                                         double radius,
                                         double thickness,
                                         double worldScale,
                                         int argb) {
        if (thickness <= 0.0) return;
        emitSdfQuad(renderer, basis, anchor, x, y, width, height, radius, 0.0,
                worldScale, argb, 2.0f, (float) thickness);
    }

    public static void mattePlate(Renderer3D renderer,
                                  Basis basis,
                                  Vec3 anchor,
                                  double x,
                                  double y,
                                  double width,
                                  double height,
                                  double radius,
                                  double shadowBlur,
                                  double worldScale,
                                  float alpha) {
        float safeAlpha = Math.max(0.0f, Math.min(1.0f, alpha));
        if (safeAlpha <= 0.001f) return;
        softShadow(renderer, basis, anchor, x, y, width, height, radius, shadowBlur, worldScale,
                MatteHudStyle.withAlpha(0x000000, Math.round(112.0f * safeAlpha)));
        roundedRect(renderer, basis, anchor, x, y, width, height, radius, worldScale,
                MatteHudStyle.surfaceColor(safeAlpha));
        roundedRectStroke(renderer, basis, anchor, x, y, width, height, radius, 0.6, worldScale,
                MatteHudStyle.strokeColor(safeAlpha));
    }

    /**
     * Pixel-aligned rectangular frame made only from four-sided quad strips.
     * No SDF/rounded geometry is involved and the three bands touch exactly:
     * outer dark -> color -> inner dark.
     */
    public static void rectangularFrame(Renderer3D renderer,
                                        Basis basis,
                                        Vec3 anchor,
                                        double x,
                                        double y,
                                        double width,
                                        double height,
                                        double worldScale,
                                        int baseColor,
                                        float alpha) {
        float safeAlpha = Math.max(0.0f, Math.min(1.0f, alpha));
        if (renderer == null || basis == null || anchor == null
                || width <= 2.0 || height <= 2.0 || worldScale <= 0.0 || safeAlpha <= 0.001f) {
            return;
        }

        final double outerThickness = 1.0;
        final double colorThickness = 1.45;
        final double innerThickness = 1.0;
        int outer = MatteHudStyle.withAlpha(0x000000, Math.round(170.0f * safeAlpha));
        int color = MatteHudStyle.withAlpha(baseColor, Math.round(235.0f * safeAlpha));

        emitRectOutline(renderer, basis, anchor,
                x - outerThickness, y - outerThickness,
                width + outerThickness * 2.0, height + outerThickness * 2.0,
                outerThickness, worldScale, outer);
        emitRectOutline(renderer, basis, anchor,
                x, y, width, height,
                colorThickness, worldScale, color);

        double innerX = x + colorThickness;
        double innerY = y + colorThickness;
        double innerWidth = width - colorThickness * 2.0;
        double innerHeight = height - colorThickness * 2.0;
        if (innerWidth > innerThickness * 2.0 && innerHeight > innerThickness * 2.0) {
            emitRectOutline(renderer, basis, anchor,
                    innerX, innerY, innerWidth, innerHeight,
                    innerThickness, worldScale, outer);
        }
    }

    private static void emitRectOutline(Renderer3D renderer,
                                        Basis basis,
                                        Vec3 anchor,
                                        double x,
                                        double y,
                                        double width,
                                        double height,
                                        double thickness,
                                        double worldScale,
                                        int argb) {
        if (width <= 0.0 || height <= 0.0 || thickness <= 0.0 || ((argb >>> 24) & 0xFF) <= 0) return;
        double t = Math.min(thickness, Math.min(width, height) * 0.5);
        emitColorQuad(renderer, basis, anchor, x, y, width, t, worldScale, argb);
        emitColorQuad(renderer, basis, anchor, x, y + height - t, width, t, worldScale, argb);
        double middleHeight = Math.max(0.0, height - t * 2.0);
        if (middleHeight > 0.0) {
            emitColorQuad(renderer, basis, anchor, x, y + t, t, middleHeight, worldScale, argb);
            emitColorQuad(renderer, basis, anchor, x + width - t, y + t, t, middleHeight, worldScale, argb);
        }
    }

    /** Raw camera-facing colored quad. No SDF.**/
    public static void quad(Renderer3D renderer,
                            Basis basis,
                            Vec3 anchor,
                            double x,
                            double y,
                            double width,
                            double height,
                            double worldScale,
                            int argb) {
        if (renderer == null || basis == null || anchor == null
                || width <= 0.0 || height <= 0.0 || worldScale <= 0.0
                || ((argb >>> 24) & 0xFF) <= 0) {
            return;
        }
        emitColorQuad(renderer, basis, anchor, x, y, width, height, worldScale, argb);
    }

    private static void emitColorQuad(Renderer3D renderer,
                                      Basis basis,
                                      Vec3 anchor,
                                      double x,
                                      double y,
                                      double width,
                                      double height,
                                      double worldScale,
                                      int argb) {
        if (width <= 0.0 || height <= 0.0) return;
        MeshBuilder mesh = renderer.batch(WorldRenderPipelines.WORLD_COLORED, Renderer3D.DepthMode.NONE);
        if (mesh == null) return;

        Vec3 right = basis.right();
        Vec3 down = basis.down();
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        int a = (argb >>> 24) & 0xFF;

        mesh.ensureQuadCapacity();
        int i0 = point(mesh, anchor, right, down, x, y, worldScale).color(r, g, b, a).next();
        int i1 = point(mesh, anchor, right, down, x, y + height, worldScale).color(r, g, b, a).next();
        int i2 = point(mesh, anchor, right, down, x + width, y + height, worldScale).color(r, g, b, a).next();
        int i3 = point(mesh, anchor, right, down, x + width, y, worldScale).color(r, g, b, a).next();
        mesh.quad(i0, i1, i2, i3);
    }

    public static void text(Renderer3D renderer,
                            Basis basis,
                            TextRenderer textRenderer,
                            String text,
                            Vec3 anchor,
                            double pixelX,
                            double pixelY,
                            double textScale,
                            double worldScale,
                            int argb,
                            float alpha,
                            boolean shadow) {
        if (text == null || text.isEmpty() || alpha <= 0.001f) return;
        WorldTextRenderer.drawBillboard(renderer, textRenderer, text, anchor,
                new WorldTextRenderer.Options(
                        new RenderColor(MatteHudStyle.scaleAlpha(argb, alpha)),
                        shadow ? new RenderColor(MatteHudStyle.scaleAlpha(0xA0000000, alpha)) : SHADOW_UNUSED,
                        textScale,
                        worldScale,
                        pixelX * worldScale,
                        pixelY * worldScale,
                        false,
                        shadow,
                        false,
                        Renderer3D.DepthMode.NONE),
                basis != null ? basis.right() : null,
                basis != null ? basis.down() : null);
    }

    /** Single-pass text outline with the same coverage algorithm as the UI renderer. */
    public static void outlinedText(Renderer3D renderer, Basis basis, TextRenderer textRenderer,
                                    String text, Vec3 anchor, double pixelX, double pixelY,
                                    double textScale, double worldScale, int argb, float alpha,
                                    float radius, float outlineOpacity) {
        if (text == null || text.isEmpty() || alpha <= 0.001f) return;
        WorldTextRenderer.drawOutlinedBillboard(renderer, textRenderer, text, anchor,
                new WorldTextRenderer.Options(
                        new RenderColor(MatteHudStyle.scaleAlpha(argb, alpha)),
                        SHADOW_UNUSED, textScale, worldScale,
                        pixelX * worldScale, pixelY * worldScale,
                        false, false, false, Renderer3D.DepthMode.NONE),
                basis != null ? basis.right() : null,
                basis != null ? basis.down() : null,
                radius, outlineOpacity);
    }

    public static void texture(Renderer3D renderer,
                               Basis basis,
                               Vec3 anchor,
                               Identifier textureId,
                               double x,
                               double y,
                               double width,
                               double height,
                               float u0,
                               float v0,
                               float u1,
                               float v1,
                               double worldScale,
                               int argb,
                               float alpha) {
        if (renderer == null || basis == null || anchor == null || textureId == null
                || width <= 0.0 || height <= 0.0 || worldScale <= 0.0 || alpha <= 0.001f) {
            return;
        }

        int sourceAlpha = (argb >>> 24) & 0xFF;
        int finalAlpha = Math.max(0, Math.min(255, Math.round(sourceAlpha * alpha)));
        if (finalAlpha <= 0) return;

        MeshBuilder mesh = renderer.batchTextured(
                WorldRenderPipelines.WORLD_TEXTURED,
                textureId,
                Renderer3D.DepthMode.NONE
        );
        if (mesh == null) return;

        Vec3 right = basis.right();
        Vec3 down = basis.down();
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;

        mesh.ensureQuadCapacity();
        int i0 = point(mesh, anchor, right, down, x, y, worldScale).raw2(u0, v0).color(r, g, b, finalAlpha).next();
        int i1 = point(mesh, anchor, right, down, x, y + height, worldScale).raw2(u0, v1).color(r, g, b, finalAlpha).next();
        int i2 = point(mesh, anchor, right, down, x + width, y + height, worldScale).raw2(u1, v1).color(r, g, b, finalAlpha).next();
        int i3 = point(mesh, anchor, right, down, x + width, y, worldScale).raw2(u1, v0).color(r, g, b, finalAlpha).next();
        mesh.quad(i0, i1, i2, i3);
    }

    public static void item(Renderer3D renderer,
                            Basis basis,
                            Vec3 anchor,
                            ItemBatchRenderer.WorldItemSprite sprite,
                            double x,
                            double y,
                            double size,
                            double worldScale,
                            float alpha) {
        if (renderer == null || basis == null || anchor == null || sprite == null
                || sprite.textureView() == null || sprite.sampler() == null
                || size <= 0.0 || worldScale <= 0.0 || alpha <= 0.001f) {
            return;
        }

        MeshBuilder mesh = renderer.batchTextured(
                WorldRenderPipelines.WORLD_TEXTURED_PREMULTIPLIED_ALPHA,
                sprite.textureView(),
                sprite.sampler(),
                Renderer3D.DepthMode.NONE
        );
        if (mesh == null) return;

        Vec3 right = basis.right();
        Vec3 down = basis.down();
        int a = Math.max(0, Math.min(255, Math.round(alpha * 255.0f)));

        mesh.ensureQuadCapacity();
        int i0 = point(mesh, anchor, right, down, x, y, worldScale).raw2(sprite.u0(), sprite.v0()).color(a, a, a, a).next();
        int i1 = point(mesh, anchor, right, down, x, y + size, worldScale).raw2(sprite.u0(), sprite.v1()).color(a, a, a, a).next();
        int i2 = point(mesh, anchor, right, down, x + size, y + size, worldScale).raw2(sprite.u1(), sprite.v1()).color(a, a, a, a).next();
        int i3 = point(mesh, anchor, right, down, x + size, y, worldScale).raw2(sprite.u1(), sprite.v0()).color(a, a, a, a).next();
        mesh.quad(i0, i1, i2, i3);
    }

    private static void emitSdfQuad(Renderer3D renderer,
                                    Basis basis,
                                    Vec3 anchor,
                                    double x,
                                    double y,
                                    double width,
                                    double height,
                                    double radius,
                                    double blur,
                                    double worldScale,
                                    int argb,
                                    float mode,
                                    float secondaryParam) {
        if (renderer == null || basis == null || anchor == null || width <= 0.0 || height <= 0.0
                || worldScale <= 0.0 || ((argb >>> 24) & 0xFF) <= 0) {
            return;
        }
        MeshBuilder mesh = renderer.batch(WorldRenderPipelines.WORLD_BILLBOARD_SDF, Renderer3D.DepthMode.NONE);
        if (mesh == null) return;

        double safeRadius = Math.max(0.0, Math.min(radius, Math.min(width, height) * 0.5));
        double safeBlur = Math.max(0.0, blur);
        double padding = safeBlur * 2.0;
        Vec3 right = basis.right();
        Vec3 down = basis.down();
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        int a = (argb >>> 24) & 0xFF;
        float w = (float) width;
        float h = (float) height;
        float rad = (float) safeRadius;
        float blurF = (float) safeBlur;
        mesh.ensureQuadCapacity();
        int i0 = point(mesh, anchor, right, down, x - padding, y - padding, worldScale)
                .raw2(0.0f, 0.0f).color(r, g, b, a).vec4(w, h, rad, blurF).vec4(mode, secondaryParam, 0.0f, 0.0f).next();
        int i1 = point(mesh, anchor, right, down, x - padding, y + height + padding, worldScale)
                .raw2(0.0f, 1.0f).color(r, g, b, a).vec4(w, h, rad, blurF).vec4(mode, secondaryParam, 0.0f, 0.0f).next();
        int i2 = point(mesh, anchor, right, down, x + width + padding, y + height + padding, worldScale)
                .raw2(1.0f, 1.0f).color(r, g, b, a).vec4(w, h, rad, blurF).vec4(mode, secondaryParam, 0.0f, 0.0f).next();
        int i3 = point(mesh, anchor, right, down, x + width + padding, y - padding, worldScale)
                .raw2(1.0f, 0.0f).color(r, g, b, a).vec4(w, h, rad, blurF).vec4(mode, secondaryParam, 0.0f, 0.0f).next();
        mesh.quad(i0, i1, i2, i3);
    }

    /**
     * Writes anchor + right*(x*worldScale) + down*(y*worldScale) as the next vertex position without
     * building intermediate {@link Vec3}s. The addition order matches {@code anchor.add(..).add(..)}
     * so the emitted floats are bit-identical to the old path.
     */
    private static MeshBuilder point(MeshBuilder mesh, Vec3 anchor, Vec3 right, Vec3 down,
                                     double x, double y, double worldScale) {
        double sx = x * worldScale;
        double sy = y * worldScale;
        return mesh.vec3(
                (anchor.x + right.x * sx) + down.x * sy,
                (anchor.y + right.y * sx) + down.y * sy,
                (anchor.z + right.z * sx) + down.z * sy);
    }

    public record Basis(Vec3 right, Vec3 down) {
    }
}
