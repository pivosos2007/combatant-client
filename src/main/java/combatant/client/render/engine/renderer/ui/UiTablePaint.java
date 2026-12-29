/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;

import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.api.textures.GpuSampler;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.core.ViewportContext;
import combatant.client.render.engine.renderer.ui.batch.UiBatchDescriptors;
import combatant.client.render.engine.renderer.ui.clip.UiClipRecords;
import combatant.client.render.engine.renderer.ui.clip.UiClipSnapshot;
import combatant.client.render.engine.renderer.ui.draw.impl.UiGradientRecords;
import combatant.client.render.engine.renderer.ui.draw.impl.UiShaderMaterialRecords;
import combatant.client.render.engine.renderer.ui.effect.UiEffectRecords;
import combatant.client.render.engine.shader.CombatantShaderSources.SurfaceOutput;
import combatant.client.render.engine.shader.UiShaderMaterialContract;
import combatant.client.render.engine.ui.material.UiGradient;
import combatant.client.render.engine.ui.material.UiShaderMaterialSpec;
import combatant.client.render.engine.rhi.CombatantRhi;
import combatant.client.render.engine.rhi.RhiGraphicsCommand;
import combatant.client.render.engine.rhi.resource.ReadOnlyTableArena;
import combatant.client.render.engine.rhi.scissor.GlobalScissorState;
import combatant.client.render.engine.rhi.shader.*;
import combatant.client.render.engine.uniform.ShaderUniformBindings;
import combatant.client.render.engine.uniform.impl.UIBatchUniforms;
import combatant.client.render.engine.uniform.impl.UiClipUniforms;
import combatant.client.util.logging.DebugLog;
import combatant.client.util.resources.RenderResourceReadiness;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

/** Shared table-backed paint/material admission and submission, in the actual presentation frame. */
final class UiTablePaint {
    private static final int TABLE_SLOT = 4, RANGE_SLOT = 5;
    private static final int MATERIAL_SLOT = 6, MATERIAL_RANGE_SLOT = 7;
    private static final int PAINT_BIT = 1, MATERIAL_BIT = 2, CLIP_BIT = 4, RESPONSE_BIT = 8;
    private static final int BATCH_SLOT = 0, CLIP_SLOT = 2, CLIP_RANGE_SLOT = 3;
    private static final MeshPipelineDescriptor[][][] VARIANTS = new MeshPipelineDescriptor[3][2][3];
    private static final int NO_RESPONSE = 0, SAMPLED_RESPONSE = 1, STORAGE_RESPONSE = 2;
    private UiTablePaint() {}

    /** Inline paint never initializes table state. The domain is independent of stop-table identity. */
    private static final class TableState {
        static final ShaderUniformBindings.Block GRADIENT_RANGE = ShaderUniformBindings.block("UIGradientTableRange");
        static final ShaderUniformBindings.Writer GRADIENT_WRITER = GRADIENT_RANGE.writer();
        static final int[] VALUES = new int[4], NO_INDICES = new int[0];
        static PipelineUniformBinding bind(ReadOnlyTableArena.Slice table, UiGradient.Parameters domain) {
            table.requireBackend(CombatantRenderSystem.rhi().advancedShaders());
            VALUES[0] = storage(table) ? 0 : table.firstTexel();
            VALUES[1] = table.wordCount();
            VALUES[2] = domain == null ? -1 : domain.kind();
            GRADIENT_WRITER.ints("uGradientTableRange", VALUES, NO_INDICES)
                    .vec4("uGradientDomain", domain == null ? 0f : domain.x(), domain == null ? 0f : domain.y(),
                            domain == null ? 0f : domain.z(), domain == null ? 0f : domain.w());
            return new PipelineUniformBinding(RANGE_SLOT, CombatantRenderSystem.uniforms().write(
                    "Combatant - UI Gradient Table Range", GRADIENT_RANGE.size(), 128, GRADIENT_WRITER));
        }
    }

