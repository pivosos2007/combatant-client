/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.impl;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.postprocess.PostProcessExecutionPolicy;
import combatant.client.render.engine.postprocess.PostProcessManager;
import combatant.client.render.engine.renderer.ui.UiBlurRegion;
import combatant.client.render.engine.rhi.CombatantRhi;
import combatant.client.render.engine.rhi.shader.ComputeDispatchCommand;
import combatant.client.render.engine.rhi.shader.ComputePipelineDescriptor;
import combatant.client.render.engine.rhi.shader.RhiComputePipeline;
import combatant.client.render.engine.rhi.shader.RhiResourceBarrier;
import combatant.client.render.engine.rhi.shader.RhiStorageBuffer;
import combatant.client.render.engine.rhi.shader.RhiStorageImage;
import combatant.client.render.engine.rhi.shader.SampledTextureBinding;
import combatant.client.render.engine.rhi.shader.ShaderResourceKind;
import combatant.client.render.engine.rhi.shader.ShaderResourceLayout;
import combatant.client.render.engine.rhi.shader.ShaderResourceSlot;
import combatant.client.render.engine.rhi.shader.Std430StructLayout;
import combatant.client.render.engine.rhi.shader.StorageAccess;
import combatant.client.render.engine.rhi.shader.StorageBinding;
import combatant.client.render.engine.rhi.shader.StorageBufferDescriptor;
import combatant.client.render.engine.rhi.shader.StorageImageBinding;
import combatant.client.render.engine.rhi.shader.StorageImageDescriptor;
import combatant.client.render.engine.uniform.ShaderUniformBindings;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;

/**
 * Runs the UI blur chain through compute shaders when the backend supports it.
 */
public final class UiComputeBlurBackend implements AutoCloseable {
    private static final int LOCAL_SIZE = 8;
    private static final Identifier SHADER = Identifier.fromNamespaceAndPath("combatant", "ui/blur/ui_blur");
    private static final ShaderUniformBindings.Block PARAMS_BLOCK = ShaderUniformBindings.block("UIBlurComputeParams");
    private static final Std430StructLayout PARAMS_LAYOUT = PARAMS_BLOCK.storageLayout();
    private static final ShaderResourceLayout LAYOUT = new ShaderResourceLayout(List.of(
            new ShaderResourceSlot(0, ShaderResourceKind.SAMPLED_TEXTURE, StorageAccess.READ_ONLY),
            new ShaderResourceSlot(1, ShaderResourceKind.STORAGE_IMAGE, StorageAccess.WRITE_ONLY),
            new ShaderResourceSlot(2, ShaderResourceKind.STORAGE_BUFFER, StorageAccess.READ_ONLY)
    ));

    private final Map<String, RhiStorageImage[]> levels = new HashMap<>();
    private final int[] scaledRegion = new int[4];
    private CombatantRhi owner;
    private RhiComputePipeline pipeline;
    private RhiStorageBuffer downParams;
    private RhiStorageBuffer upParams;
    private final ShaderUniformBindings.Writer downParamsWriter = PARAMS_BLOCK.writer();
    private final ShaderUniformBindings.Writer upParamsWriter = PARAMS_BLOCK.writer();
    private boolean disabledForSession;

