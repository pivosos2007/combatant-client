/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.visibility;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.postprocess.PostProcessExecutionPolicy;
import combatant.client.render.engine.rhi.CombatantRhi;
import combatant.client.render.engine.rhi.shader.AdvancedShaderBackend;
import combatant.client.render.engine.rhi.shader.ComputeDispatchCommand;
import combatant.client.render.engine.rhi.shader.ComputePipelineDescriptor;
import combatant.client.render.engine.rhi.shader.RhiComputePipeline;
import combatant.client.render.engine.rhi.shader.RhiResourceBarrier;
import combatant.client.render.engine.rhi.shader.RhiStorageImage;
import combatant.client.render.engine.rhi.shader.SampledTextureBinding;
import combatant.client.render.engine.rhi.shader.ShaderResourceKind;
import combatant.client.render.engine.rhi.shader.ShaderResourceLayout;
import combatant.client.render.engine.rhi.shader.ShaderResourceSlot;
import combatant.client.render.engine.rhi.shader.StorageAccess;
import combatant.client.render.engine.rhi.shader.StorageImageBinding;
import combatant.client.render.engine.rhi.shader.StorageImageDescriptor;
import combatant.client.util.logging.DebugLog;
import net.minecraft.resources.Identifier;

import java.util.List;

/**
 * Shared per-frame reversed-Z Hi-Z pyramid built on compute-capable backends. One pyramid is
 * generated for the current frame, depth source and extent and reused by every consumer in
 * that frame. There is no CPU readback: if compute or the storage format is unavailable the
 * service returns null and callers keep their existing CPU/fallback visibility path.
 */
public final class SharedHiZ {
    private static final SharedHiZ INSTANCE = new SharedHiZ();
    private static final int LOCAL_SIZE = 8;
    private static final Identifier BASE_SHADER = Identifier.fromNamespaceAndPath("combatant", "visibility/hiz_base");
    private static final Identifier REDUCE_SHADER = Identifier.fromNamespaceAndPath("combatant", "visibility/hiz_reduce");
    private static final ShaderResourceLayout BASE_LAYOUT = new ShaderResourceLayout(List.of(
            new ShaderResourceSlot(0, ShaderResourceKind.SAMPLED_TEXTURE, StorageAccess.READ_ONLY),
            new ShaderResourceSlot(1, ShaderResourceKind.STORAGE_IMAGE, StorageAccess.WRITE_ONLY, GpuFormat.R32_FLOAT)));
    private static final ShaderResourceLayout REDUCE_LAYOUT = new ShaderResourceLayout(List.of(
            new ShaderResourceSlot(0, ShaderResourceKind.STORAGE_IMAGE, StorageAccess.READ_ONLY, GpuFormat.R32_FLOAT),
            new ShaderResourceSlot(1, ShaderResourceKind.STORAGE_IMAGE, StorageAccess.WRITE_ONLY, GpuFormat.R32_FLOAT)));

    private CombatantRhi owner;
    private RhiComputePipeline basePipeline;
    private RhiComputePipeline reducePipeline;
    private RhiStorageImage pyramid;
    private HiZLayout layout;
    private GpuTextureView validSource;
    private long validFrame = Long.MIN_VALUE;
    private int validWidth;
    private int validHeight;
    private boolean disabledForOwner;

    private SharedHiZ() {
    }

    public static SharedHiZ get() {
        return INSTANCE;
    }

    /**
     * Builds or reuses the current frame's pyramid and returns its sampleable mip-chain view.
     * The returned view is borrowed until the next build or backend release.
     */
    public GpuTextureView prepare(CombatantRhi rhi,
                                  GpuTextureView sourceDepth,
                                  int width,
                                  int height,
                                  long frameId,
                                  GpuSampler sampler) {
        if (rhi == null || sourceDepth == null || sampler == null
                || width < 1 || height < 1 || frameId == Long.MIN_VALUE || sourceDepth.isClosed()) {
            return null;
        }
        if (sourceDepth.getWidth(0) != width || sourceDepth.getHeight(0) != height) return null;
        if (owner != rhi) {
            closeOwned();
            owner = rhi;
            disabledForOwner = false;
        }
        if (disabledForOwner || !PostProcessExecutionPolicy.useCompute(rhi)) return null;
        if (validFrame == frameId && validWidth == width && validHeight == height
                && validSource == sourceDepth && pyramid != null) {
            return pyramid.view();
        }
        try {
            ensurePipelines(rhi);
            ensurePyramid(rhi, width, height);
            build(rhi, sourceDepth, sampler);
            validFrame = frameId;
            validWidth = width;
            validHeight = height;
            validSource = sourceDepth;
            return pyramid.view();
        } catch (RuntimeException | LinkageError failure) {
            disabledForOwner = true;
            closeOwned();
            DebugLog.warnOnce("render.visibility.shared-hiz.disabled",
                    "[HiZ] shared depth pyramid unavailable; using fallback visibility: %s",
                    failure.toString());
            return null;
        }
    }