    private static final class MaterialTableState {
        static final ShaderUniformBindings.Block MATERIAL_RANGE = ShaderUniformBindings.block("UIShaderMaterialRange");
        static final ShaderUniformBindings.Writer MATERIAL_WRITER = MATERIAL_RANGE.writer();
        static final int[] VALUES = new int[4], NO_INDICES = new int[0];
        static PipelineUniformBinding bind(ReadOnlyTableArena.Slice table, boolean combined) {
            table.requireBackend(CombatantRenderSystem.rhi().advancedShaders());
            VALUES[0] = storage(table) ? 0 : table.firstTexel();
            VALUES[1] = table.wordCount();
            MATERIAL_WRITER.ints("uShaderMaterialRange", VALUES, NO_INDICES);
            return new PipelineUniformBinding(combined ? MATERIAL_RANGE_SLOT : RANGE_SLOT, CombatantRenderSystem.uniforms().write(
                    "Combatant - UI Shader Material Range", MATERIAL_RANGE.size(), 128, MATERIAL_WRITER));
        }
    }

    static MeshPipelineDescriptor descriptor(int clipMode, boolean storage) {
        return descriptor(clipMode, storage, NO_RESPONSE);
    }

    static MeshPipelineDescriptor descriptor(int clipMode, boolean storage, int responseMode) {
        int column = storage ? 1 : 0;
        MeshPipelineDescriptor found = VARIANTS[clipMode][column][responseMode];
        if (found != null) return found;
        if (responseMode != NO_RESPONSE) {
            found = UiSurfaceEffects.specialize(descriptor(clipMode, storage), SurfaceOutput.FRAG_COLOR,
                    responseMode == STORAGE_RESPONSE);
            VARIANTS[clipMode][column][responseMode] = found;
            return found;
        }
        found = baseDescriptor(clipMode, storage, null, false, false);
        VARIANTS[clipMode][column][NO_RESPONSE] = found;
        return found;
    }

    static MeshPipelineDescriptor descriptor(int clipMode, boolean storage, int responseMode,
                                               UiShaderMaterialSpec material) {
        return descriptor(clipMode, storage, responseMode, material, false, false);
    }

    static MeshPipelineDescriptor descriptor(int clipMode, boolean storage, int responseMode,
            UiShaderMaterialSpec material, boolean combined, boolean materialStorage) {
        if (material == null) {
            if (combined) throw new IllegalArgumentException("Combined paint requires material");
            return descriptor(clipMode, storage, responseMode);
        }
        var base = baseDescriptor(clipMode, storage, material, combined, materialStorage);
        return responseMode == NO_RESPONSE ? base : UiSurfaceEffects.specialize(base, SurfaceOutput.FRAG_COLOR,
                responseMode == STORAGE_RESPONSE);
    }

    private static MeshPipelineDescriptor baseDescriptor(int clipMode, boolean storage, UiShaderMaterialSpec material,
            boolean combined, boolean materialStorage) {
        var family = UiDrawTransport.Family.PRIMITIVE;
        var base = clipMode == 1 ? family.storage : family.sampled;
        var slots = new ArrayList<ShaderResourceSlot>();
        for (var slot : base.resources().slots()) {
            // No synthetic clip state for an unclipped paint/material program.
            if (clipMode != 0 || slot.binding() == BATCH_SLOT) slots.add(slot);
        }
        slots.add(new ShaderResourceSlot(TABLE_SLOT,
                storage ? ShaderResourceKind.STORAGE_BUFFER : ShaderResourceKind.SAMPLED_TEXTURE, StorageAccess.READ_ONLY));
        slots.add(new ShaderResourceSlot(RANGE_SLOT, ShaderResourceKind.UNIFORM_BUFFER, StorageAccess.READ_ONLY));
        if (combined) {
            slots.add(new ShaderResourceSlot(MATERIAL_SLOT,
                    materialStorage ? ShaderResourceKind.STORAGE_BUFFER : ShaderResourceKind.SAMPLED_TEXTURE, StorageAccess.READ_ONLY));
            slots.add(new ShaderResourceSlot(MATERIAL_RANGE_SLOT, ShaderResourceKind.UNIFORM_BUFFER, StorageAccess.READ_ONLY));
        }
        if (material != null) {
            for (int i = 0; i < material.sampledInputCount(); i++)
                slots.add(new ShaderResourceSlot(UiShaderMaterialContract.textureBinding(i),
                        ShaderResourceKind.SAMPLED_TEXTURE, StorageAccess.READ_ONLY));
        }
        String clip = clipMode == 0 ? "none" : clipMode == 1 ? "storage" : "sampled";
        String variant = clip + "_" + (storage ? "storage" : "sampled");
        var fragment = material == null
                ? Identifier.fromNamespaceAndPath("combatant", "shaders/ui/native/gradient_" + variant + ".frag")
                : material.fragmentVariant(clipMode, combined ? materialStorage : storage, combined ? (storage ? 1 : 0) : -1);
        return new MeshPipelineDescriptor(material == null ? "UI gradient " + variant : "UI shader material " + variant,
                base.vertexShader(), fragment, base.vertexLayout(), new ShaderResourceLayout(slots), base.blendMode(),
                base.depthMode(), base.cullMode(), base.colorFormats(), base.depthFormat());
    }

