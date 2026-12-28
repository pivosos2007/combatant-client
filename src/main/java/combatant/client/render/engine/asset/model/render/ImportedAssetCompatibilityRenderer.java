/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.asset.model.render;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.RenderState;
import combatant.client.render.engine.asset.model.ModelRuntimeAsset;
import combatant.client.render.engine.asset.model.data.AlphaMode;
import combatant.client.render.engine.asset.model.gpu.ModelGpuAssetResidency;
import combatant.client.render.engine.asset.model.gpu.ModelGpuPrimitive;
import combatant.client.render.engine.asset.model.gpu.ModelGpuResidencyManager;
import combatant.client.render.engine.asset.model.gpu.ModelGpuTexture;
import combatant.client.render.engine.asset.model.material.ModelMaterialBinding;
import combatant.client.render.engine.asset.model.runtime.ModelPrimitivePlacement;
import combatant.client.render.engine.asset.model.runtime.ModelSceneInstanceAsset;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.core.policy.VanillaWorldFogProvider;
import combatant.client.render.engine.pipeline.entity.RigRenderPipelines;
import combatant.client.render.engine.renderer.MeshRenderer;
import combatant.client.render.engine.rhi.RhiDrawCommand;
import combatant.client.render.engine.rhi.pipeline.RenderPipelineRegistry;
import combatant.client.render.engine.scene.SceneDrawClass;
import combatant.client.render.engine.scene.instance.SceneAssetInstance;
import combatant.client.render.engine.scene.instance.SceneInstanceRegistry;
import combatant.client.render.engine.scene.instance.SceneVisibleBatch;
import combatant.client.render.engine.scene.visibility.SceneViewContext;
import combatant.client.render.engine.scene.visibility.SceneVisibilityMode;
import combatant.client.render.engine.uniform.impl.AssetCompatibilityMaterialUniforms;
import combatant.client.render.engine.uniform.impl.AssetInstanceUniforms;
import combatant.client.util.logging.DebugLog;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Objects;
import net.minecraft.client.renderer.fog.FogRenderer;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;

/**
 * World-entity path for imported static assets.
 *
 * <p>This is not the Photon renderer. It proves geometry/material/texture residency,
 * depth, transforms and visibility. HAND instances use a separate native first-person
 * submission after the world/post pass.</p>
 */
public final class ImportedAssetCompatibilityRenderer {
    private static final SceneVisibleBatch WORLD_VISIBLE_BATCH = new SceneVisibleBatch();
    private static final int MAX_POOLED_BATCHES = 256;
    private static final int MAX_POOLED_MATRICES = 4096;
    private static final ThreadLocal<RenderScratch> RENDER_SCRATCH =
            ThreadLocal.withInitial(RenderScratch::new);
    private static volatile ImportedAssetCompatibilityRenderStats stats = ImportedAssetCompatibilityRenderStats.EMPTY;

    private ImportedAssetCompatibilityRenderer() {}

    /** Submits opaque imported assets in vanilla's solid-entity section of the main world pass. */
    public static void renderWorldEntities(RenderTarget worldTarget) {
        if (worldTarget == null) {
            diagnostic("no-world-target", 0, 0);
            return;
        }

        SceneViewContext view = CombatantRenderSystem.currentSceneView();
        if (view == null) {
            diagnostic("no-scene-view", 0, 0);
            return;
        }
        var color = worldTarget.getColorTextureView();
        var depth = worldTarget.getDepthTextureView();
        if (color == null || depth == null) {
            diagnostic("missing-world-color-or-depth", 0, 0);
            return;
        }

        RenderScratch scratch = RENDER_SCRATCH.get();
        scratch.begin();
        try {
            Vec3 camera = view.cameraPosition();
            SceneInstanceRegistry instances = CombatantRenderSystem.sceneInstances();
            if (instances.compactVisible(view, SceneVisibilityMode.SECTION_AND_FRUSTUM, WORLD_VISIBLE_BATCH)) {
                for (int index = 0; index < WORLD_VISIBLE_BATCH.size(); index++) {
                    submitWorldVisibleInstance(WORLD_VISIBLE_BATCH.get(index), camera, scratch);
                }
            } else {
                // Bounded batch overflow or an unavailable compaction path keeps all draws via
                // the direct traversal fallback; no GPU readback is involved.
                instances.visitVisible(
                        view,
                        SceneVisibilityMode.SECTION_AND_FRUSTUM,
                        (instance, state) -> {
                            submitWorldVisibleInstance(instance, camera, scratch);
                            return true;
                        }
                );
            }

            compileWorldBatches(scratch, color, depth);
            if (!scratch.commands.isEmpty()) CombatantRenderSystem.rhi().drawMeshes(scratch.commands);
            int[] counters = scratch.counters;
            stats = new ImportedAssetCompatibilityRenderStats(view.frameId(),
                    counters[0], counters[1], counters[2], counters[3],
                    scratch.commands.size(), counters[1] - scratch.commands.size());
            diagnostic("draw", counters[0], counters[1]);
        } finally {
            scratch.end();
        }
    }

