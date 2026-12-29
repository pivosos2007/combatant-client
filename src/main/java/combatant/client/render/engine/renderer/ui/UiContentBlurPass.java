/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.pipeline.ui.UiCompositePipelines;
import combatant.client.render.engine.postprocess.PostProcessManager;
import combatant.client.render.engine.rhi.FullscreenDrawCommand;
import combatant.client.render.engine.rhi.RhiColorReplay;
import combatant.client.render.engine.rhi.resource.TransientTargetDescriptor;
import combatant.client.render.engine.rhi.resource.ReadOnlyTableArena;
import combatant.client.render.engine.renderer.ui.effect.UiCoverageRecords;
import combatant.client.render.engine.ui.effect.UiContentBlur;
import combatant.client.render.engine.uniform.ShaderUniformBindings;

import java.util.List;

/**
 * Synchronous RGBA8 color or linear RGBA16F filtering on the render thread. Scratch surfaces are borrowed
 * from the current frame and cannot alias any live source, destination or other scratch.
 * Wide kernels use the same per-axis resampling as coverage and HDR bloom. Variable radius
 * interpolates independently filtered images, rather than filtering a variable-radius horizontal
 * result vertically (which would mix different kernels at neighboring output pixels).
 */
final class UiContentBlurPass {
    private static final ShaderUniformBindings.Block BLOCK = ShaderUniformBindings.block("UIContentBlur");
    private static final ShaderUniformBindings.Writer WRITER = BLOCK.writer();
    private static final ShaderUniformBindings.Block RESOLVE_BLOCK = ShaderUniformBindings.block("UIContentBlurResolve");
    private static final ShaderUniformBindings.Writer RESOLVE_WRITER = RESOLVE_BLOCK.writer();
    private static final int[] RANGES = new int[4];
    private static final int[] NO_INDICES = new int[0];
    private static final int FILTER = 0, REDUCE = 1, EXPAND = 2, CONSTANT_RESOLVE = 4, CLAMP_EDGES = 8;
    private static final ThreadLocal<AxisPass> MULTISCALE_PASS = ThreadLocal.withInitial(AxisPass::new);

    private UiContentBlurPass() {}

    static final class AxisPass implements UiMultiscaleFilter.Pass {
        GpuSampler sampler;
        boolean vertical;
        boolean clampEdges;

        @Override
        public void draw(UiMultiscaleFilter.Operation operation, GpuTextureView input,
                         GpuTextureView output, float amount) {
            pass(switch (operation) {
                case GAUSSIAN -> FILTER;
                case REDUCE -> REDUCE;
                case EXPAND -> EXPAND;
            }, input, input, output, sampler, vertical, amount, 0f, clampEdges);
        }
    }

    static AxisPass acquireMultiscalePass(GpuSampler sampler, boolean vertical, boolean clampEdges) {
        AxisPass pass = MULTISCALE_PASS.get();
        pass.sampler = sampler;
        pass.vertical = vertical;
        pass.clampEdges = clampEdges;
        return pass;
    }

    static void releaseMultiscalePass(AxisPass pass) {
        pass.sampler = null;
        pass.vertical = false;
        pass.clampEdges = false;
    }

    /** @return number of full-size borrowed slots needed for this operation */
    static int scratchCount(UiContentBlur blur) {
        if (!blur.active()) return 0;
        return blur.constant() ? (blur.strengthConstant() && blur.constantStrength() == 1f ? 2 : 3) : 5;
    }

    /**
     * Describes one full-size slot in the selected color or energy plane. Distinct plane keys
     * permit both results to remain live until the same ordered composition consumes them.
     * @param width framebuffer width in pixels
     * @param height framebuffer height in pixels
     * @param slot scratch role in [0, 4]
     * @param format RGBA8_UNORM for premultiplied color or RGBA16_FLOAT for linear energy
     * @return frame-owned single-sample color-only target descriptor
     * @throws IllegalArgumentException for unsupported format or slot
     */
    static TransientTargetDescriptor descriptor(int width, int height, int slot, GpuFormat format) {
        if (slot < 0 || slot >= 5) throw new IllegalArgumentException("Invalid content blur slot");
        boolean emission = emissionFormat(format);
        return UiTransientTargetDescriptors.contentBlur(width, height, slot, emission);
    }

    /** Returns the plane selector, rejecting storage that has no matching filter pipeline. */
    private static boolean emissionFormat(GpuFormat format) {
        if (format == GpuFormat.RGBA16_FLOAT) return true;
        if (format == GpuFormat.RGBA8_UNORM) return false;
        throw new IllegalArgumentException("Unsupported content blur format: " + format);
    }

