/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.postprocess.impl;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.pipeline.entity.HandEffectPipelines;
import combatant.client.render.engine.pipeline.entity.HandProjectionPipelines;
import combatant.client.render.engine.postprocess.PostProcessManager;
import combatant.client.render.engine.renderer.FullScreenRenderer;
import combatant.client.render.engine.rhi.resource.TransientTargetDescriptor;
import combatant.client.render.engine.uniform.ShaderUniformBindings;
import org.joml.Vector4f;

/** Owns the temporal flame targets. Glass and outline intermediates are frame-local pooled targets. */
public final class HandProjectionRenderer implements AutoCloseable {
    private static final ShaderUniformBindings.Block GLASS_BLOCK = ShaderUniformBindings.block("HandClearGlass");
    private static final ShaderUniformBindings.Block FILTER_BLOCK = ShaderUniformBindings.block("HandProjectionFilter");
    private static final ShaderUniformBindings.Block BOUNDS_BLOCK = ShaderUniformBindings.block("HandProjectionBounds");
    private static final ShaderUniformBindings.Writer BOUNDS = BOUNDS_BLOCK.writer();
    private static final ShaderUniformBindings.Block EFFECT_BLOCK = ShaderUniformBindings.block("HandProjection");
    private static final ShaderUniformBindings.Writer GLASS = GLASS_BLOCK.writer();
    private static final ShaderUniformBindings.Writer FILTER = FILTER_BLOCK.writer();
    private static final ShaderUniformBindings.Writer EFFECT = EFFECT_BLOCK.writer();
    private TextureTarget historyRead;
    private TextureTarget historyWrite;
    private int historyWidth, historyHeight;
    private boolean resetHistory = true;
    private float accumulator;
    private Object historyWorld;
    private boolean historyPreview;
    private long historyFrame = Long.MIN_VALUE;

    public record Palette(int start, int end, float mode, float speed, float span, float angle) {}
    public record Glass(float saturation, float whiteLift, float distortion, float tint, float blurScale) {}
    public record Outline(float radius, float strength, float width, boolean additive) {}
    public record Flame(float strength, float rise, float wobble, float length, float brightness,
                        boolean rarity, boolean itemsOnly, float[] left, float[] right) {}
    public record Hologram(float opacity, float transparency, float scanlines, float scanSpeed, float glitch, float flicker) {}

    public boolean render(GpuTextureView src, GpuTextureView dst, GpuTextureView mask, GpuTextureView scene,
                          Palette palette, Palette glassPalette, Glass glass, Outline outline, Flame flame, Hologram hologram,
                          float time, float delta, Object world, boolean preview) {
        if (src == null || dst == null || mask == null) return false;
        if (flame == null && historyRead != null) close();
        if (outline == null && flame == null && hologram == null && (glass == null || scene == null)) return false;
        GpuTextureView bounds = palette.mode() > 0.5f || glass != null && glassPalette.mode() > 0.5f ? bounds(mask) : mask;
        if (hologram != null) {
            if (scene == null) return false;
            writeEffect(palette, dst, time, 0.0f, hologram.opacity(), hologram.transparency(),
                    hologram.scanlines(), hologram.scanSpeed(), hologram.glitch(), hologram.flicker(), 0.0f, null, null);
            draw("Hand hologram", dst, variant(dst, HandProjectionPipelines.HOLOGRAM, HandProjectionPipelines.HOLOGRAM_HDR))
                    .uniform("HandProjection", EFFECT.upload(16))
                    .sampler("u_Src", src, PostProcessManager.getSampler())
                    .sampler("u_Scene", scene, PostProcessManager.getSampler())
                    .sampler("u_Mask", mask, PostProcessManager.getSampler())
                    .sampler("u_Bounds", bounds, PostProcessManager.getSampler()).end();
            return true;
        }
        boolean glassReady = glass != null && scene != null;
        boolean second = outline != null || flame != null;
        GpuTextureView base = src;
        if (glassReady) {
            GpuTextureView target = second ? temporary("glass-composite", dst.getWidth(0), dst.getHeight(0), dst.texture().getFormat()) : dst;
            renderGlass(src, target, mask, scene, bounds, glassPalette, glass, time);
            base = target;
        }
        if (outline != null) {
            renderOutline(base, dst, mask, bounds, palette, outline, time);
            return true;
        }
        if (flame != null) {
            renderFlame(base, dst, mask, bounds, palette, flame, time, delta, world, preview);
            return true;
        }
        return glassReady;
    }