    public @Nullable Result tryBlur(CombatantRhi rhi,
                             String domain,
                             GpuTextureView source,
                             GpuSampler sourceSampler,
                             RhiResourceBarrier.Stage producerStage,
                             int screenWidth,
                             int screenHeight,
                             int iterations,
                             float offsetPx,
                             UiBlurRegion region) {
        if (disabledForSession || rhi == null || source == null || sourceSampler == null || region == null) return null;
        if (!PostProcessExecutionPolicy.useCompute(rhi)) return null;
        if (iterations < 1) return null;

        try {
            ensureOwner(rhi);
            GpuSampler linear = PostProcessManager.getSampler();
            if (linear == null) return null;

            GpuTextureView current = source;
            GpuSampler currentSampler = sourceSampler;
            RhiStorageImage lastWritten = null;

            String scratchDomain = domain == null ? "surface" : domain;
            // Level zero is sampled by the graphics consumer and overwritten by the next chain.
            // Its previous reads are independent of the producer of this chain's source image.
            RhiStorageImage[] existingLevels = levels.get(scratchDomain);
            boolean reusesScratch = existingLevels != null && existingLevels.length > 0
                    && existingLevels[0] != null;
            owner.advancedShaders().barrier(chainStartBarrier(producerStage, reusesScratch));

            for (int level = 0; level < iterations; level++) {
                int width = Math.max(1, screenWidth >> (level + 1));
                int height = Math.max(1, screenHeight >> (level + 1));
                RhiStorageImage output = image(scratchDomain, level, width, height);
                region.scaleInto(screenWidth, screenHeight, width, height, scaledRegion);
                dispatch(current, currentSampler, output, offsetPx, false,
                        scaledRegion[0], scaledRegion[1], scaledRegion[2], scaledRegion[3]);
                owner.advancedShaders().barrier(levelReadyBarrier(output));
                current = output.view();
                currentSampler = linear;
                lastWritten = output;
            }

            for (int level = iterations - 2; level >= 0; level--) {
                int width = Math.max(1, screenWidth >> (level + 1));
                int height = Math.max(1, screenHeight >> (level + 1));
                RhiStorageImage output = image(scratchDomain, level, width, height);
                region.scaleInto(screenWidth, screenHeight, width, height, scaledRegion);
                dispatch(current, currentSampler, output, offsetPx, true,
                        scaledRegion[0], scaledRegion[1], scaledRegion[2], scaledRegion[3]);
                owner.advancedShaders().barrier(levelReadyBarrier(output));
                current = output.view();
                currentSampler = linear;
                lastWritten = output;
            }

            if (lastWritten == null) return null;
            owner.advancedShaders().barrier(new RhiResourceBarrier(
                    RhiResourceBarrier.Stage.COMPUTE,
                    RhiResourceBarrier.Access.WRITE,
                    RhiResourceBarrier.Stage.GRAPHICS,
                    RhiResourceBarrier.Access.READ,
                    List.of(),
                    List.of(lastWritten)
            ));
            PostProcessExecutionPolicy.logComputeActive("ui-blur", "UI blur");
            return new Result(current, linear);
        } catch (Throwable t) {
            if (PostProcessExecutionPolicy.isTransientBackendResourceMismatch(t)) {
                PostProcessExecutionPolicy.warnTransientResourceFallback("ui-blur", "UI blur", t);
                return null;
            }
            disabledForSession = true;
            PostProcessExecutionPolicy.warnRuntimeFallback("ui-blur", "UI blur", t);
            closeOwned();
            return null;
        }
    }

    public void resetSessionFailure() {
        disabledForSession = false;
    }

    private void dispatch(GpuTextureView source,
                          GpuSampler sampler,
                          RhiStorageImage output,
                          float offsetPx,
                          boolean upPass,
                          int regionX, int regionY, int regionWidth, int regionHeight) {
        ShaderUniformBindings.Writer writer = upPass ? upParamsWriter : downParamsWriter;
        writer.vec4("params", Math.max(0.0f, offsetPx), upPass ? 1.0f : 0.0f, 1.0f, 0.0f)
                .vec4("region", regionX, regionY, regionWidth, regionHeight);
        RhiStorageBuffer paramsBuffer = params(upPass);
        paramsBuffer.upload(writer.buffer(), 0L);

        owner.advancedShaders().dispatch(new ComputeDispatchCommand(
                upPass ? "Combatant UI blur up" : "Combatant UI blur down",
                pipeline(),
                groups(regionWidth),
                groups(regionHeight),
                1,
                List.of(new StorageBinding(2, paramsBuffer, 0L, writer.byteSize(), StorageAccess.READ_ONLY)),
                List.of(new SampledTextureBinding(0, source, sampler)),
                List.of(new StorageImageBinding(1, output, StorageAccess.WRITE_ONLY))
        ));
    }

    /**
     * Orders source production and any preceding use of the persistent scratch pyramid before
     * the first dispatch. Reuse requires a dependency on preceding graphics reads as well as
     * compute reads and writes, including when the new source was produced by a transfer.
     * The barrier operates on commands submitted through the active backend encoder.
     *
     * @param producerStage source producer, or null for graphics
     * @param reusesScratch whether this domain has an existing pyramid allocation
     * @return the dependency for the first dispatch of the chain
     */
    static RhiResourceBarrier chainStartBarrier(@Nullable RhiResourceBarrier.Stage producerStage,
                                                 boolean reusesScratch) {
        var sourceStage = producerStage != null ? producerStage : RhiResourceBarrier.Stage.GRAPHICS;
        return new RhiResourceBarrier(
                reusesScratch ? RhiResourceBarrier.Stage.ALL : sourceStage,
                reusesScratch ? RhiResourceBarrier.Access.READ_WRITE : RhiResourceBarrier.Access.WRITE,
                RhiResourceBarrier.Stage.COMPUTE,
                reusesScratch ? RhiResourceBarrier.Access.READ_WRITE : RhiResourceBarrier.Access.READ,
                List.of(),
                List.of()
        );
    }

