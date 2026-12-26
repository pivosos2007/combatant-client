/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.postprocess.impl;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.postprocess.PostProcessExecutionPolicy;
import combatant.client.render.engine.rhi.CombatantRhi;
import combatant.client.render.engine.rhi.shader.*;
import java.util.List;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;

/** Returns a borrowed premultiplied linear mask, valid until the next blur of the same profile or release. */
public final class SeparableMaskBlurComputeBackend implements AutoCloseable {
    private static final int LOCAL_SIZE = 8;
    private static final Identifier SHADER = Identifier.fromNamespaceAndPath("combatant", "postprocess/blur/mask_blur");
    private static final Std430StructLayout PARAMS_LAYOUT = Std430StructLayout.builder()
            .member("texelRadius", Std430Type.VEC4)
            .member("direction", Std430Type.VEC4)
            .build();
    private static final ShaderResourceLayout LAYOUT = new ShaderResourceLayout(List.of(
            new ShaderResourceSlot(0, ShaderResourceKind.SAMPLED_TEXTURE, StorageAccess.READ_ONLY),
            new ShaderResourceSlot(2, ShaderResourceKind.STORAGE_IMAGE, StorageAccess.WRITE_ONLY, GpuFormat.RGBA16_FLOAT),
            new ShaderResourceSlot(3, ShaderResourceKind.STORAGE_BUFFER, StorageAccess.READ_ONLY)
    ));

    private static final RhiResourceBarrier PRE_BLUR_BARRIER = new RhiResourceBarrier(
            RhiResourceBarrier.Stage.ALL, RhiResourceBarrier.Access.READ_WRITE,
            RhiResourceBarrier.Stage.COMPUTE, RhiResourceBarrier.Access.READ_WRITE,
            List.of(), List.of());

    private final Std430Writer paramsWriter = new Std430Writer(PARAMS_LAYOUT, 1);
    private final Scratch glow = new Scratch();
    private final Scratch outline = new Scratch();
    private CombatantRhi owner;
    private RhiComputePipeline pipeline;
    private boolean disabledForSession;

    public boolean supported(CombatantRhi rhi) {
        return rhi != null && (owner != rhi || !disabledForSession) && PostProcessExecutionPolicy.useCompute(rhi);
    }

    public @Nullable GpuTextureView blur(CombatantRhi rhi, GpuTextureView source,
                                         GpuSampler sampler, MaskBlurPlan plan) {
        if (!supported(rhi) || source == null || sampler == null) return null;
        try {
            ensureOwner(rhi);
            Scratch scratch = plan.outline() ? outline : glow;
            scratch.ensureImages(owner, plan.width(), plan.height());
            owner.advancedShaders().barrier(PRE_BLUR_BARRIER);

            GpuTextureView current = source;
            for (int i = 0; i < plan.passes().size(); i++) {
                RhiStorageImage destination = scratch.images[i & 1];
                dispatch(current, sampler, destination, scratch.params(owner, i), plan, plan.passes().get(i));
                owner.advancedShaders().barrier(new RhiResourceBarrier(
                        RhiResourceBarrier.Stage.COMPUTE, RhiResourceBarrier.Access.READ_WRITE,
                        i + 1 == plan.passes().size() ? RhiResourceBarrier.Stage.GRAPHICS : RhiResourceBarrier.Stage.COMPUTE,
                        RhiResourceBarrier.Access.READ_WRITE, List.of(), List.of(destination)));
                current = destination.view();
            }
            PostProcessExecutionPolicy.logComputeActive("shader-esp-blur", "Shader ESP blur");
            return current;
        } catch (Throwable t) {
            if (PostProcessExecutionPolicy.isTransientBackendResourceMismatch(t)) {
                PostProcessExecutionPolicy.warnTransientResourceFallback("shader-esp-blur", "Shader ESP blur", t);
                return null;
            }
            disabledForSession = true;
            PostProcessExecutionPolicy.warnRuntimeFallback("shader-esp-blur", "Shader ESP blur", t);
            closeOwned();
            return null;
        }
    }