    private void renderGlass(GpuTextureView src, GpuTextureView dst, GpuTextureView mask, GpuTextureView scene, GpuTextureView bounds,
                             Palette palette, Glass glass, float time) {
        if (glass.blurScale() > 0.001f) scene = kawase(scene, glass.blurScale());
        GLASS.vec4("u_Tint", channel(palette.start(), 16), channel(palette.start(), 8), channel(palette.start(), 0), 1.0f)
                .vec4("u_Optics", glass.saturation(), glass.whiteLift(), glass.distortion(), glass.tint())
                .vec4("u_Frame", time, 0, 0, 0)
                .vec4("u_PaletteEnd", channel(palette.end(), 16), channel(palette.end(), 8), channel(palette.end(), 0), 1.0f)
                .vec4("u_PaletteOptions", palette.mode(), palette.speed(), palette.span(), palette.angle());
        draw("Hand clear glass", dst, variant(dst, HandEffectPipelines.HAND_CLEAR_GLASS, HandEffectPipelines.HAND_CLEAR_GLASS_HDR))
                .uniform("HandClearGlass", GLASS.upload(16))
                .sampler("u_Src", src, PostProcessManager.getSampler())
                .sampler("u_Scene", scene, PostProcessManager.getSampler())
                .sampler("u_Mask", mask, PostProcessManager.getSampler())
                .sampler("u_Bounds", bounds, PostProcessManager.getSampler()).end();
    }

    private GpuTextureView bounds(GpuTextureView mask) {
        int width = 128, height = 144, level = 0;
        GpuTextureView source = mask;
        while (width > 1 || height > 1) {
            int nextWidth = (width + 3) / 4, nextHeight = (height + 3) / 4;
            GpuTextureView target = temporary("hand-bounds-" + level, nextWidth * 2, nextHeight, GpuFormat.RGBA8_UNORM);
            BOUNDS.vec4("u_Layout", width, height, nextWidth, nextHeight).vec4("u_State", level == 0 ? 1 : 0, 0, 0, 0);
            draw("Hand palette bounds", target, HandProjectionPipelines.BOUNDS)
                    .uniform("HandProjectionBounds", BOUNDS.upload(16))
                    .sampler("u_Input", source, PostProcessManager.getSampler()).end();
            source = target;
            width = nextWidth; height = nextHeight; level++;
        }
        return source;
    }

    private GpuTextureView kawase(GpuTextureView scene, float scale) {
        int width = scene.getWidth(0), height = scene.getHeight(0);
        GpuFormat format = scene.texture().getFormat();
        GpuTextureView source = scene;
        for (int level = 1; level <= 3; level++) {
            GpuTextureView target = temporary("glass-down-" + level, width >> level, height >> level, format);
            filter(source, target, 0, 5.2f * scale, false, 0);
            source = target;
        }
        for (int level = 2; level >= 0; level--) {
            GpuTextureView target = temporary("glass-up-" + level, width >> level, height >> level, format);
            filter(source, target, 1, 1.3f * scale, false, 0);
            source = target;
        }
        return source;
    }