    /** The format is explicit: the HDR world scene variant policy does not own UI energy. */
    private static RenderPipeline pipeline(GpuTextureView output, boolean resolve) {
        if (emissionFormat(output.texture().getFormat()))
            return resolve ? UiCompositePipelines.CONTENT_BLUR_EMISSION_RESOLVE : UiCompositePipelines.CONTENT_BLUR_EMISSION;
        return resolve ? UiCompositePipelines.CONTENT_BLUR_RESOLVE : UiCompositePipelines.CONTENT_BLUR;
    }

    /**
     * Returns the source unchanged for an inactive effect, or a borrowed filtered plane for
     * immediate composition. RGBA8 represents display-space premultiplied color; RGBA16F
     * represents independent finite nonnegative linear RGB energy with zero alpha. The same
     * linear filter acts on all four channels; it does not convert or clamp energy to display RGB.
     * The caller must keep all slots live until consumption; no producer callback or nested
     * filter may run between acquisition and consumption.
     * @param source original isolated plane, not scene color
     * @param scratch distinct full-size slots of the same format, admitted by the compositor
     * @param blur immutable authoring parameters
     * @param resolved physical support and logical extent from the same viewport
     * @return borrowed frame-live filtered plane (or the original for inactive blur)
     * @throws IllegalArgumentException for incompatible plane layout or scratch aliasing
     */
    static GpuTextureView render(GpuTextureView source, List<GpuTextureView> scratch,
                                 UiContentBlur blur, UiContentBlur.Resolved resolved) {
        return render(source, scratch, blur, resolved, false);
    }

    /** Same linear solver with clamped scene edges for opaque backdrop sampling. */
    static GpuTextureView render(GpuTextureView source, List<GpuTextureView> scratch,
                                 UiContentBlur blur, UiContentBlur.Resolved resolved, boolean clampEdges) {
        if (!blur.active()) return source;
        if (!UiSceneResources.isLive(source) || source.baseMipLevel() != 0)
            throw new IllegalArgumentException("Content blur requires a live single-sample base-mip plane");
        if (emissionFormat(source.texture().getFormat()) && clampEdges)
            throw new IllegalArgumentException("Clamped scene edges require RGBA8 color");
        if (scratch.size() != scratchCount(blur)) throw new IllegalArgumentException("Wrong content blur scratch count");
        for (int i = 0; i < scratch.size(); i++) {
            var target = scratch.get(i);
            if (!RhiColorReplay.compatible(source, target) || !RhiColorReplay.canSample(target, source)
                    || target.baseMipLevel() != 0)
                throw new IllegalArgumentException("Content blur scratch aliases source or has wrong layout");
            for (int k = 0; k < i; k++) if (!RhiColorReplay.canSample(target, scratch.get(k)))
                throw new IllegalArgumentException("Content blur scratch aliases another slot");
        }
        var sampler = PostProcessManager.getSampler();
        if (sampler == null) throw new IllegalStateException("No UI content blur sampler");
        var work = scratch.get(0);
        var level1 = scratch.get(1);
        if (blur.constant()) {
            filterLevel(source, work, level1, 1f, sampler, resolved, clampEdges);
            if (blur.strengthConstant() && blur.constantStrength() == 1f) return level1;
            var output = scratch.get(2);
            if (blur.strengthConstant()) {
                pass(CONSTANT_RESOLVE, source, level1, output, sampler, false, 0f, blur.constantStrength(), clampEdges);
            } else {
                resolveFields(source, level1, level1, level1, output, sampler, blur, resolved);
            }
            return output;
        }
        var level2 = scratch.get(2);
        var level3 = scratch.get(3);
        var output = scratch.get(4);
        filterLevel(source, work, level1, 0.25f, sampler, resolved, clampEdges);
        filterLevel(source, work, level2, 0.5f, sampler, resolved, clampEdges);
        filterLevel(source, work, level3, 1f, sampler, resolved, clampEdges);
        resolveFields(source, level1, level2, level3, output, sampler, blur, resolved);
        return output;
    }

    private static void filterLevel(GpuTextureView source, GpuTextureView work, GpuTextureView output,
                                    float fraction, GpuSampler sampler, UiContentBlur.Resolved resolved, boolean clampEdges) {
        filterAxis(source, work, resolved.support().radiusX() * fraction, false, sampler, clampEdges);
        filterAxis(work, output, resolved.support().radiusY() * fraction, true, sampler, clampEdges);
    }

