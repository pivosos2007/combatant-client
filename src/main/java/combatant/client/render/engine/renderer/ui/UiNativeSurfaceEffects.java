/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui;

import com.mojang.renderpearl.api.GpuFormat;
import combatant.client.render.engine.core.ViewportContext;
import combatant.client.render.engine.renderer.ui.clip.UiClipSnapshot;
import combatant.client.render.engine.renderer.ui.effect.UiEffectRecords;
import combatant.client.render.engine.renderer.ui.effect.UiSurfaceEffectLowering;
import combatant.client.render.engine.rhi.CombatantRhi;
import combatant.client.render.engine.rhi.resource.ReadOnlyTableArena;
import combatant.client.render.engine.rhi.shader.AdvancedBlendMode;
import combatant.client.render.engine.rhi.shader.MeshPipelineDescriptor;
import combatant.client.render.engine.rhi.shader.NativeUniformBinding;
import combatant.client.render.engine.rhi.shader.ReadOnlyTableBinding;
import combatant.client.render.engine.rhi.shader.ShaderResourceKind;
import combatant.client.render.engine.rhi.shader.ShaderResourceLayout;
import combatant.client.render.engine.rhi.shader.ShaderResourceSlot;
import combatant.client.render.engine.rhi.shader.StorageAccess;
import combatant.client.render.engine.shader.CombatantShaderSources;
import combatant.client.render.engine.shader.CombatantShaderSources.SurfaceOutput;
import combatant.client.render.engine.ui.effect.UiEffectChain;
import combatant.client.util.logging.DebugLog;

import java.util.ArrayList;
import java.util.List;

/** Shared native surface-response contract. Callers explicitly declare their output. */
final class UiNativeSurfaceEffects {
    static final int TABLE_SLOT = 8;
    static final int STATE_SLOT = 9;

    private UiNativeSurfaceEffects() {}

    /** Extends a compatible base descriptor without changing any raster state or clip transport. */
    static MeshPipelineDescriptor specialize(MeshPipelineDescriptor base, SurfaceOutput output, boolean responseStorage) {
        AdvancedBlendMode expectedBlend = output == SurfaceOutput.ALPHA_ADDITIVE_FRAG_COLOR
                ? AdvancedBlendMode.ALPHA_ADDITIVE
                : output != null && output.premultiplied()
                        ? AdvancedBlendMode.PREMULTIPLIED_ALPHA : AdvancedBlendMode.ALPHA;
        if (output == null || base.blendMode() != expectedBlend
                || !base.colorFormats().equals(List.of(GpuFormat.RGBA8_UNORM))
                || base.depthFormat() != null || base.samples() != 1
                || base.resources().slot(TABLE_SLOT) != null || base.resources().slot(STATE_SLOT) != null)
            throw new IllegalArgumentException("Incompatible native surface response: " + base.label());
        var slots = new ArrayList<>(base.resources().slots());
        slots.add(new ShaderResourceSlot(TABLE_SLOT,
                responseStorage ? ShaderResourceKind.STORAGE_BUFFER : ShaderResourceKind.SAMPLED_TEXTURE,
                StorageAccess.READ_ONLY));
        slots.add(new ShaderResourceSlot(STATE_SLOT, ShaderResourceKind.UNIFORM_BUFFER, StorageAccess.READ_ONLY));
        return new MeshPipelineDescriptor(base.label() + " + surface response " + (responseStorage ? "storage" : "sampled"), base.vertexShader(),
                responseStorage ? CombatantShaderSources.nativeStorageSurfaceEffectVariantId(base.fragmentShader(), output)
                        : CombatantShaderSources.surfaceEffectVariantId(base.fragmentShader(), output),
                base.vertexLayout(), new ShaderResourceLayout(slots), base.blendMode(), base.depthMode(),
                base.cullMode(), base.colorFormats(), base.depthFormat(), base.samples());
    }

    /** Four lazy descriptor combinations. No specialization is allocated for an inactive chain. */
    static final class Variants {
        private final MeshPipelineDescriptor storageClip;
        private final MeshPipelineDescriptor sampledClip;
        private final SurfaceOutput output;
        private final MeshPipelineDescriptor[] cache = new MeshPipelineDescriptor[4];

        Variants(MeshPipelineDescriptor storageClip, MeshPipelineDescriptor sampledClip, SurfaceOutput output) {
            this.storageClip = storageClip;
            this.sampledClip = sampledClip;
            this.output = output;
        }