    private void renderOutline(GpuTextureView src, GpuTextureView dst, GpuTextureView mask, GpuTextureView bounds,
                               Palette palette, Outline outline, float time) {
        GpuTextureView blurred = mask;
        if (outline.strength() > 0.0f) {
            int w = Math.max(1, mask.getWidth(0) / 2), h = Math.max(1, mask.getHeight(0) / 2);
            GpuTextureView a = temporary("outline-a", w, h, GpuFormat.RGBA8_UNORM);
            GpuTextureView b = temporary("outline-b", w, h, GpuFormat.RGBA8_UNORM);
            float radius = (outline.radius() + 3.0f) * 0.5f;
            float sigma = Math.max(0.75f, radius * 0.5f);
            int support = Math.max(1, (int) Math.ceil(radius * 2.0f));
            filter(mask, a, 3, 0, false, 0);
            filter(a, b, 2, sigma, true, support);
            filter(b, a, 2, sigma, false, support);
            filter(a, b, 2, sigma, true, support);
            filter(b, a, 2, sigma, false, support);
            blurred = a;
        }
        writeEffect(palette, dst, time, 0.0f, outline.strength(), outline.width(), outline.additive() ? 1.0f : 0.0f,
                0, 0, 0, 0, null, null);
        draw("Hand glow outline", dst, variant(dst, HandProjectionPipelines.OUTLINE, HandProjectionPipelines.OUTLINE_HDR))
                .uniform("HandProjection", EFFECT.upload(16))
                .sampler("u_Src", src, PostProcessManager.getSampler())
                .sampler("u_Mask", mask, PostProcessManager.getSampler())
                .sampler("u_Blur", blurred, PostProcessManager.getSampler())
                .sampler("u_Bounds", bounds, PostProcessManager.getSampler()).end();
    }

    private void filter(GpuTextureView src, GpuTextureView dst, int operation, float offset, boolean horizontal, int support) {
        FILTER.vec4("u_Filter", operation, offset, horizontal ? 1.0f : 0.0f, support);
        draw("Hand projection filter", dst, variant(dst, HandProjectionPipelines.FILTER, HandProjectionPipelines.FILTER_HDR))
                .uniform("HandProjectionFilter", FILTER.upload(16))
                .sampler("u_Input", src, PostProcessManager.getSampler()).end();
    }

    private void renderFlame(GpuTextureView src, GpuTextureView dst, GpuTextureView mask, GpuTextureView bounds, Palette palette,
                             Flame flame, float time, float dt, Object world, boolean preview) {
        long frame = CombatantRenderSystem.resources().frameId();
        if (historyWorld != world || historyPreview != preview || (historyFrame != Long.MIN_VALUE && frame > historyFrame + 1)) invalidate();
        historyWorld = world;
        historyPreview = preview;
        ensureHistory(Math.max(1, dst.getWidth(0) / 3), Math.max(1, dst.getHeight(0) / 3));
        boolean newFrame = frame != historyFrame || resetHistory;
        if (resetHistory) {
            var encoder = RenderSystem.getDevice().createCommandEncoder();
            encoder.clearColorTexture(historyRead.getColorTexture(), new Vector4f());
            encoder.clearColorTexture(historyWrite.getColorTexture(), new Vector4f());
            resetHistory = false;
        }
        historyFrame = frame;
        if (newFrame) accumulator += Float.isFinite(dt) ? Math.clamp(dt, 0.0f, 0.1f) : 1.0f / 60.0f;
        if (accumulator >= 1.0f / 120.0f) {
            float step = Math.min(accumulator, 0.05f);
            accumulator = 0.0f;
            flameUniform(palette, dst, flame, time, step);
            draw("Hand flame history", historyWrite.getColorTextureView(), HandProjectionPipelines.FLAME_HISTORY)
                    .uniform("HandProjection", EFFECT.upload(16))
                    .sampler("u_Mask", mask, PostProcessManager.getSampler())
                    .sampler("u_History", historyRead.getColorTextureView(), PostProcessManager.getSampler())
                    .sampler("u_Bounds", bounds, PostProcessManager.getSampler()).end();
            TextureTarget swap = historyRead;
            historyRead = historyWrite;
            historyWrite = swap;
        }
        flameUniform(palette, dst, flame, time, 0);
        draw("Hand flame composite", dst, variant(dst, HandProjectionPipelines.FLAME_COMPOSITE, HandProjectionPipelines.FLAME_COMPOSITE_HDR))
                .uniform("HandProjection", EFFECT.upload(16))
                .sampler("u_Src", src, PostProcessManager.getSampler())
                .sampler("u_Mask", mask, PostProcessManager.getSampler())
                .sampler("u_History", historyRead.getColorTextureView(), PostProcessManager.getSampler()).end();
    }