    /** Compiles both pyramid compute programs without allocating a depth image. */
    public void prewarm(CombatantRhi rhi) {
        if (rhi == null) return;
        if (owner != rhi) {
            closeOwned();
            owner = rhi;
            disabledForOwner = false;
        }
        if (disabledForOwner || !PostProcessExecutionPolicy.useCompute(rhi)) return;
        try {
            ensurePipelines(rhi);
        } catch (RuntimeException | LinkageError failure) {
            disabledForOwner = true;
            closeOwned();
            DebugLog.warnOnce("render.visibility.shared-hiz.disabled",
                    "[HiZ] shared depth pyramid unavailable; using fallback visibility: %s",
                    failure.toString());
        }
    }

    /** Releases resources owned by a retiring backend generation without affecting another owner. */
    public void releaseBackendResources(CombatantRhi retiring) {
        if (owner == null || retiring != null && owner != retiring) return;
        closeOwned();
        owner = null;
        disabledForOwner = false;
    }

    /** Drops frame validity so the next prepare rebuilds from the new depth source. */
    public void invalidate() {
        validFrame = Long.MIN_VALUE;
        validSource = null;
    }

    private void ensurePipelines(CombatantRhi rhi) {
        AdvancedShaderBackend advanced = rhi.advancedShaders();
        if (basePipeline == null) {
            basePipeline = advanced.createComputePipeline(new ComputePipelineDescriptor(
                    "Combatant shared Hi-Z base", BASE_SHADER, BASE_LAYOUT));
        }
        if (reducePipeline == null) {
            reducePipeline = advanced.createComputePipeline(new ComputePipelineDescriptor(
                    "Combatant shared Hi-Z reduce", REDUCE_SHADER, REDUCE_LAYOUT));
        }
    }

    private void ensurePyramid(CombatantRhi rhi, int width, int height) {
        if (pyramid != null && layout != null
                && layout.sourceWidth() == width && layout.sourceHeight() == height) {
            return;
        }
        if (pyramid != null) {
            pyramid.close();
            pyramid = null;
        }
        HiZLayout next = new HiZLayout(width, height);
        RhiStorageImage created = rhi.advancedShaders().createStorageImage(new StorageImageDescriptor(
                "combatant-shared-hiz", next.baseWidth(), next.baseHeight(), GpuFormat.R32_FLOAT,
                StorageAccess.READ_WRITE, true, false, next.levels()));
        layout = next;
        pyramid = created;
    }

    private void build(CombatantRhi rhi, GpuTextureView sourceDepth, GpuSampler sampler) {
        AdvancedShaderBackend advanced = rhi.advancedShaders();
        // Order prior depth writes and any previous-frame read of this pyramid before reuse.
        advanced.barrier(new RhiResourceBarrier(RhiResourceBarrier.Stage.ALL,
                RhiResourceBarrier.Access.WRITE, RhiResourceBarrier.Stage.COMPUTE,
                RhiResourceBarrier.Access.READ, List.of(), List.of()));
        advanced.barrier(new RhiResourceBarrier(RhiResourceBarrier.Stage.ALL,
                RhiResourceBarrier.Access.READ_WRITE, RhiResourceBarrier.Stage.COMPUTE,
                RhiResourceBarrier.Access.READ_WRITE, List.of(), List.of(pyramid)));
        advanced.dispatch(new ComputeDispatchCommand("Shared Hi-Z base", basePipeline,
                groups(layout.baseWidth()), groups(layout.baseHeight()), 1,
                List.of(), List.of(new SampledTextureBinding(0, sourceDepth, sampler)),
                List.of(new StorageImageBinding(1, pyramid, StorageAccess.WRITE_ONLY, 0))));
        for (int level = 1; level < layout.levels(); level++) {
            advanced.barrier(new RhiResourceBarrier(RhiResourceBarrier.Stage.COMPUTE,
                    RhiResourceBarrier.Access.STORAGE_WRITE, RhiResourceBarrier.Stage.COMPUTE,
                    RhiResourceBarrier.Access.STORAGE_READ_WRITE, List.of(), List.of(pyramid)));
            advanced.dispatch(new ComputeDispatchCommand("Shared Hi-Z reduce " + level, reducePipeline,
                    groups(layout.width(level)), groups(layout.height(level)), 1,
                    List.of(), List.of(),
                    List.of(new StorageImageBinding(0, pyramid, StorageAccess.READ_ONLY, level - 1),
                            new StorageImageBinding(1, pyramid, StorageAccess.WRITE_ONLY, level))));
        }
        advanced.barrier(new RhiResourceBarrier(RhiResourceBarrier.Stage.COMPUTE,
                RhiResourceBarrier.Access.STORAGE_WRITE, RhiResourceBarrier.Stage.COMPUTE,
                RhiResourceBarrier.Access.READ, List.of(), List.of(pyramid)));
    }

    private static int groups(int extent) {
        return Math.max(1, (Math.max(1, extent) + LOCAL_SIZE - 1) / LOCAL_SIZE);
    }

    private void closeOwned() {
        if (pyramid != null) {
            try {
                pyramid.close();
            } catch (Throwable ignored) {
            }
            pyramid = null;
        }
        if (basePipeline != null) {
            try {
                basePipeline.close();
            } catch (Throwable ignored) {
            }
            basePipeline = null;
        }
        if (reducePipeline != null) {
            try {
                reducePipeline.close();
            } catch (Throwable ignored) {
            }
            reducePipeline = null;
        }
        layout = null;
        validSource = null;
        validFrame = Long.MIN_VALUE;
    }
}
