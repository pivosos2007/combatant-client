/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.core.FrameLifecycle;
import combatant.client.render.engine.renderer.ui.runtime.render.UiAssetTextureAccess;
import combatant.client.render.engine.rhi.CombatantRhi;
import combatant.client.render.engine.rhi.resource.RenderResourceManager;
import combatant.client.render.engine.rhi.shader.SampledTextureBinding;
import combatant.client.render.engine.shader.UiShaderMaterialContract;
import combatant.client.render.engine.ui.material.UiMaterialTextureInput;
import java.util.ArrayList;
import java.util.List;

/** Temporary presentation-frame ownership only; successfully transferred pins follow the
 * existing RHI retirement fence. No GPU handle is retained by a material instance or batch. */
final class UiNativeMaterialTextures implements AutoCloseable {
    private final ArrayList<UiAssetTextureAccess.Lease> pins = new ArrayList<>();
    private final ArrayList<SampledTextureBinding> bindings = new ArrayList<>();
    private final RenderResourceManager resources;
    private final long frame;
    private final UiSubmissionPins ownership = new UiSubmissionPins();

    UiNativeMaterialTextures(CombatantRhi rhi) {
        resources = rhi.resources();
        frame = resources.frameId();
    }

    private boolean currentFrame() {
        return RenderSystem.isOnRenderThread() && CombatantRenderSystem.lifecycle() == FrameLifecycle.RECORDING
                && CombatantRenderSystem.resources() == resources && resources.frameId() == frame;
    }

    boolean acquire(List<UiMaterialTextureInput> inputs, GpuTextureView color, GpuTextureView replay) {
        if (!currentFrame()) return false;
        for (int i = 0; i < inputs.size(); i++) {
            var input = inputs.get(i);
            if (!input.isBound() || input.access().registry() != input.registry()) return false;
            var lease = input.access().acquire(input.request(), input.expected(), resources);
            if (lease == null) return false;
            ownership.retain(resources, lease);
            pins.add(lease);
            if (!valid(input, lease, color, replay)) return false;
            var sampler = switch (input.expected().sampling()) {
                case DEFAULT -> lease.sampler();
                case NEAREST -> RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
                case LINEAR -> RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
            };
            if (sampler == null) return false;
            bindings.add(new SampledTextureBinding(UiShaderMaterialContract.textureBinding(i), lease.view(), sampler));
        }
        // A later acquisition may retire an earlier owner or change its content revision.
        for (int i = 0; i < inputs.size(); i++) {
            var lease = pins.get(i);
            if (!valid(inputs.get(i), lease, color, replay) || lease.view() != bindings.get(i).texture()) return false;
        }
        return currentFrame();
    }

    private boolean valid(UiMaterialTextureInput input, UiAssetTextureAccess.Lease lease,
                          GpuTextureView color, GpuTextureView replay) {
        if (!currentFrame() || input.access().registry() != input.registry() || lease.resources() != resources
                || !input.expected().equals(lease.reference()) || !lease.isCurrent()) return false;
        var view = lease.view();
        return UiNativeClip.singleSample(view) && view.getWidth(0) > 0 && view.getHeight(0) > 0
                && view.texture().getFormat() == GpuFormat.RGBA8_UNORM
                && UiSceneResources.canSample(color, view)
                && (replay == null || UiSceneResources.canSample(replay, view));
    }

    List<SampledTextureBinding> bindings() { return List.copyOf(bindings); }

    void transfer() {
        if (!currentFrame()) throw new IllegalStateException("Material texture frame changed before submission");
        if (!ownership.transferTo(resources))
            throw new IllegalStateException("Material texture pins belong to another resource manager");
    }

    @Override public void close() {
        try { ownership.discard(); }
        finally {
            pins.clear();
            bindings.clear();
        }
    }
}