    private void flameUniform(Palette palette, GpuTextureView dst, Flame flame, float time, float dt) {
        writeEffect(palette, dst, time, dt, flame.strength(), flame.rise(), flame.wobble(), flame.length(),
                flame.brightness(), flame.rarity() ? 1.0f : 0.0f, flame.itemsOnly() ? 1.0f : 0.0f, flame.left(), flame.right());
    }

    private void ensureHistory(int w, int h) {
        if (historyRead == null || historyWrite == null) {
            if (historyRead != null) historyRead.destroyBuffers();
            if (historyWrite != null) historyWrite.destroyBuffers();
            invalidate();
            historyRead = new TextureTarget("combatant-hand-flame-a", w, h, GpuFormat.RGBA8_UNORM, null);
            historyWrite = new TextureTarget("combatant-hand-flame-b", w, h, GpuFormat.RGBA8_UNORM, null);
            historyWidth = w; historyHeight = h;
        } else if (historyWidth != w || historyHeight != h) {
            historyRead.resize(w, h); historyWrite.resize(w, h);
            historyWidth = w; historyHeight = h;
            invalidate();
        }
    }

    public void invalidate() {
        resetHistory = true;
        accumulator = 0.0f;
    }

    @Override
    public void close() {
        if (historyRead != null) historyRead.destroyBuffers();
        if (historyWrite != null) historyWrite.destroyBuffers();
        historyRead = null; historyWrite = null;
        historyFrame = Long.MIN_VALUE;
        historyWorld = null;
        invalidate();
    }

    private static void writeEffect(Palette palette, GpuTextureView dst, float time, float dt,
                                    float x, float y, float z, float w, float ex, float ey, float ez,
                                    float[] left, float[] right) {
        EFFECT.vec4("u_Color", channel(palette.start(), 16), channel(palette.start(), 8), channel(palette.start(), 0), 1)
                .vec4("u_PaletteEnd", channel(palette.end(), 16), channel(palette.end(), 8), channel(palette.end(), 0), 1)
                .vec4("u_PaletteOptions", palette.mode(), palette.speed(), palette.span(), palette.angle())
                .vec4("u_Frame", time, dt, 1.0f / dst.getWidth(0), 1.0f / dst.getHeight(0))
                .vec4("u_Options", x, y, z, w).vec4("u_Extra", ex, ey, ez, 0)
                .vec4("u_Left", left == null ? 0 : left[0], left == null ? 0 : left[1], left == null ? 0 : left[2], left == null ? 0 : left[3])
                .vec4("u_Right", right == null ? 0 : right[0], right == null ? 0 : right[1], right == null ? 0 : right[2], right == null ? 0 : right[3]);
    }

    private static float channel(int argb, int shift) { return ((argb >>> shift) & 255) / 255.0f; }

    private static GpuTextureView temporary(String name, int w, int h, GpuFormat format) {
        return CombatantRenderSystem.resources().frameTransient(new TransientTargetDescriptor("chams-" + name + "-" + w + "x" + h + "-" + format,
                Math.max(1, w), Math.max(1, h), false, format, 1, TransientTargetDescriptor.Lifetime.FRAME, "Chams")).getColorTextureView();
    }

    private static RenderPipeline variant(GpuTextureView dst, RenderPipeline sdr, RenderPipeline hdr) {
        return dst.texture().getFormat() == GpuFormat.RGBA16_FLOAT ? hdr : sdr;
    }

    private static FullScreenRenderer.Draw draw(String label, GpuTextureView dst, RenderPipeline pipeline) {
        return FullScreenRenderer.begin("Combatant " + label).attachment(dst).pipeline(pipeline);
    }
}