    private static void submitWorldVisibleInstance(SceneAssetInstance<?> instance,
                                                   Vec3 camera,
                                                   RenderScratch scratch) {
        if (!(instance.asset() instanceof ModelSceneInstanceAsset source)) return;
        // First-person assets have their own hand/item submission and must never leak
        // into the world entity layer.
        if (instance.drawClass() == SceneDrawClass.HAND) return;
        scratch.counters[0]++;
        submitInstance(instance, source, camera, scratch);
    }

    private static void diagnostic(String state, int visible, int submitted) {
        int registered = CombatantRenderSystem.sceneInstances().size();
        DebugLog.renderThreadOnChange(
                "model.compatibility.submit",
                state + "|" + registered + "|" + visible + "|" + submitted,
                "[GltfCompat] state=%s registered=%d visible=%d submitted=%d rendering3D=%s",
                state, registered, visible, submitted,
                combatant.client.render.engine.RenderState.rendering3D
        );
    }

    public static ImportedAssetCompatibilityRenderStats statsSnapshot() {
        return stats;
    }

    /**
     * Draws imported {@link SceneDrawClass#HAND} instances in the live first-person hand phase.
     * HAND transforms are interpreted as hand-local transforms and are multiplied after the
     * current Minecraft hand pose. The normal reversed-Z depth test/write is kept so imported
     * first-person geometry self-occludes correctly while remaining in front of the world.
     */
    public static void renderHand(GpuTextureView color, GpuTextureView depth,
                                  Matrix4fc handPose, Matrix4fc projection) {
        if (color == null || depth == null || handPose == null || projection == null) return;

        RenderScratch scratch = RENDER_SCRATCH.get();
        scratch.begin();
        try {
            GpuBufferSlice fog = VanillaWorldFogProvider.fogUniformSlice(FogRenderer.FogMode.NONE);
            CombatantRenderSystem.sceneInstances().visitDrawClass(SceneDrawClass.HAND, instance -> {
                if (instance.asset() instanceof ModelSceneInstanceAsset source) {
                    submitHandInstance(instance, source, color, depth, fog, scratch);
                }
                return true;
            });
            if (scratch.commands.isEmpty()) return;

            MeshRenderer.copyProjection(scratch.previousProjection);
            boolean previousRendering3D = RenderState.rendering3D;
            var modelView = RenderSystem.getModelViewStack();
            modelView.pushMatrix();
            // renderItemInHand has already multiplied the camera rotation into the global
            // ModelView. Vanilla hands supply its inverse via handPose. Compose both instead
            // of replacing ModelView with handPose, which causes rotation-dependent drift.
            modelView.mul(handPose);
            MeshRenderer.setProjection(scratch.handProjection.set(projection));
            RenderState.rendering3D = true;
            try {
                CombatantRenderSystem.rhi().drawMeshes(scratch.commands);
            } finally {
                RenderState.rendering3D = previousRendering3D;
                MeshRenderer.setProjection(scratch.previousProjection);
                modelView.popMatrix();
            }
        } finally {
            scratch.end();
        }
    }