    static void appendRequired(CombatantRhi rhi, DrawBatch batch, GpuTextureView color, GpuTextureView replay,
                               GlobalScissorState.Snapshot scissor, List<RhiGraphicsCommand> primary,
                               List<RhiGraphicsCommand> replays) {
        appendRequired(rhi, batch, color, replay, scissor, primary, replays, null, null);
    }

    static void appendRequired(CombatantRhi rhi, DrawBatch batch, GpuTextureView color, GpuTextureView replay,
                               GlobalScissorState.Snapshot scissor, List<RhiGraphicsCommand> primary,
                               List<RhiGraphicsCommand> replays, GpuTextureView scene, GpuSampler sceneSampler) {
        UiClipDecision.Probe probe = new UiClipDecision.Probe();
        appendRequired(rhi, batch, color, replay, scissor, primary, replays, scene, sceneSampler,
                UiClipDecision.choose(probe, batch.clipSnapshot, batch.scissorSnapshot,
                        scissor, UiDrawTransport.compatibleViewport()));
    }

    static void appendRequired(CombatantRhi rhi, DrawBatch batch, GpuTextureView color, GpuTextureView replay,
                               GlobalScissorState.Snapshot scissor, List<RhiGraphicsCommand> primary,
                               List<RhiGraphicsCommand> replays, GpuTextureView scene, GpuSampler sceneSampler,
                               UiClipDecision.View decision) {
        if (decision == null) {
            UiClipDecision.Probe probe = new UiClipDecision.Probe();
            decision = UiClipDecision.choose(probe, batch.clipSnapshot, batch.scissorSnapshot,
                    scissor, UiDrawTransport.compatibleViewport());
        }
        if (decision.empty()) return;
        if (batch.shaderMaterial != null && !RenderResourceReadiness.isReady())
            throw unsupported("shader material resources not published");
        if (batch.shaderMaterial != null && !batch.shaderMaterial.texturesBound())
            throw unsupported("unbound material texture request");
        ViewportContext viewport = UiDrawTransport.compatibleViewport();
        UiClipSnapshot effectiveClip = decision.exactAnalytic() ? batch.clipSnapshot : UiClipSnapshot.NONE;
        GlobalScissorState.Snapshot effectiveScissor = decision.scissorOnly() ? decision.scissor() : scissor;
        if (batch.type != UiBatchDescriptors.PRIMITIVE || !batch.hasTablePaint()
                || viewport == null
                || (decision.exactAnalytic() && !UiPassCompiler.matchesScissor(batch.scissorSnapshot, scissor))
                || !UiDrawTransport.compatibleTarget(color, viewport, null)
                || (replay != null && !UiDrawTransport.compatibleTarget(replay, viewport, null))
                || !batch.mesh.isCompatibleWith(UiDrawTransport.Family.PRIMITIVE.base)
                || !UiDrawTransport.supportsDrawTransport(rhi)) {
            throw unsupported("incompatible target, viewport, scissor or native backend");
        }
        SampledTextureBinding sceneBinding = null;
        if (batch.requiresShaderScene()) {
            if (sceneSampler == null || !UiDrawTransport.compatibleTarget(scene, viewport, color)
                    || (replay != null && !UiSceneResources.canSample(replay, scene)))
                throw unsupported("missing or incompatible ordered material scene");
            sceneBinding = new SampledTextureBinding(UiShaderMaterialContract.textureBinding(
                    batch.shaderMaterial.textures().size()), scene, sceneSampler);
        } else if (scene != null || sceneSampler != null) {
            throw unsupported("unexpected scene binding");
        }
        var admitted = admitTables(rhi, batch, effectiveClip);
        if (admitted == null) throw unsupported("no compatible native paint/clip/response pipeline or table capacity");
        var paintTable = admitted.paintTable();
        UIBatchUniforms.update(viewport.framebufferWidth(), viewport.framebufferHeight());
        var uniforms = new ArrayList<PipelineUniformBinding>(4);
        var tables = new ArrayList<ReadOnlyTableBinding>(3);
        uniforms.add(new PipelineUniformBinding(BATCH_SLOT, UIBatchUniforms.get()));
        if (admitted.clip() != null) {
            tables.add(new ReadOnlyTableBinding(CLIP_SLOT, admitted.clip()));
            if (admitted.clip().transport() == ReadOnlyTableArena.Transport.SAMPLED_TEXTURE)
                uniforms.add(UiClipUniforms.writeSampledRange(CLIP_RANGE_SLOT, admitted.clip()));
        }
        tables.add(new ReadOnlyTableBinding(TABLE_SLOT, paintTable));
        uniforms.add(batch.gradientStops != null ? TableState.bind(paintTable, batch.gradientDomain)
                : MaterialTableState.bind(paintTable, false));
        if (admitted.material() != null) {
            tables.add(new ReadOnlyTableBinding(MATERIAL_SLOT, admitted.material()));
            uniforms.add(MaterialTableState.bind(admitted.material(), true));
        }
        List<PipelineUniformBinding> commandUniforms = List.copyOf(uniforms);
        List<ReadOnlyTableBinding> commandTables = List.copyOf(tables);
        if (admitted.response() != null) {
            var bindings = UiSurfaceEffects.bind(batch.effectChain, viewport, admitted.response(),
                    commandUniforms, commandTables);
            commandUniforms = bindings.uniforms();
            commandTables = bindings.tables();
        }
        if (batch.shaderMaterial == null || batch.shaderMaterial.textures().isEmpty()) {
            if (!UiDrawTransport.appendPair(rhi, batch.mesh, color, replay, admitted.pipeline(),
                    sceneBinding == null ? List.of() : List.of(sceneBinding), commandUniforms, commandTables, effectiveScissor, null, " [UI underlay]", primary, replays))
                throw unsupported("target alias or table binding admission failed");
            return;
        }
        final SampledTextureBinding materialScene = sceneBinding;
        final List<PipelineUniformBinding> publishedUniforms = commandUniforms;
        final List<ReadOnlyTableBinding> publishedTables = commandTables;
        appendTexturedMaterial(rhi, batch.shaderMaterial, color, replay, bindings -> {
            var combined = bindings;
            if (materialScene != null) {
                var all = new ArrayList<>(bindings);
                all.add(materialScene);
                combined = List.copyOf(all);
            }
            return UiDrawTransport.appendPair(rhi, batch.mesh, color, replay, admitted.pipeline(), combined,
                    publishedUniforms, publishedTables, effectiveScissor, null, " [UI underlay]", primary, replays);
        });
    }