    private void dispatch(GpuTextureView source, GpuSampler sampler, RhiStorageImage destination,
                          RhiStorageBuffer paramsBuffer, MaskBlurPlan plan, MaskBlurPlan.Pass pass) {
        MaskBlurPlan.Stage stage = pass.stage();
        Std430Writer writer = paramsWriter
                .putVec4(0, "texelRadius", 1.0f / plan.width(), 1.0f / plan.height(), pass.radius(), 0.0f)
                .putVec4(0, "direction", stage.dx(), stage.dy(), stage.shaderId(), 0.0f);
        paramsBuffer.upload(writer.readView(), 0L);
        owner.advancedShaders().dispatch(new ComputeDispatchCommand(
                "Combatant Mask Blur " + stage.name(), pipeline(), groups(plan.width()), groups(plan.height()), 1,
                List.of(new StorageBinding(3, paramsBuffer, 0L, writer.byteSize(), StorageAccess.READ_ONLY)),
                List.of(new SampledTextureBinding(0, source, sampler)),
                List.of(new StorageImageBinding(2, destination, StorageAccess.WRITE_ONLY))));
    }

    private RhiComputePipeline pipeline() {
        if (pipeline == null) {
            pipeline = owner.advancedShaders().createComputePipeline(new ComputePipelineDescriptor(
                    "combatant-mask-blur-compute", SHADER, LAYOUT));
        }
        return pipeline;
    }

    /** Compiles the separable blur program without allocating scratch images. */
    public void prewarm(CombatantRhi rhi) {
        if (rhi == null || !PostProcessExecutionPolicy.useCompute(rhi)) return;
        ensureOwner(rhi);
        pipeline();
    }

    private void ensureOwner(CombatantRhi rhi) {
        if (owner == rhi) return;
        closeOwned();
        owner = rhi;
        disabledForSession = false;
    }

    public void release(CombatantRhi rhi) {
        if (owner == null || rhi == null || owner == rhi) close();
    }

    private void closeOwned() {
        glow.close();
        outline.close();
        if (pipeline != null) {
            try { pipeline.close(); } catch (Throwable ignored) { }
            pipeline = null;
        }
    }

    @Override
    public void close() {
        closeOwned();
        owner = null;
        disabledForSession = false;
    }

    private static int groups(int extent) {
        return 1 + (extent - 1) / LOCAL_SIZE;
    }

    private static final class Scratch {
        private final RhiStorageImage[] images = new RhiStorageImage[2];
        private final RhiStorageBuffer[] parameters = new RhiStorageBuffer[3];
        private int width;
        private int height;

        private void ensureImages(CombatantRhi owner, int w, int h) {
            if (images[0] != null && images[1] != null && width == w && height == h) return;
            closeImages();
            try {
                for (int i = 0; i < images.length; i++) {
                    images[i] = owner.advancedShaders().createStorageImage(new StorageImageDescriptor(
                            "combatant-mask-blur-compute-" + i, w, h, GpuFormat.RGBA16_FLOAT,
                            StorageAccess.READ_WRITE, true, false));
                }
                width = w;
                height = h;
            } catch (Throwable t) {
                closeImages();
                throw t;
            }
        }

        private RhiStorageBuffer params(CombatantRhi owner, int index) {
            if (parameters[index] == null) {
                parameters[index] = owner.advancedShaders().createStorageBuffer(new StorageBufferDescriptor(
                        "combatant-mask-blur-params-" + index, PARAMS_LAYOUT, 1, StorageAccess.READ_ONLY, false));
            }
            return parameters[index];
        }

        private void closeImages() {
            for (int i = 0; i < images.length; i++) {
                if (images[i] != null) {
                    try { images[i].close(); } catch (Throwable ignored) { }
                    images[i] = null;
                }
            }
            width = 0;
            height = 0;
        }

        private void close() {
            closeImages();
            for (int i = 0; i < parameters.length; i++) {
                if (parameters[i] != null) {
                    try { parameters[i].close(); } catch (Throwable ignored) { }
                    parameters[i] = null;
                }
            }
        }
    }
}