    private static void submitHandInstance(SceneAssetInstance<?> instance,
                                           ModelSceneInstanceAsset source,
                                           GpuTextureView color,
                                           GpuTextureView depth,
                                           GpuBufferSlice fog,
                                           RenderScratch scratch) {
        ModelGpuAssetResidency residency = scratch.resources.residency(source.asset());
        instance.copyCurrentWorldTransform(scratch.handWorld);

        for (ModelPrimitivePlacement placement : source.layout().primitives()) {
            ModelGpuPrimitive primitive = residency.primitive(placement.meshIndex(), placement.primitiveIndex());
            if (primitive.skinned()) continue;

            ModelMaterialBinding material = source.asset().material(primitive.material());
            placement.copyLocalToAsset(scratch.placement);
            Matrix4f model = scratch.handModel.set(scratch.handWorld).mul(scratch.placement);
            boolean mirrored = instance.mirroredTransform() ^ placement.mirroredWinding();
            boolean cull = !material.doubleSided() && !mirrored;
            RenderPipeline pipeline = cull
                    ? RigRenderPipelines.ASSET_COMPATIBILITY_TRANSLUCENT_CULL
                    : RigRenderPipelines.ASSET_COMPATIBILITY_TRANSLUCENT_DOUBLE_SIDED;

            MaterialState materialState = scratch.resources.material(residency, material);

            RhiDrawCommand.Builder command = RhiDrawCommand.builder(
                            "Combatant imported hand asset " + source.asset().asset().id())
                    .pipeline(pipeline)
                    .pipelineSpec(RenderPipelineRegistry.global().require(pipeline))
                    .colorAttachment(color)
                    .depthAttachment(depth)
                    .mesh(primitive.mesh())
                    .transform(model)
                    .uniform("AssetMaterial", materialState.uniform())
                    .sampler("u_BaseColor", materialState.base().view(), materialState.base().sampler())
                    .sampler("u_MetallicRoughness", materialState.metallic().view(), materialState.metallic().sampler())
                    .sampler("u_Normal", materialState.normal().view(), materialState.normal().sampler())
                    .sampler("u_Occlusion", materialState.occlusion().view(), materialState.occlusion().sampler())
                    .sampler("u_Emissive", materialState.emissive().view(), materialState.emissive().sampler());
            if (fog != null) command.uniform("Fog", fog);
            scratch.commands.add(command.build());
        }
    }

    /**
     * Collect geometry by immutable primitive/material/raster state before encoding draws.
     * Only opaque and alpha-masked primitives reach this path; BLEND is deliberately
     * left out because transparent geometry requires back-to-front ordering.
     */
    private static void submitInstance(SceneAssetInstance<?> instance,
                                       ModelSceneInstanceAsset source,
                                       Vec3 camera,
                                       RenderScratch scratch) {
        ModelGpuAssetResidency residency = scratch.resources.residency(source.asset());
        instance.copyCurrentWorldTransform(scratch.instanceWorld);
        Matrix4f cameraRelative = scratch.cameraRelative.identity()
                .translation((float) -camera.x, (float) -camera.y, (float) -camera.z)
                .mul(scratch.instanceWorld);

        for (ModelPrimitivePlacement placement : source.layout().primitives()) {
            ModelGpuPrimitive primitive = residency.primitive(placement.meshIndex(), placement.primitiveIndex());
            if (primitive.skinned()) {
                scratch.counters[2]++;
                continue;
            }
            ModelMaterialBinding material = source.asset().material(primitive.material());
            if (material.alphaMode() == AlphaMode.BLEND) {
                scratch.counters[3]++;
                continue;
            }

            boolean mirrored = instance.mirroredTransform() ^ placement.mirroredWinding();
            boolean cull = !material.doubleSided() && !mirrored;
            boolean depthTest = instance.drawClass() != SceneDrawClass.WORLD_OVERLAY;
            MaterialState materialState = scratch.resources.material(residency, material);
            placement.copyLocalToAsset(scratch.placement);
            Matrix4f model = scratch.obtainMatrix();
            model.set(cameraRelative).mul(scratch.placement);
            BatchKeyProbe probe = scratch.batchKey;
            probe.set(primitive, materialState, cull, depthTest);
            if (depthTest) {
                Batch batch = scratch.batches.get(probe);
                if (batch == null) {
                    BatchKey key = new BatchKey(primitive, materialState, cull, depthTest);
                    batch = scratch.obtainBatch(key);
                    scratch.batches.put(key, batch);
                }
                batch.models.add(model);
            } else {
                // Overlay passes have no depth test. Preserve their original primitive order;
                // only consecutive compatible overlays can share an instanced draw.
                Batch last = scratch.overlays.isEmpty() ? null : scratch.overlays.getLast();
                if (last == null || !last.key.matches(probe)
                        || last.models.size() >= AssetInstanceUniforms.MAX_INSTANCES) {
                    BatchKey key = new BatchKey(primitive, materialState, cull, depthTest);
                    last = scratch.obtainBatch(key);
                    scratch.overlays.add(last);
                }
                last.models.add(model);
            }
            scratch.counters[1]++;
        }
    }