    @FunctionalInterface
    interface MaterialTexturePublisher {
        boolean publish(List<SampledTextureBinding> bindings);
    }

    static void appendTexturedMaterial(CombatantRhi rhi, UiShaderMaterialSpec material,
                                        GpuTextureView color, GpuTextureView replay,
                                        MaterialTexturePublisher publisher) {
        appendTexturedMaterial(rhi, material, color, replay, null, null, publisher);
    }

    static void appendTexturedMaterial(CombatantRhi rhi, UiShaderMaterialSpec material,
                                       GpuTextureView color, GpuTextureView replay,
                                       @Nullable BooleanSupplier recordingAuthority,
                                       MaterialTexturePublisher publisher) {
        appendTexturedMaterial(rhi, material, color, replay, recordingAuthority, null, publisher);
    }

    /** Shared acquisition/currency/publication sequence; authority and pre-transfer hooks are test seams. */
    static void appendTexturedMaterial(CombatantRhi rhi, UiShaderMaterialSpec material,
                                       GpuTextureView color, GpuTextureView replay,
                                       @Nullable BooleanSupplier recordingAuthority,
                                       @Nullable Runnable afterAcquire,
                                       MaterialTexturePublisher publisher) {
        try (var textures = new UiMaterialTextures(rhi, recordingAuthority)) {
            if (!textures.acquire(material.textures(), color, replay)) {
                // A provider can retire or revise an input between recording and presentation.
                // No GPU command has been published; the acquired prefix is released by close().
                DebugLog.warnOnce("ui.material.texture.presentation-unavailable." + material.shader(),
                        "[UI] Material {} not drawn: texture unavailable, stale or incompatible at presentation",
                        material.shader());
                return;
            }
            if (afterAcquire != null) afterAcquire.run();
            List<SampledTextureBinding> bindings = textures.bindings();
            // Transfer before command publication, including a failure after mesh upload.
            if (!textures.transfer()) {
                DebugLog.warnOnce("ui.material.texture.presentation-revoked." + material.shader(),
                        "[UI] Material {} not drawn: texture authority changed before submission",
                        material.shader());
                return;
            }
            if (!publisher.publish(bindings))
                throw unsupported("target alias or material texture binding admission failed");
        }
    }