        MeshPipelineDescriptor descriptor(boolean clipStorage, boolean responseStorage) {
            int index = (clipStorage ? 2 : 0) | (responseStorage ? 1 : 0);
            var descriptor = cache[index];
            if (descriptor == null) {
                descriptor = specialize(clipStorage ? storageClip : sampledClip, output, responseStorage);
                cache[index] = descriptor;
            }
            return descriptor;
        }
    }

    record Admission(UiNativeClip.Admission clip, ReadOnlyTableArena.Slice responseTable) {}

    /** The actual response transport selects both candidate clip pipelines. If native storage
     * descriptors are explicitly unavailable, retry the same immutable program as sampled data.
     * Allocation/device/shader errors still propagate through the normal RHI failure contract.
     */
    static Admission admit(CombatantRhi rhi, UiClipSnapshot clip, UiEffectChain chain, Variants variants) {
        if (!UiNativeClip.supportsNativeClip(rhi)) {
            UiNativeClip.warnNativeUnavailable(rhi);
            return null;
        }
        var backend = rhi.advancedShaders();
        boolean storageShader = UiNativeClip.supportsNativeStorage(rhi);
        boolean supportsResponseStorage = storageShader && backend.supportsFragmentStorageTables(TABLE_SLOT, 1);
        if (!storageShader) UiNativeClip.warnStorageUnavailable(rhi, "surface-response");
        else if (!supportsResponseStorage) {
            var caps = rhi.capabilities();
            DebugLog.warnOnce("ui.response.storage-slot." + caps.backendName(),
                    "[UI] surface-response -> sampled table on {}: fragment SSBO binding {} / count 1 not supported",
                    caps.backendName(), TABLE_SLOT);
        }
        var response = UiEffectRecords.upload(rhi, chain, supportsResponseStorage
                ? ReadOnlyTableArena.Preference.AUTO : ReadOnlyTableArena.Preference.SAMPLED_TEXTURE);
        boolean storage = response.transport() == ReadOnlyTableArena.Transport.STORAGE_BUFFER;
        boolean combinedStorage = !storage || backend.supportsFragmentStorageTables(TABLE_SLOT, 2);
        if (!combinedStorage) {
            var caps = rhi.capabilities();
            DebugLog.warnOnce("ui.response.combined-storage." + caps.backendName(),
                    "[UI] clip -> sampled table on {}: two fragment SSBO blocks with highest binding {} not supported; response remains storage",
                    caps.backendName(), TABLE_SLOT);
        }
        var admitted = UiNativeClip.admit(rhi, clip,
                combinedStorage ? variants.descriptor(true, storage) : null, variants.descriptor(false, storage));
        if (admitted == null && storage) {
            DebugLog.warnOnce("ui.response.storage-pipeline." + variants.sampledClip.label(),
                    "[UI] surface-response -> sampled table: native storage response pipelines unavailable for {}; see RHI warning for reason",
                    variants.sampledClip.label());
            response = UiEffectRecords.upload(rhi, chain, ReadOnlyTableArena.Preference.SAMPLED_TEXTURE);
            admitted = UiNativeClip.admit(rhi, clip, variants.descriptor(true, false), variants.descriptor(false, false));
        }
        if (admitted == null) {
            DebugLog.warnOnce("ui.response.ordinary." + variants.sampledClip.label(),
                    "[UI] Surface response uses ordinary analytic fallback: no supported native table pipeline for {}",
                    variants.sampledClip.label());
            return null;
        }
        return new Admission(admitted, response);
    }

    record Bindings(List<NativeUniformBinding> uniforms, List<ReadOnlyTableBinding> tables) {}

    /** Prepares one response range shared by the primary draw and any admitted replay. */
    static Bindings bind(UiEffectChain chain, ViewportContext viewport, ReadOnlyTableArena.Slice responseTable,
                         List<NativeUniformBinding> uniforms, List<ReadOnlyTableBinding> tables) {
        var prepared = UiSurfaceEffectLowering.prepare(chain, viewport, responseTable);
        var extendedUniforms = new ArrayList<>(uniforms);
        extendedUniforms.add(new NativeUniformBinding(STATE_SLOT, prepared.state()));
        var extendedTables = new ArrayList<>(tables);
        extendedTables.add(new ReadOnlyTableBinding(TABLE_SLOT, prepared.table()));
        return new Bindings(List.copyOf(extendedUniforms), List.copyOf(extendedTables));
    }
}