    /** One indexed draw for up to 64 independent transforms, on both GL and Vulkan. */
    private static void compileWorldBatches(RenderScratch scratch,
                                            GpuTextureView color,
                                            GpuTextureView depth) {
        GpuBufferSlice fog = VanillaWorldFogProvider.fogUniformSlice(FogRenderer.FogMode.WORLD);
        ArrayList<Batch> ordered = scratch.ordered;
        ordered.clear();
        // Depth-tested opaque scene first, then depth-free overlays in submission order.
        ordered.addAll(scratch.batches.values());
        ordered.addAll(scratch.overlays);
        ArrayList<RhiDrawCommand> commands = scratch.commands;
        for (Batch batch : ordered) {
            BatchKey key = batch.key;
            int size = batch.models.size();
            for (int offset = 0; offset < size;) {
                int count = Math.min(AssetInstanceUniforms.MAX_INSTANCES, size - offset);
                boolean instanced = count >= 2;
                RenderPipeline pipeline = RigRenderPipelines.assetOpaquePipeline(
                        key.cull, key.depthTest, instanced);
                RhiDrawCommand.Builder command = RhiDrawCommand.builder(
                                "Combatant imported static PBR batch")
                        .pipeline(pipeline)
                        .pipelineSpec(RenderPipelineRegistry.global().require(pipeline))
                        .colorAttachment(color)
                        .depthAttachment(depth)
                        .mesh(key.primitive.mesh())
                        .instanceCount(count)
                        .uniform("AssetMaterial", key.material.uniform())
                        .sampler("u_BaseColor", key.material.base().view(), key.material.base().sampler())
                        .sampler("u_MetallicRoughness", key.material.metallic().view(), key.material.metallic().sampler())
                        .sampler("u_Normal", key.material.normal().view(), key.material.normal().sampler())
                        .sampler("u_Occlusion", key.material.occlusion().view(), key.material.occlusion().sampler())
                        .sampler("u_Emissive", key.material.emissive().view(), key.material.emissive().sampler());
                if (fog != null) command.uniform("Fog", fog);
                if (instanced) {
                    command.uniform("AssetInstances", AssetInstanceUniforms.write(batch.models, offset, count));
                } else {
                    // A singleton avoids allocating a 4 KiB instance palette.
                    command.transform(batch.models.get(offset));
                }
                commands.add(command.build());
                offset += count;
            }
        }
    }

    private static final class BatchKey {
        private final ModelGpuPrimitive primitive;
        private final MaterialState material;
        private final boolean cull;
        private final boolean depthTest;

        private BatchKey(ModelGpuPrimitive primitive, MaterialState material, boolean cull, boolean depthTest) {
            this.primitive = primitive;
            this.material = material;
            this.cull = cull;
            this.depthTest = depthTest;
        }

        private boolean matches(BatchKey other) {
            return matches(other.primitive, other.material, other.cull, other.depthTest);
        }

        private boolean matches(BatchKeyProbe probe) {
            return matches(probe.primitive, probe.material, probe.cull, probe.depthTest);
        }

        private boolean matches(ModelGpuPrimitive primitive, MaterialState material, boolean cull, boolean depthTest) {
            return Objects.equals(this.primitive, primitive)
                    && Objects.equals(this.material, material)
                    && this.cull == cull && this.depthTest == depthTest;
        }

        @Override
        public boolean equals(Object obj) {
            if (this == obj) return true;
            if (obj instanceof BatchKey other) return matches(other);
            if (obj instanceof BatchKeyProbe probe) return matches(probe);
            return false;
        }

        @Override
        public int hashCode() {
            return batchKeyHash(primitive, material, cull, depthTest);
        }
    }

    private static final class BatchKeyProbe {
        private ModelGpuPrimitive primitive;
        private MaterialState material;
        private boolean cull;
        private boolean depthTest;

        private void set(ModelGpuPrimitive primitive, MaterialState material, boolean cull, boolean depthTest) {
            this.primitive = primitive;
            this.material = material;
            this.cull = cull;
            this.depthTest = depthTest;
        }

        private void clear() {
            primitive = null;
            material = null;
            cull = false;
            depthTest = false;
        }

        @Override
        public boolean equals(Object obj) {
            if (this == obj) return true;
            if (obj instanceof BatchKey other) return other.matches(this);
            if (obj instanceof BatchKeyProbe other) {
                return Objects.equals(primitive, other.primitive)
                        && Objects.equals(material, other.material)
                        && cull == other.cull && depthTest == other.depthTest;
            }
            return false;
        }

        @Override
        public int hashCode() {
            return batchKeyHash(primitive, material, cull, depthTest);
        }
    }

    private static int batchKeyHash(ModelGpuPrimitive primitive, MaterialState material,
                                    boolean cull, boolean depthTest) {
        int result = Objects.hashCode(primitive);
        result = 31 * result + Objects.hashCode(material);
        result = 31 * result + (cull ? 1 : 0);
        result = 31 * result + (depthTest ? 1 : 0);
        return result;
    }