    private record Admission(RhiMeshPipeline pipeline, ReadOnlyTableArena.Slice clip,
                             ReadOnlyTableArena.Slice paintTable, ReadOnlyTableArena.Slice material,
                             ReadOnlyTableArena.Slice response) {}

    private static boolean storage(ReadOnlyTableArena.Slice slice) {
        return slice != null && slice.transport() == ReadOnlyTableArena.Transport.STORAGE_BUFFER;
    }

    /** Counts simultaneous fragment blocks, including the independent material table. */
    static boolean supportsStorageCombination(AdvancedShaderBackend backend, boolean paint,
                                              boolean clip, boolean response) {
        return supportsStorageCombination(backend, paint, false, clip, response);
    }

    static boolean supportsStorageCombination(AdvancedShaderBackend backend, boolean paint,
                                              boolean material, boolean clip, boolean response) {
        int count = (paint ? 1 : 0) + (material ? 1 : 0) + (clip ? 1 : 0) + (response ? 1 : 0);
        int highest = response ? UiSurfaceEffects.TABLE_SLOT : material ? MATERIAL_SLOT : paint ? TABLE_SLOT : CLIP_SLOT;
        return count == 0 || backend.supportsFragmentStorageTables(highest, count);
    }

    private static boolean selected(int mask, int bit) { return (mask & bit) != 0; }
    private static ReadOnlyTableArena.Preference preference(int mask, int bit) {
        return selected(mask, bit) ? ReadOnlyTableArena.Preference.AUTO : ReadOnlyTableArena.Preference.SAMPLED_TEXTURE;
    }