    /**
     * Makes the completed level available to later compute reads and overwrites. The up path
     * writes the same storage images that were populated by the down path.
     *
     * @param image the just-written pyramid level
     * @return an image-scoped compute dependency
     */
    static RhiResourceBarrier levelReadyBarrier(RhiStorageImage image) {
        return new RhiResourceBarrier(
                RhiResourceBarrier.Stage.COMPUTE,
                RhiResourceBarrier.Access.WRITE,
                RhiResourceBarrier.Stage.COMPUTE,
                RhiResourceBarrier.Access.READ_WRITE,
                List.of(),
                List.of(image)
        );
    }

    private RhiStorageImage image(String domain, int level, int width, int height) {
        RhiStorageImage[] domainImages = levels.get(domain);
        if (domainImages == null) {
            domainImages = new RhiStorageImage[8];
            levels.put(domain, domainImages);
        } else if (level >= domainImages.length) {
            int grown = Math.max(level + 1, domainImages.length * 2);
            RhiStorageImage[] resized = new RhiStorageImage[grown];
            System.arraycopy(domainImages, 0, resized, 0, domainImages.length);
            domainImages = resized;
            levels.put(domain, domainImages);
        }
        RhiStorageImage existing = domainImages[level];
        if (existing != null && existing.descriptor().width() == width && existing.descriptor().height() == height) {
            return existing;
        }
        if (existing != null) {
            try { existing.close(); } catch (Throwable ignored) { }
        }
        RhiStorageImage created = owner.advancedShaders().createStorageImage(new StorageImageDescriptor(
                "combatant-ui-blur-" + domain + "-level-" + level,
                width,
                height,
                GpuFormat.RGBA8_UNORM,
                StorageAccess.READ_WRITE,
                true,
                false
        ));
        domainImages[level] = created;
        return created;
    }

    private RhiComputePipeline pipeline() {
        if (pipeline == null) {
            pipeline = owner.advancedShaders().createComputePipeline(new ComputePipelineDescriptor(
                    "combatant-ui-blur-compute", SHADER, LAYOUT));
        }
        return pipeline;
    }

    public void prewarm(CombatantRhi rhi) {
        if (disabledForSession || rhi == null || !PostProcessExecutionPolicy.useCompute(rhi)) return;
        ensureOwner(rhi);
        pipeline();
    }

    private RhiStorageBuffer params(boolean upPass) {
        if (upPass) {
            if (upParams == null) {
                upParams = owner.advancedShaders().createStorageBuffer(new StorageBufferDescriptor(
                        "combatant-ui-blur-up-params", PARAMS_LAYOUT, 1, StorageAccess.READ_ONLY, false));
            }
            return upParams;
        }
        if (downParams == null) {
            downParams = owner.advancedShaders().createStorageBuffer(new StorageBufferDescriptor(
                    "combatant-ui-blur-down-params", PARAMS_LAYOUT, 1, StorageAccess.READ_ONLY, false));
        }
        return downParams;
    }

    private void ensureOwner(CombatantRhi rhi) {
        if (owner == rhi) return;
        closeOwned();
        owner = rhi;
        disabledForSession = false;
    }

    private void closeOwned() {
        for (RhiStorageImage[] domainImages : levels.values()) {
            for (RhiStorageImage image : domainImages) {
                if (image == null) continue;
                try { image.close(); } catch (Throwable ignored) { }
            }
        }
        levels.clear();
        if (pipeline != null) {
            try { pipeline.close(); } catch (Throwable ignored) { }
            pipeline = null;
        }
        if (downParams != null) {
            try { downParams.close(); } catch (Throwable ignored) { }
            downParams = null;
        }
        if (upParams != null) {
            try { upParams.close(); } catch (Throwable ignored) { }
            upParams = null;
        }
    }

    @Override
    public void close() {
        closeOwned();
        owner = null;
        disabledForSession = false;
    }

    public record Result(GpuTextureView view, GpuSampler sampler) { }

    private static int groups(int extent) {
        return Math.max(1, (Math.max(1, extent) + LOCAL_SIZE - 1) / LOCAL_SIZE);
    }
}
