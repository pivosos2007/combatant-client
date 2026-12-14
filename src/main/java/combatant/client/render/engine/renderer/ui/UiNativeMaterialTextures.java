/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.core.FrameLifecycle;
import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRegistry;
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
    private UiAssetTextureAccess documentAccess;
    private UiAssetRegistry documentRegistry;

    UiNativeMaterialTextures(CombatantRhi rhi) {
        resources = rhi.resources();
        frame = resources.frameId();
    }

    private boolean currentFrame() {
        return RenderSystem.isOnRenderThread() && CombatantRenderSystem.lifecycle() == FrameLifecycle.RECORDING
                && CombatantRenderSystem.resources() == resources && resources.frameId() == frame;
    }

    /** All named inputs of one material must be bound by the same document access. */
    static boolean sameDocument(List<UiMaterialTextureInput> inputs) {
        if (inputs.isEmpty()) return true;
        var first = inputs.getFirst();
        if (!first.isBound()) return false;
        var access = first.access();
        var registry = first.registry();
        for (var input : inputs) {
            if (!input.isBound() || input.access() != access || input.registry() != registry) return false;
        }
        return access.registry() == registry;
    }

    private boolean currentAuthority() {
        return currentFrame() && (documentAccess == null || documentAccess.registry() == documentRegistry)
                && currentFrame();
    }

    boolean acquire(List<UiMaterialTextureInput> inputs, GpuTextureView color, GpuTextureView replay) {
        if (!currentFrame() || !sameDocument(inputs)) return false;
        if (!inputs.isEmpty()) {
            documentAccess = inputs.getFirst().access();
            documentRegistry = inputs.getFirst().registry();
        }
        // Preflight the complete binding set before invoking any provider acquisition.
        for (int i = 0; i < inputs.size(); i++) {
            if (!currentAuthority()) return false;
            var input = inputs.get(i);
            var lease = documentAccess.acquire(input.request(), input.expected(), resources);
            if (lease == null) return false;
            ownership.retain(resources, lease);
            pins.add(lease);
            if (!valid(input, lease, color, replay)) return false;
            var sampler = UiAssetTextureAccess.colorSampler(lease, input.expected().sampling());
            if (sampler == null) return false;
            bindings.add(new SampledTextureBinding(UiShaderMaterialContract.textureBinding(i), lease.view(), sampler));
        }
        // A later acquisition may retire an earlier owner or change its content revision.
        for (int i = 0; i < inputs.size(); i++) {
            var lease = pins.get(i);
            var binding = bindings.get(i);
            if (!valid(inputs.get(i), lease, color, replay) || lease.view() != binding.texture()
                    || UiAssetTextureAccess.colorSampler(lease, inputs.get(i).expected().sampling()) != binding.sampler()) return false;
        }
        return currentAuthority();
    }

    private boolean valid(UiMaterialTextureInput input, UiAssetTextureAccess.Lease lease,
                          GpuTextureView color, GpuTextureView replay) {
        if (!currentAuthority() || lease.resources() != resources
                || !input.expected().equals(lease.reference()) || !lease.isCurrent()
                || !currentAuthority()) return false;
        var view = lease.view();
        return UiAssetTextureAccess.acceptsColorView(view)
                && UiSceneResources.canSample(color, view)
                && (replay == null || UiSceneResources.canSample(replay, view));
    }

    List<SampledTextureBinding> bindings() { return List.copyOf(bindings); }

    void transfer() {
        if (!currentAuthority()) throw new IllegalStateException("Material texture document or frame changed before submission");
        if (!ownership.transferTo(resources))
            throw new IllegalStateException("Material texture pins belong to another resource manager");
    }

    @Override public void close() {
        try { ownership.discard(); }
        finally {
            pins.clear();
            bindings.clear();
            documentAccess = null;
            documentRegistry = null;
        }
    }
}