    /** Enumerate the finite transport combinations, preferring the greatest number of storage
     * tables. A sampled fallback must fit the actual range, not just the binding count. */
    private static Admission admitTables(CombatantRhi rhi, DrawBatch batch, UiClipSnapshot effectiveClip) {
        var backend = rhi.advancedShaders();
        var limits = backend.readOnlyTableLimits();
        boolean combined = batch.gradientStops != null && batch.shaderMaterial != null;
        boolean clipped = effectiveClip != null && effectiveClip.usesAnalyticPipeline();
        boolean effects = batch.effectChain.active();
        int active = PAINT_BIT | (combined ? MATERIAL_BIT : 0) | (clipped ? CLIP_BIT : 0) | (effects ? RESPONSE_BIT : 0);
        int[] bytes = {
            batch.gradientStops != null ? UiGradientRecords.byteSize(batch.gradientStops) : UiShaderMaterialRecords.byteSize(batch.shaderMaterial),
            combined ? UiShaderMaterialRecords.byteSize(batch.shaderMaterial) : 0,
            clipped ? UiClipRecords.byteSize(effectiveClip.primitives()) : 0,
            effects ? UiEffectRecords.byteSize(batch.effectChain) : 0
        };
        int possible = 0, required = 0;
        boolean nativeStorage = UiDrawTransport.supportsStorageTables(rhi);
        for (int i = 0; i < bytes.length; i++) {
            int bit = 1 << i;
            if (!selected(active, bit)) continue;
            if (nativeStorage && limits.supportsStorage(bytes[i])) possible |= bit;
            if (!UiGradientRecords.fitsSampled(limits, bytes[i])) required |= bit;
        }
        if ((required & ~possible) != 0) return null;
        // Arena uploads are immutable and interned for the presentation frame. No GPU range is
        // retained by the batch. Unsupported descriptors may fall back; shader/device errors propagate.
        for (int count = Integer.bitCount(possible); count >= 0; count--) {
            for (int mask = possible; ; mask = (mask - 1) & possible) {
                if (Integer.bitCount(mask) == count && (mask & required) == required
                        && supportsStorageCombination(backend, selected(mask, PAINT_BIT), selected(mask, MATERIAL_BIT),
                                selected(mask, CLIP_BIT), selected(mask, RESPONSE_BIT))) {
                    var pipeline = pipeline(rhi, batch, combined, clipped, effects, mask);
                    if (pipeline != null) {
                        var paint = batch.gradientStops != null
                                ? UiGradientRecords.upload(rhi, batch.gradientStops, preference(mask, PAINT_BIT))
                                : UiShaderMaterialRecords.upload(rhi, batch.shaderMaterial, preference(mask, PAINT_BIT));
                        var material = combined ? UiShaderMaterialRecords.upload(rhi, batch.shaderMaterial, preference(mask, MATERIAL_BIT)) : null;
                        var clip = clipped ? UiClipRecords.uploadCached(rhi, preference(mask, CLIP_BIT), effectiveClip) : null;
                        var response = effects ? UiEffectRecords.upload(rhi, batch.effectChain, preference(mask, RESPONSE_BIT)) : null;
                        int actual = (storage(paint) ? PAINT_BIT : 0) | (storage(material) ? MATERIAL_BIT : 0)
                                | (storage(clip) ? CLIP_BIT : 0) | (storage(response) ? RESPONSE_BIT : 0);
                        if ((actual & ~mask) != 0)
                            throw new IllegalStateException("Table arena returned an unrequested storage transport");
                        if (actual != mask) {
                            // AUTO may return a sampled texture. Select by the actual descriptor,
                            // never bind a sampled slice to a storage slot.
                            if ((actual & required) != required) pipeline = null;
                            else pipeline = pipeline(rhi, batch, combined, clipped, effects, actual);
                        }
                        if (pipeline != null) {
                            if (actual != active) {
                                warnSelectedFallback(rhi, batch.gradientStops != null ? "gradient" : "shader-material",
                                        PAINT_BIT, active, possible, mask, actual, nativeStorage);
                                warnSelectedFallback(rhi, "shader-material", MATERIAL_BIT, active, possible, mask, actual, nativeStorage);
                                warnSelectedFallback(rhi, "clip", CLIP_BIT, active, possible, mask, actual, nativeStorage);
                                warnSelectedFallback(rhi, "surface-response", RESPONSE_BIT, active, possible, mask, actual, nativeStorage);
                            }
                            return new Admission(pipeline, clip, paint, material, response);
                        }
                    }
                }
                if (mask == 0) break;
            }
        }
        return null;
    }

    /** Enumerates the same descriptors used by draw admission without allocating tables,
     * acquiring textures or reading a viewport. Actual clip/gradient/response range sizes
     * remain draw-time inputs. The material parameter table has a fixed size per definition. */
    static List<MeshPipelineDescriptor> materialDescriptors(AdvancedShaderBackend backend,
            boolean nativeStorage, UiShaderMaterialSpec material) {
        var result = new ArrayList<MeshPipelineDescriptor>();
        var limits = backend.readOnlyTableLimits();
        int bytes = UiShaderMaterialRecords.byteSize(material);
        for (boolean combined : new boolean[]{false, true}) {
            for (int clip = 0; clip < 3; clip++) for (int response = 0; response < 3; response++) {
                for (boolean paint : new boolean[]{false, true}) {
                    for (int materialMode = 0; materialMode < (combined ? 2 : 1); materialMode++) {
                        boolean materialStorage = materialMode != 0;
                        boolean parameterStorage = combined ? materialStorage : paint;
                        if (parameterStorage ? !limits.supportsStorage(bytes)
                                : !UiGradientRecords.fitsSampled(limits, bytes)) continue;
                        boolean clipStorage = clip == 1, responseStorage = response == STORAGE_RESPONSE;
                        if (!nativeStorage && (paint || materialStorage || clipStorage || responseStorage)) continue;
                        if (!supportsStorageCombination(backend, paint, materialStorage, clipStorage, responseStorage)) continue;
                        var candidate = descriptor(clip, paint, response, material, combined, materialStorage);
                        if (supportsSampledCombination(backend, candidate.resources())) result.add(candidate);
                    }
                }
            }
        }
        return List.copyOf(result);
    }