    /** Full-size identity on a zero-support axis is a copy into the separate output slot. */
    private static void filterAxis(GpuTextureView input, GpuTextureView output, float radius, boolean vertical,
                                   GpuSampler sampler, boolean clampEdges) {
        AxisPass pass = acquireMultiscalePass(sampler, vertical, clampEdges);
        try {
            UiMultiscaleFilter.render(input, output, radius, vertical, pass);
        } finally {
            releaseMultiscalePass(pass);
        }
    }

    /** Submits one full-target filter or constant-strength resolve. No field table is read. */
    private static void pass(int mode, GpuTextureView input, GpuTextureView level1,
                             GpuTextureView output, GpuSampler sampler, boolean vertical,
                             float amount, float strength, boolean clampEdges) {
        var state = WRITER.vec4("uContentBlurParams", mode | (clampEdges ? CLAMP_EDGES : 0),
                vertical ? 1f : 0f, amount, strength).upload(64);
        var command = FullscreenDrawCommand.builder(clampEdges ? "UI spatial backdrop blur" : "UI content blur")
                .pipeline(pipeline(output, false)).colorAttachment(output)
                .uniform(BLOCK.name(), state).sampler("u_ContentBlurInput", input, sampler)
                .sampler("u_ContentBlurLevel1", level1, sampler).build();
        UiPassExecutor.invalidateCapturedWrite(output);
        CombatantRenderSystem.rhi().drawFullscreen(command);
    }

    /**
     * Resolves the fields in the current target's logical space using the existing sampled
     * coverage-table ABI. The arena owns the immutable ranges through the frame fence.
     * Only varying fields are uploaded; a constant field uses a zero term count and borrows
     * the other table binding solely to satisfy the pipeline layout. Submission is synchronous
     * with respect to CPU recording; no callback or table handle escapes this method.
     */
    private static void resolveFields(GpuTextureView input, GpuTextureView level1, GpuTextureView level2,
                                      GpuTextureView level3, GpuTextureView output, GpuSampler sampler,
                                      UiContentBlur blur, UiContentBlur.Resolved resolved) {
        var rhi = CombatantRenderSystem.rhi();
        var preference = ReadOnlyTableArena.Preference.SAMPLED_TEXTURE;
        var radius = blur.constant() ? null : UiCoverageRecords.uploadCached(rhi, preference, blur.radiusProgram());
        var strength = blur.strengthConstant() ? null : UiCoverageRecords.uploadCached(rhi, preference, blur.strengthProgram());
        if (radius == null && strength == null) throw new IllegalStateException("No varying blur field");
        if (radius != null) radius.requireBackend(rhi.advancedShaders());
        if (strength != null) strength.requireBackend(rhi.advancedShaders());
        RANGES[0] = radius == null ? 0 : radius.firstTexel();
        RANGES[1] = radius == null ? 0 : UiCoverageRecords.count(radius);
        RANGES[2] = strength == null ? 0 : strength.firstTexel();
        RANGES[3] = strength == null ? 0 : UiCoverageRecords.count(strength);
        var radiusBinding = (radius == null ? strength : radius).samplerBinding("u_ContentBlurRadiusTable");
        var strengthBinding = (strength == null ? radius : strength).samplerBinding("u_ContentBlurStrengthTable");
        if (!RhiColorReplay.canSample(output, radiusBinding.view()) || !RhiColorReplay.canSample(output, strengthBinding.view()))
            throw new IllegalArgumentException("Content blur resolve aliases a coverage table");
        var state = RESOLVE_WRITER.ints("uContentBlurRanges", RANGES, NO_INDICES)
                .vec4("uContentBlurResolveParams", blur.radiusCeiling(), blur.strength(),
                        strength == null ? blur.constantStrength() : 0f, 0f)
                .vec4("uContentBlurResolveExtent", resolved.logicalWidth(), resolved.logicalHeight(), 0f, 0f).upload(64);
        var command = FullscreenDrawCommand.builder("UI spatial blur field resolve")
                .pipeline(pipeline(output, true)).colorAttachment(output)
                .uniform(RESOLVE_BLOCK.name(), state).sampler("u_ContentBlurInput", input, sampler)
                .sampler("u_ContentBlurLevel1", level1, sampler).sampler("u_ContentBlurLevel2", level2, sampler)
                .sampler("u_ContentBlurLevel3", level3, sampler)
                .sampler(radiusBinding.name(), radiusBinding.view(), radiusBinding.sampler())
                .sampler(strengthBinding.name(), strengthBinding.view(), strengthBinding.sampler()).build();
        UiPassExecutor.invalidateCapturedWrite(output);
        rhi.drawFullscreen(command);
    }
}