    private static final class Batch {
        private BatchKey key;
        private final ArrayList<Matrix4f> models = new ArrayList<>();
    }

    /**
     * Render-thread scratch reused across world and hand submissions. Containers and pools are
     * bounded and cleared at every render boundary; matrices retained by commands are copied by
     * their builders.
     */
    static final class RenderScratch {
        private final Matrix4f instanceWorld = new Matrix4f();
        private final Matrix4f cameraRelative = new Matrix4f();
        private final Matrix4f placement = new Matrix4f();
        private final Matrix4f handWorld = new Matrix4f();
        private final Matrix4f handModel = new Matrix4f();
        private final Matrix4f handProjection = new Matrix4f();
        private final Matrix4f previousProjection = new Matrix4f();
        private final LinkedHashMap<BatchKey, Batch> batches = new LinkedHashMap<>();
        private final ArrayList<Batch> overlays = new ArrayList<>();
        private final PassResources resources = new PassResources();
        private final int[] counters = new int[4];
        private final ArrayList<RhiDrawCommand> commands = new ArrayList<>();
        private final ArrayList<Batch> ordered = new ArrayList<>();
        private final BatchKeyProbe batchKey = new BatchKeyProbe();
        private final ArrayList<Batch> batchPool = new ArrayList<>();
        private final ArrayList<Matrix4f> matrixPool = new ArrayList<>();

        void begin() {
            end();
        }

        void end() {
            for (Batch batch : batches.values()) recycleBatch(batch);
            for (Batch batch : overlays) recycleBatch(batch);
            batches.clear();
            overlays.clear();
            ordered.clear();
            commands.clear();
            resources.clear();
            batchKey.clear();
            for (int i = 0; i < counters.length; i++) counters[i] = 0;
        }

        Matrix4f obtainMatrix() {
            int last = matrixPool.size() - 1;
            return last >= 0 ? matrixPool.remove(last) : new Matrix4f();
        }

        void releaseMatrix(Matrix4f matrix) {
            if (matrix != null && matrixPool.size() < MAX_POOLED_MATRICES) matrixPool.add(matrix);
        }

        private Batch obtainBatch(BatchKey key) {
            int last = batchPool.size() - 1;
            Batch batch = last >= 0 ? batchPool.remove(last) : new Batch();
            batch.key = key;
            batch.models.clear();
            return batch;
        }

        private void recycleBatch(Batch batch) {
            if (batch == null) return;
            for (int i = 0; i < batch.models.size(); i++) releaseMatrix(batch.models.get(i));
            batch.models.clear();
            batch.key = null;
            if (batchPool.size() < MAX_POOLED_BATCHES) batchPool.add(batch);
        }
    }

    /**
     * Per-physical-pass resource cache: hundreds of scene instances may share an
     * immutable GPU asset and its materials. Upload each material UBO once per pass,
     * and avoid a synchronized residency lookup for every instance. Model transforms
     * are collected into a GPU palette for hardware-instanced opaque draw calls.
     */
    private static final class PassResources {
        private final IdentityHashMap<ModelRuntimeAsset, ModelGpuAssetResidency> residency = new IdentityHashMap<>();
        private final IdentityHashMap<ModelGpuAssetResidency, IdentityHashMap<ModelMaterialBinding, MaterialState>> materials =
                new IdentityHashMap<>();

        ModelGpuAssetResidency residency(ModelRuntimeAsset asset) {
            return residency.computeIfAbsent(asset,
                    key -> ModelGpuResidencyManager.global().acquire(CombatantRenderSystem.rhi(), key));
        }

        MaterialState material(ModelGpuAssetResidency owner, ModelMaterialBinding binding) {
            return materials.computeIfAbsent(owner, ignored -> new IdentityHashMap<>())
                    .computeIfAbsent(binding, material -> new MaterialState(
                            AssetCompatibilityMaterialUniforms.write(material),
                            owner.colorOrWhite(material.baseColorTexture()),
                            owner.dataOrWhite(material.metallicRoughnessTexture()),
                            owner.normalOrFlat(material.normalTexture()),
                            owner.dataOrWhite(material.occlusionTexture()),
                            owner.emissiveOrBlack(material.emissiveTexture())));
        }

        void clear() {
            residency.clear();
            materials.clear();
        }
    }

    private record MaterialState(GpuBufferSlice uniform, ModelGpuTexture base, ModelGpuTexture metallic,
                                 ModelGpuTexture normal, ModelGpuTexture occlusion, ModelGpuTexture emissive) {}

}