    /** Enumerates every ordinary gradient/primitive table-paint descriptor without a material contract. */
    static List<MeshPipelineDescriptor> gradientDescriptors(AdvancedShaderBackend backend, boolean nativeStorage) {
        var result = new java.util.LinkedHashSet<MeshPipelineDescriptor>();
        for (int clip = 0; clip < 3; clip++) for (int response = 0; response < 3; response++) {
            for (boolean paintStorage : new boolean[]{false, true}) {
                boolean clipStorage = clip == 1, responseStorage = response == STORAGE_RESPONSE;
                if (!nativeStorage && (paintStorage || clipStorage || responseStorage)) continue;
                if (!supportsStorageCombination(backend, paintStorage, false, clipStorage, responseStorage)) continue;
                var candidate = descriptor(clip, paintStorage, response);
                if (supportsSampledCombination(backend, candidate.resources())) result.add(candidate);
            }
        }
        return List.copyOf(result);
    }

    private static RhiMeshPipeline pipeline(CombatantRhi rhi, DrawBatch batch, boolean combined,
                                            boolean clipped, boolean effects, int mask) {
        int clipMode = !clipped ? 0 : selected(mask, CLIP_BIT) ? 1 : 2;
        int responseMode = !effects ? NO_RESPONSE : selected(mask, RESPONSE_BIT) ? STORAGE_RESPONSE : SAMPLED_RESPONSE;
        var descriptor = descriptor(clipMode, selected(mask, PAINT_BIT), responseMode, batch.shaderMaterial,
                combined, selected(mask, MATERIAL_BIT));
        if (batch.shaderMaterial != null && batch.shaderMaterial.sampledInputCount() != 0) {
            if (!supportsSampledCombination(rhi.advancedShaders(), descriptor.resources())) return null;
        }
        var pipeline = rhi.resources().nativeMeshPipelines().acquire(rhi.advancedShaders(), descriptor);
        if (pipeline != null) CombatantRenderSystem.ui().frameCost().recordTransportDescriptor(descriptor);
        return pipeline;
    }

    static boolean supportsSampledCombination(AdvancedShaderBackend backend, ShaderResourceLayout layout) {
        int count = 0, highest = -1;
        for (var slot : layout.slots()) {
            if (slot.kind() != ShaderResourceKind.SAMPLED_TEXTURE) continue;
            count++;
            highest = Math.max(highest, slot.binding());
        }
        return count == 0 || backend.supportsFragmentSampledTextures(highest, count);
    }

    private static void warnSelectedFallback(CombatantRhi rhi, String table, int bit, int active,
                                             int possible, int requested, int actual, boolean nativeStorage) {
        if (!selected(active, bit) || selected(actual, bit)) return;
        String reason = !nativeStorage ? "storage feature unavailable"
                : !selected(possible, bit) ? "storage range exceeds device limit"
                : selected(requested, bit) ? "arena selected sampled transport"
                : "combined storage slot/block limit or native pipeline unavailable";
        warnFallback(rhi, table, reason);
    }

    private static void warnFallback(CombatantRhi rhi, String table, String reason) {
        String backend = rhi.capabilities().backendName();
        DebugLog.warnOnce("ui.table-paint." + table + "." + reason + "." + backend,
                "[UI] Table paint {} -> sampled table on {}: {}", table, backend, reason);
    }
    private static IllegalArgumentException unsupported(String reason) {
        DebugLog.warnOnce("ui.table-paint.reject." + reason, "[UI] Table paint rejected: {}", reason);
        return new IllegalArgumentException("Table paint rejected: " + reason);
    }
}
