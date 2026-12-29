/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.RenderState;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.core.ViewportContext;
import combatant.client.render.engine.pipeline.ui.UiBlurPipelines;
import combatant.client.render.engine.pipeline.ui.UiEffectPipelines;
import combatant.client.render.engine.pipeline.ui.UiGeometryPipelines;
import combatant.client.render.engine.pipeline.ui.UiGlassPipelines;
import combatant.client.render.engine.pipeline.ui.UiMaterialPipelines;
import combatant.client.render.engine.pipeline.ui.UiTexturePipelines;
import combatant.client.render.engine.pipeline.ui.UiTextPipelines;
import combatant.client.render.engine.renderer.MeshRenderer;
import combatant.client.render.engine.renderer.ui.batch.UiBatchDescriptors;
import combatant.client.render.engine.renderer.ui.clip.UiClipRecords;
import combatant.client.render.engine.renderer.ui.clip.UiClipSnapshot;
import combatant.client.render.engine.renderer.ui.clip.UiScissorSnapshot;
import combatant.client.render.engine.rhi.CombatantRhi;
import combatant.client.render.engine.rhi.GpuMeshHandle;
import combatant.client.render.engine.rhi.RhiCapabilities;
import combatant.client.render.engine.rhi.RhiGraphicsCommand;
import combatant.client.render.engine.rhi.RhiColorReplay;
import combatant.client.render.engine.rhi.pipeline.VertexLayoutSpec;
import combatant.client.render.engine.rhi.resource.ReadOnlyTableArena;
import combatant.client.render.engine.rhi.scissor.GlobalScissorState;
import combatant.client.render.engine.rhi.scissor.DrawScissor;
import combatant.client.render.engine.rhi.shader.AdvancedBlendMode;
import combatant.client.render.engine.rhi.shader.AdvancedCullMode;
import combatant.client.render.engine.rhi.shader.AdvancedDepthMode;
import combatant.client.render.engine.rhi.shader.AdvancedShaderBackend;
import combatant.client.render.engine.rhi.shader.MeshPipelineDescriptor;
import combatant.client.render.engine.rhi.shader.PipelineUniformBinding;
import combatant.client.render.engine.rhi.shader.PatchDrawCommand;
import combatant.client.render.engine.rhi.shader.ReadOnlyTableBinding;
import combatant.client.render.engine.rhi.shader.RhiMeshPipeline;
import combatant.client.render.engine.rhi.shader.SampledTextureBinding;
import combatant.client.render.engine.rhi.shader.ShaderResourceKind;
import combatant.client.render.engine.rhi.shader.ShaderResourceLayout;
import combatant.client.render.engine.rhi.shader.ShaderResourceSlot;
import combatant.client.render.engine.rhi.shader.StorageAccess;
import combatant.client.render.engine.shader.CombatantShaderSources.SurfaceOutput;
import combatant.client.render.engine.text.GlyphFont;
import combatant.client.render.engine.text.TextRenderSystem;
import combatant.client.render.engine.ui.effect.UiEffectChain;
import combatant.client.render.engine.ui.geometry.UiCornerKind;
import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.geometry.impl.UiBoxShape;
import combatant.client.render.engine.ui.material.UiSurfaceMaterialSpec.Mode;
import combatant.client.render.engine.uniform.MeshBuilder;
import combatant.client.render.engine.uniform.impl.MsdfTextUniforms;
import combatant.client.render.engine.uniform.impl.UIBatchUniforms;
import combatant.client.render.engine.uniform.impl.UiClipUniforms;
import combatant.client.render.engine.uniform.impl.UiGlassFrameUniforms;
import combatant.client.render.engine.vertex.CombatantVertexFormats;
import combatant.client.util.logging.DebugLog;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Runtime table lowering for admitted full-viewport UI draw families.
 * Resolves both targets before recording; unsupported contracts return to the existing
 * pipeline before uploading a mesh. GPU failures after submission begins are propagated.
 */
final class UiDrawTransport {
    private static final int BATCH_SLOT = 0;
    private static final int IMAGE_SLOT = 1;
    private static final int TABLE_SLOT = 2;
    private static final int RANGE_SLOT = 3;
    private static final int FAMILY_UNIFORM_SLOT = 4;
    private static final int MATERIAL_MICRO_SLOT = 5;
    private static final int MATERIAL_COLOR_SLOT = 6;
    private static final int SCENE_LIGHT_SLOT = 7;
    private static final int CLIMATE_FIELD_SLOT = 5;
    private static final int CLIMATE_BACKDROP_SLOT = 6;

    private static final int GLASS_BLEND_SLOT = 4;
    private static final int GLASS_BLUR_SLOT = 5;
    private static final int GLASS_STACK_TEXTURE_SLOT = 6;
    private static final int GLASS_FRAME_SLOT = 7;
    private static final int GLASS_STACK_SLOT = 8;
    private static final int GLASS_UNDERLAY_SLOT = 9;
    private static final int GLASS_BACKDROP_SLOT = 10;

    private enum ExtraUniform { NONE, MSDF, GLASS_FRAME }
    private enum TextureInputs { NONE, IMAGE, MATERIAL_PAIR, SCENE, SCENE_MATERIAL_PAIR, CLIMATE_PAIR, GLASS, GLASS_UNDERLAY }

    enum Family {
        TEXTURED("textured", "textured", UiTexturePipelines.UI_TEXTURED,
                VertexLayoutSpec.of("ui-native-clip-textured", CombatantVertexFormats.POS2_TEXTURE_COLOR,
                        PrimitiveTopology.TRIANGLES), AdvancedCullMode.NONE, TextureInputs.IMAGE, ExtraUniform.NONE),
        PREMULTIPLIED_TEXTURE("premultiplied_texture", "textured", UiTexturePipelines.UI_TEXTURED_PREMULTIPLIED_ALPHA,
                VertexLayoutSpec.of("ui-native-clip-textured", CombatantVertexFormats.POS2_TEXTURE_COLOR,
                        PrimitiveTopology.TRIANGLES), AdvancedCullMode.NONE, TextureInputs.IMAGE, ExtraUniform.NONE,
                AdvancedBlendMode.PREMULTIPLIED_ALPHA),
        ROUNDED("rounded", "blur", UiGeometryPipelines.UI_ROUNDED_BATCH,
                VertexLayoutSpec.of("ui-native-clip-rounded", CombatantVertexFormats.POS2_LOCAL_COLOR_RECT_PARAMS,
                        PrimitiveTopology.TRIANGLES), AdvancedCullMode.NONE, TextureInputs.NONE, ExtraUniform.NONE),
        ROUNDED_GLOW("rounded_glow", "blur", UiEffectPipelines.UI_ROUNDED_GLOW_BATCH,
                VertexLayoutSpec.of("ui-native-clip-rounded", CombatantVertexFormats.POS2_LOCAL_COLOR_RECT_PARAMS,
                        PrimitiveTopology.TRIANGLES), AdvancedCullMode.NONE, TextureInputs.NONE, ExtraUniform.NONE,
                AdvancedBlendMode.ALPHA_ADDITIVE),
        COLORED("colored", "colored", UiGeometryPipelines.UI_COLORED,
                VertexLayoutSpec.of("ui-native-clip-colored", CombatantVertexFormats.POS2_COLOR,
                        PrimitiveTopology.TRIANGLES), AdvancedCullMode.NONE, TextureInputs.NONE, ExtraUniform.NONE),
        TEXTURED_SHAPE("textured_shape", "textured_shape", UiTexturePipelines.UI_TEXTURED_SHAPE_BATCH,
                VertexLayoutSpec.of("ui-native-clip-textured-shape", CombatantVertexFormats.POS2_TEXTURE_LOCAL_COLOR_RECT_PARAMS,
                        PrimitiveTopology.TRIANGLES), AdvancedCullMode.NONE, TextureInputs.IMAGE, ExtraUniform.NONE),
        BLUR("blur", "blur", UiBlurPipelines.UI_BLUR_BATCH,
                VertexLayoutSpec.of("ui-native-clip-blur", CombatantVertexFormats.POS2_LOCAL_COLOR_RECT_PARAMS,
                        PrimitiveTopology.TRIANGLES), AdvancedCullMode.NONE, TextureInputs.IMAGE, ExtraUniform.NONE),
        BLUR_CORNERS("blur_corners", "blur_corners", UiBlurPipelines.UI_BLUR_BATCH_CORNERS,
                VertexLayoutSpec.of("ui-native-clip-blur-corners", CombatantVertexFormats.POS2_LOCAL_COLOR_RECT_PARAMS2,
                        PrimitiveTopology.TRIANGLES), AdvancedCullMode.NONE, TextureInputs.IMAGE, ExtraUniform.NONE),
        GLASS("glass", "glass", UiGlassPipelines.UI_LIQUID_GLASS_BATCH,
                VertexLayoutSpec.of("ui-native-clip-glass", CombatantVertexFormats.POS2_TEXTURE_LOCAL_COLOR_RECT_PARAMS9,
                        PrimitiveTopology.TRIANGLES), AdvancedCullMode.NONE, TextureInputs.GLASS, ExtraUniform.NONE),
        GLASS_UNDERLAY("glass_underlay", "glass", UiGlassPipelines.UI_LIQUID_GLASS_BATCH_UI_UNDERLAY,
                VertexLayoutSpec.of("ui-native-clip-glass", CombatantVertexFormats.POS2_TEXTURE_LOCAL_COLOR_RECT_PARAMS9,
                        PrimitiveTopology.TRIANGLES), AdvancedCullMode.NONE, TextureInputs.GLASS_UNDERLAY, ExtraUniform.NONE),
        SHAPE("shape", "shape", UiGeometryPipelines.UI_SHAPE_BATCH,
                VertexLayoutSpec.of("ui-native-clip-shape", CombatantVertexFormats.POS2_LOCAL_COLOR_RECT_PARAMS3,
                        PrimitiveTopology.TRIANGLES), AdvancedCullMode.NONE, TextureInputs.NONE, ExtraUniform.NONE),
        PATH("path", "path", UiGeometryPipelines.UI_PATH_BATCH,
                VertexLayoutSpec.of("ui-native-clip-path", CombatantVertexFormats.POS2_COLOR_PARAMS,
                        PrimitiveTopology.TRIANGLES), AdvancedCullMode.NONE, TextureInputs.NONE, ExtraUniform.NONE),
        PRIMITIVE("primitive", "primitive", UiGeometryPipelines.UI_PRIMITIVE_BATCH,
                VertexLayoutSpec.of("ui-native-clip-primitive", CombatantVertexFormats.POS2_LOCAL_COLOR_RECT_PARAMS5,
                        PrimitiveTopology.TRIANGLES), AdvancedCullMode.NONE, TextureInputs.NONE, ExtraUniform.NONE),
        MATERIAL_PRIMITIVE("material_primitive", "material_primitive", UiMaterialPipelines.UI_MATERIAL_PRIMITIVE_BATCH,
                VertexLayoutSpec.of("ui-native-clip-material-primitive", CombatantVertexFormats.POS2_LOCAL_COLOR_RECT_PARAMS10,
                        PrimitiveTopology.TRIANGLES), AdvancedCullMode.NONE, TextureInputs.NONE, ExtraUniform.GLASS_FRAME),
        MATERIAL_TEXTURED_PRIMITIVE("material_textured_primitive", "material_primitive",
                UiMaterialPipelines.UI_MATERIAL_TEXTURED_PRIMITIVE_BATCH,
                VertexLayoutSpec.of("ui-native-clip-material-primitive", CombatantVertexFormats.POS2_LOCAL_COLOR_RECT_PARAMS10,
                        PrimitiveTopology.TRIANGLES), AdvancedCullMode.NONE, TextureInputs.MATERIAL_PAIR, ExtraUniform.GLASS_FRAME),
        MATERIAL_SCENE_PRIMITIVE("material_scene_primitive", "material_primitive",
                UiMaterialPipelines.UI_MATERIAL_SCENE_PRIMITIVE_BATCH,
                VertexLayoutSpec.of("ui-native-clip-material-primitive", CombatantVertexFormats.POS2_LOCAL_COLOR_RECT_PARAMS10,
                        PrimitiveTopology.TRIANGLES), AdvancedCullMode.NONE, TextureInputs.SCENE, ExtraUniform.GLASS_FRAME),
        MATERIAL_SCENE_TEXTURED_PRIMITIVE("material_scene_textured_primitive", "material_primitive",
                UiMaterialPipelines.UI_MATERIAL_SCENE_TEXTURED_PRIMITIVE_BATCH,
                VertexLayoutSpec.of("ui-native-clip-material-primitive", CombatantVertexFormats.POS2_LOCAL_COLOR_RECT_PARAMS10,
                        PrimitiveTopology.TRIANGLES), AdvancedCullMode.NONE, TextureInputs.SCENE_MATERIAL_PAIR, ExtraUniform.GLASS_FRAME),
        CLIMATE_PRIMITIVE("climate_primitive", "material_primitive", UiMaterialPipelines.UI_MATERIAL_CLIMATE_BATCH,
                VertexLayoutSpec.of("ui-native-clip-material-primitive", CombatantVertexFormats.POS2_LOCAL_COLOR_RECT_PARAMS10,
                        PrimitiveTopology.TRIANGLES), AdvancedCullMode.NONE, TextureInputs.CLIMATE_PAIR, ExtraUniform.GLASS_FRAME),
        BITMAP_TEXT("text_bitmap", "textured", UiTextPipelines.UI_TEXT_FAST,
                VertexLayoutSpec.of("ui-native-clip-textured", CombatantVertexFormats.POS2_TEXTURE_COLOR,
                        PrimitiveTopology.TRIANGLES), AdvancedCullMode.NONE, TextureInputs.IMAGE, ExtraUniform.NONE),
        MASK_TEXT("text_mask", "textured", UiTextPipelines.UI_TEXT_MASK_FAST,
                VertexLayoutSpec.of("ui-native-clip-textured", CombatantVertexFormats.POS2_TEXTURE_COLOR,
                        PrimitiveTopology.TRIANGLES), AdvancedCullMode.NONE, TextureInputs.IMAGE, ExtraUniform.NONE),
        MSDF_TEXT("text_msdf", "textured", UiTextPipelines.UI_TEXT_MSDF_FAST,
                VertexLayoutSpec.of("ui-native-clip-textured", CombatantVertexFormats.POS2_TEXTURE_COLOR,
                        PrimitiveTopology.TRIANGLES), AdvancedCullMode.NONE, TextureInputs.IMAGE, ExtraUniform.MSDF),
        OUTLINE_TEXT("text_outline", "text_outline", UiTextPipelines.UI_TEXT_OUTLINE_FAST,
                VertexLayoutSpec.of("ui-native-clip-outline", CombatantVertexFormats.POS2_TEXTURE_COLOR_RECT_PARAMS,
                        PrimitiveTopology.TRIANGLES), AdvancedCullMode.NONE, TextureInputs.IMAGE, ExtraUniform.NONE);

        final RenderPipeline base;
        final TextureInputs textureInputs;
        final ExtraUniform extraUniform;
        final MeshPipelineDescriptor storage;
        final MeshPipelineDescriptor sampled;
        private UiSurfaceEffects.Variants effectVariants;

        Family(String name, String vertex, RenderPipeline base, VertexLayoutSpec layout,
               AdvancedCullMode cull, TextureInputs textureInputs, ExtraUniform extraUniform) {
            this(name, vertex, base, layout, cull, textureInputs, extraUniform, AdvancedBlendMode.ALPHA);
        }

        Family(String name, String vertex, RenderPipeline base, VertexLayoutSpec layout,
               AdvancedCullMode cull, TextureInputs textureInputs, ExtraUniform extraUniform,
               AdvancedBlendMode blend) {
            this.base = base;
            this.textureInputs = textureInputs;
            this.extraUniform = extraUniform;
            this.storage = descriptor(name, vertex, layout, cull, textureInputs, extraUniform, blend, true);
            this.sampled = descriptor(name, vertex, layout, cull, textureInputs, extraUniform, blend, false);
        }

        /** Only families with an explicit matching ordinary surface response contract. */
        SurfaceOutput surfaceOutput() {
            return switch (this) {
                case TEXTURED, COLORED, BITMAP_TEXT, MASK_TEXT, MSDF_TEXT, OUTLINE_TEXT -> SurfaceOutput.COLOR;
                case PREMULTIPLIED_TEXTURE -> SurfaceOutput.PREMULTIPLIED_COLOR;
                case ROUNDED_GLOW -> SurfaceOutput.ALPHA_ADDITIVE_FRAG_COLOR;
                case ROUNDED, TEXTURED_SHAPE, SHAPE, PATH, PRIMITIVE, MATERIAL_PRIMITIVE,
                        MATERIAL_TEXTURED_PRIMITIVE -> SurfaceOutput.FRAG_COLOR;
                default -> null;
            };
        }

        UiSurfaceEffects.Variants effectVariants() {
            var output = surfaceOutput();
            if (output == null) return null;
            if (effectVariants == null) effectVariants = new UiSurfaceEffects.Variants(storage, sampled, output);
            return effectVariants;
        }
    }

    private static final Matrix4f PROJECTION_SCRATCH = new Matrix4f();

    private UiDrawTransport() {}

    static final class RectPrimitive {
        private static final MeshPipelineDescriptor BASE = Family.PRIMITIVE.storage;
        static final MeshPipelineDescriptor PIPELINE = new MeshPipelineDescriptor(
                "UI primitive rect clip", BASE.vertexShader(), shader("clip_primitive_rect.frag"),
                BASE.vertexLayout(), new ShaderResourceLayout(List.of(
                        slot(BATCH_SLOT, ShaderResourceKind.UNIFORM_BUFFER),
                        slot(RANGE_SLOT, ShaderResourceKind.UNIFORM_BUFFER))),
                BASE.blendMode(), BASE.depthMode(), BASE.cullMode(), BASE.colorFormats(), BASE.depthFormat());

        static boolean accepts(UiClipSnapshot clip) {
            return clip.usesAnalyticPipeline() && clip.primitives().size() == 1
                    && clip.primitives().getFirst() instanceof UiBoxShape box
                    && !box.isSquircle() && box.hasOnlyStraightEdges() && box.hasUniformCornerKind(UiCornerKind.SQUARE);
        }

        static GlobalScissorState.Snapshot scissor(UiRect bounds, ViewportContext viewport,
                                                   GlobalScissorState.Snapshot parent) {
            int width = viewport.framebufferWidth(), height = viewport.framebufferHeight();
            double dx = Math.max(1.0, viewport.width()) / width, dy = Math.max(1.0, viewport.height()) / height;
            // Leave the analytic AA fringe inside the hardware scissor, including at non-uniform scales.
            double pad = Math.max(dx, dy);
            int left = Math.clamp((int) Math.floor((bounds.x() - pad) / dx), 0, width);
            int right = Math.clamp((int) Math.ceil((bounds.x() + pad + bounds.width()) / dx), 0, width);
            int top = height - Math.clamp((int) Math.floor((bounds.y() - pad) / dy), 0, height);
            int bottom = height - Math.clamp((int) Math.ceil((bounds.y() + pad + bounds.height()) / dy), 0, height);
            if (parent != null) {
                left = Math.max(left, parent.x());
                bottom = Math.max(bottom, parent.y());
                right = (int) Math.min(right, (long) parent.x() + parent.width());
                top = (int) Math.min(top, (long) parent.y() + parent.height());
            }
            return new GlobalScissorState.Snapshot(left, bottom, Math.max(0, right - left), Math.max(0, top - bottom));
        }
    }

    static List<MeshPipelineDescriptor> initialPipelines(AdvancedShaderBackend backend, boolean nativeStorage) {
        boolean storage = nativeStorage && backend.supportsFragmentStorageTables(TABLE_SLOT, 1)
                && backend.readOnlyTableLimits().supportsStorage(UiClipRecords.BYTES);
        var result = new ArrayList<MeshPipelineDescriptor>(4);
        result.add(RectPrimitive.PIPELINE);
        for (Family family : List.of(Family.SHAPE, Family.MSDF_TEXT, Family.MASK_TEXT)) {
            var descriptor = storage ? family.storage : family.sampled;
            if (UiTablePaint.supportsSampledCombination(backend, descriptor.resources())) result.add(descriptor);
        }
        return result;
    }

    /** Enumerates every draw-admitted native clip family and optional surface-effect variant. */
    static List<MeshPipelineDescriptor> allPipelines(AdvancedShaderBackend backend, boolean nativeStorage) {
        var result = new java.util.LinkedHashSet<MeshPipelineDescriptor>();
        result.add(RectPrimitive.PIPELINE);
        boolean storageAvailable = nativeStorage
                && backend.readOnlyTableLimits().supportsStorage(UiClipRecords.BYTES)
                && backend.supportsFragmentStorageTables(TABLE_SLOT, 1);
        for (Family family : Family.values()) {
            if (storageAvailable) addSupported(result, backend, family.storage);
            addSupported(result, backend, family.sampled);
            if (family.surfaceOutput() == null) continue;
            for (boolean clipStorage : new boolean[]{false, true}) {
                for (boolean responseStorage : new boolean[]{false, true}) {
                    if (clipStorage && !storageAvailable) continue;
                    if (responseStorage && !nativeStorage) continue;
                    if (!UiTablePaint.supportsStorageCombination(backend, false, false,
                            clipStorage, responseStorage)) continue;
                    addSupported(result, backend, family.effectVariants().descriptor(clipStorage, responseStorage));
                }
            }
        }
        return List.copyOf(result);
    }

    private static void addSupported(java.util.Set<MeshPipelineDescriptor> result,
                                     AdvancedShaderBackend backend,
                                     MeshPipelineDescriptor descriptor) {
        if (descriptor != null && UiTablePaint.supportsSampledCombination(backend, descriptor.resources())) {
            result.add(descriptor);
        }
    }

    private static final ThreadLocal<ArrayList<RhiGraphicsCommand>> COMMAND_SCRATCH =
            ThreadLocal.withInitial(() -> new ArrayList<>(2));

    static ArrayList<RhiGraphicsCommand> acquireCommands() {
        ArrayList<RhiGraphicsCommand> commands = COMMAND_SCRATCH.get();
        commands.clear();
        return commands;
    }

    static void releaseCommands(ArrayList<RhiGraphicsCommand> commands) {
        if (commands != null) commands.clear();
    }

    static boolean draw(CombatantRhi rhi, MeshBuilder mesh, GpuTextureView color, GpuTextureView underlay,
                        GpuTextureView image, GpuSampler sampler, UiClipSnapshot clip) {
        ArrayList<RhiGraphicsCommand> commands = acquireCommands();
        try {
            if (!append(Family.TEXTURED, rhi, mesh, color, underlay, image, null, sampler, clip, GlobalScissorState.snapshot(),
                    null, null, null, commands, commands, null, null)) return false;
            try {
                rhi.drawMeshes(commands);
            } finally {
                for (RhiGraphicsCommand command : commands) command.mesh().close();
            }
            return true;
        } finally {
            releaseCommands(commands);
        }
    }

    /** Consumes a prepared premultiplied image at an existing item/content barrier.
     * Both attachments are admitted before upload; never replay a straight-alpha approximation.
     */
    static boolean drawPreparedPremultiplied(CombatantRhi rhi, MeshBuilder mesh,
                                             GpuTextureView color, GpuTextureView replay,
                                             GpuTextureView image, GpuSampler sampler,
                                             UiClipSnapshot clip, UiScissorSnapshot recordedScissor,
                                             UiEffectChain effectChain) {
        var applied = GlobalScissorState.snapshot();
        if (!UiPassCompiler.matchesScissor(recordedScissor, applied)
                || !validGlassRead(color, image, sampler, GpuFormat.RGBA8_UNORM)
                || (replay != null && (!UiSceneResources.isLive(replay)
                        || UiSceneResources.sharesTexture(color, replay)
                        || !validGlassRead(replay, image, sampler, GpuFormat.RGBA8_UNORM)))) return false;
        ArrayList<RhiGraphicsCommand> commands = acquireCommands();
        try {
            if (!append(Family.PREMULTIPLIED_TEXTURE, rhi, mesh, color, replay, image, null,
                    sampler, clip, applied, null, null, null, commands, commands, null, effectChain)) return false;
            // Backend submission owns the handles; never defer borrowed atlas views across a capture.
            UiPassExecutor.invalidateCapturedWrites(commands);
            rhi.drawMeshes(commands);
            return true;
        } finally {
            releaseCommands(commands);
        }
    }

    /** Item overlays retain the exact ordinary pipeline blend and mesh contract. */
    static boolean drawItemOverlay(CombatantRhi rhi, RenderPipeline base, MeshBuilder mesh,
                                   GpuTextureView color, GpuTextureView replay,
                                   UiClipSnapshot clip, UiScissorSnapshot recordedScissor, UiEffectChain effects) {
        Family family;
        if (base == UiGeometryPipelines.UI_ROUNDED_BATCH) family = Family.ROUNDED;
        else if (base == UiEffectPipelines.UI_ROUNDED_GLOW_BATCH) family = Family.ROUNDED_GLOW;
        else if (base == UiGeometryPipelines.UI_COLORED) family = Family.COLORED;
        else return false;
        var applied = GlobalScissorState.snapshot();
        if (!UiPassCompiler.matchesScissor(recordedScissor, applied)
                || !UiSceneResources.isLive(color)
                || (replay != null && (!UiSceneResources.isLive(replay)
                        || UiSceneResources.sharesTexture(color, replay)))) return false;
        ArrayList<RhiGraphicsCommand> commands = acquireCommands();
        try {
            if (!append(family, rhi, mesh, color, replay, null, null, null, clip,
                    applied, null, null, null, commands, commands, null, effects)) return false;
            UiPassExecutor.invalidateCapturedWrites(commands);
            rhi.drawMeshes(commands);
            return true;
        } finally {
            releaseCommands(commands);
        }
    }

    /** Lowers supported batch families without submitting or crossing capture barriers. */
    static boolean appendBatch(CombatantRhi rhi, DrawBatch batch, GpuTextureView color, GpuTextureView underlay,
                               GlobalScissorState.Snapshot appliedScissor,
                               List<RhiGraphicsCommand> primary, List<RhiGraphicsCommand> replays) {
        if (mojangVulkanRenderPassActive()) return false;
        Family family;
        if (batch.type == UiBatchDescriptors.TEXTURED) family = Family.TEXTURED;
        else if (batch.type == UiBatchDescriptors.TEXTURED_SHAPE) family = Family.TEXTURED_SHAPE;
        else if (batch.type == UiBatchDescriptors.SHAPE) family = Family.SHAPE;
        else if (batch.type == UiBatchDescriptors.PATH) family = Family.PATH;
        else if (batch.type == UiBatchDescriptors.PRIMITIVE) family = Family.PRIMITIVE;
        else if (batch.type == UiBatchDescriptors.MATERIAL_PRIMITIVE) family = Family.MATERIAL_PRIMITIVE;
        else if (batch.type == UiBatchDescriptors.MATERIAL_TEXTURED_PRIMITIVE) family = Family.MATERIAL_TEXTURED_PRIMITIVE;
        else return false;
        return append(family, rhi, batch.mesh, color, underlay,
                family.textureInputs == TextureInputs.IMAGE ? batch.view : null, null,
                family.textureInputs == TextureInputs.IMAGE ? batch.sampler : null,
                batch.clipSnapshot, appliedScissor, batch.materialMode, null, null, primary, replays, null, batch.effectChain);
    }

    /** The caller owns the ordered snapshot and field; this method records but never captures or submits. */
    static boolean appendClimate(CombatantRhi rhi, DrawBatch batch, GpuTextureView color, GpuTextureView underlay,
                                 GpuTextureView field, GpuTextureView backdrop, GpuSampler sampler,
                                 GlobalScissorState.Snapshot appliedScissor,
                                 List<RhiGraphicsCommand> primary, List<RhiGraphicsCommand> replays) {
        if (batch.type != UiBatchDescriptors.CLIMATE_PRIMITIVE) return false;
        return append(Family.CLIMATE_PRIMITIVE, rhi, batch.mesh, color, underlay, field, backdrop, sampler,
                batch.clipSnapshot, appliedScissor, null, null, null, primary, replays, null, null);
    }

    /** Borrowed inputs resolved after capture preparation; no target or sampler ownership transfers. */
    record GlassInputs(GpuTextureView scene, GpuSampler sceneSampler,
                       GpuTextureView blur, GpuSampler blurSampler,
                       GpuTextureView stack, GpuSampler stackSampler,
                       GpuTextureView underlay, GpuSampler underlaySampler,
                       GpuBufferSlice blend, GpuBufferSlice frame,
                       GpuBufferSlice stackData, GpuBufferSlice backdrop,
                       UiGlassShaderVisual visual, GpuBufferSlice visualData,
                       UiPbrTextureSets.Binding iceTextures,
                       GpuTextureView climate, GpuSampler climateSampler) {
        boolean hasUnderlay() { return underlay != null; }

        boolean validFor(GpuTextureView target) {
            return visual != null
                    && validGlassRead(target, scene, sceneSampler, GpuFormat.RGBA8_UNORM)
                    && validGlassRead(target, blur, blurSampler, GpuFormat.RGBA8_UNORM)
                    && validGlassRead(target, stack, stackSampler, GpuFormat.RGBA8_UNORM)
                    && blend != null && frame != null && stackData != null
                    && (!hasUnderlay() || (backdrop != null
                            && validGlassRead(target, underlay, underlaySampler, GpuFormat.RGBA8_UNORM)))
                    && (!visual.custom() || visualData != null)
                    && (!visual.needsIce() || (iceTextures != null
                            && validGlassRead(target, iceTextures.view(), iceTextures.sampler(), GpuFormat.RGBA16_UNORM)
                            && validGlassRead(target, iceTextures.colorView(), iceTextures.sampler(), GpuFormat.RGBA8_UNORM)))
                    && (!visual.needsClimate() || validGlassRead(target, climate, climateSampler, GpuFormat.RGBA16_FLOAT));
        }
    }

    private static boolean validGlassRead(GpuTextureView target, GpuTextureView source,
                                          GpuSampler sampler, GpuFormat format) {
        return sampler != null && UiSceneResources.canSample(target, source)
                && source.texture().getFormat() == format;
    }

    /** Records a primary lens and its optional glass-only accumulation as one admitted pair.
     * The caller owns the initial full overlay clear and the ordered submission boundary.
     */
    static boolean appendPreparedGlass(CombatantRhi rhi, DrawBatch batch, GpuTextureView output,
                                       GpuTextureView overlay, GlassInputs glass,
                                       GlobalScissorState.Snapshot appliedScissor,
                                       List<RhiGraphicsCommand> primary) {
        if (batch.type != UiBatchDescriptors.LIQUID_GLASS || glass == null
                || glass.visual() == null || !glass.visual().matches(batch.glassVisual.shader())
                || !glass.validFor(output)
                || (overlay != null && (UiSceneResources.sharesTexture(output, overlay)
                        || !glass.validFor(overlay)))) return false;
        Family family = glass.hasUnderlay() ? Family.GLASS_UNDERLAY : Family.GLASS;
        // Both destinations belong to the primary range; glass-only accumulation is not UI replay.
        return append(family, rhi, batch.mesh, output, overlay, null, null, null,
                batch.clipSnapshot, appliedScissor, null, null, null, primary, primary, glass, null);
    }

    /** Prepared blur is a primary-only draw; the caller owns the scratch texture until submission. */
    static boolean appendPreparedBlur(CombatantRhi rhi, DrawBatch batch, GpuTextureView output,
                                      GpuTextureView blurred, GpuSampler sampler,
                                      GlobalScissorState.Snapshot appliedScissor,
                                      List<RhiGraphicsCommand> primary, List<RhiGraphicsCommand> replays) {
        Family family;
        if (batch.type == UiBatchDescriptors.BLUR) family = Family.BLUR;
        else if (batch.type == UiBatchDescriptors.BLUR_CORNERS) family = Family.BLUR_CORNERS;
        else return false;
        if (!UiSceneResources.canSample(output, blurred)
                || blurred.texture().getFormat() != GpuFormat.RGBA8_UNORM
                || sampler == null) return false;
        return append(family, rhi, batch.mesh, output, null, blurred, null, sampler,
                batch.clipSnapshot, appliedScissor, null, null, null, primary, replays, null, null);
    }

    /** Records only the offscreen material draw; the caller owns clear, capture and composite ordering. */
    static boolean appendSceneMaterial(CombatantRhi rhi, DrawBatch batch, GpuTextureView output,
                                       GpuTextureView scene, GpuSampler sampler,
                                       GlobalScissorState.Snapshot appliedScissor,
                                       List<RhiGraphicsCommand> primary, List<RhiGraphicsCommand> replays) {
        Family family;
        if (batch.type == UiBatchDescriptors.MATERIAL_SCENE_PRIMITIVE) family = Family.MATERIAL_SCENE_PRIMITIVE;
        else if (batch.type == UiBatchDescriptors.MATERIAL_SCENE_TEXTURED_PRIMITIVE) family = Family.MATERIAL_SCENE_TEXTURED_PRIMITIVE;
        else return false;
        return append(family, rhi, batch.mesh, output, null, scene, null, sampler,
                batch.clipSnapshot, appliedScissor, batch.materialMode, null, null, primary, replays, null, null);
    }

    /** Admits screen/UI glyphs only; world placement uses its own render contract. */
    static boolean appendText(CombatantRhi rhi, TextBatch batch, GpuTextureView color, GpuTextureView underlay,
                              GlobalScissorState.Snapshot appliedScissor,
                              List<RhiGraphicsCommand> primary, List<RhiGraphicsCommand> replays) {
        if (mojangVulkanRenderPassActive()) return false;
        if (batch.font == null || batch.placement == null || !batch.placement.screenLike()) return false;
        RenderPipeline pipeline = batch.pipeline;
        Family family;
        if (pipeline == UiTextPipelines.UI_TEXT_FAST || pipeline == UiTextPipelines.UI_TEXT) family = Family.BITMAP_TEXT;
        else if (pipeline == UiTextPipelines.UI_TEXT_MASK_FAST || pipeline == UiTextPipelines.UI_TEXT_MASK) family = Family.MASK_TEXT;
        else if (pipeline == UiTextPipelines.UI_TEXT_MSDF_FAST || pipeline == UiTextPipelines.UI_TEXT_MSDF) family = Family.MSDF_TEXT;
        else if (pipeline == UiTextPipelines.UI_TEXT_OUTLINE_FAST) family = Family.OUTLINE_TEXT;
        else return false;
        if (family != Family.OUTLINE_TEXT && (family.extraUniform == ExtraUniform.MSDF) != batch.font.isMsdf()) return false;
        var atlas = TextRenderSystem.resolvedGlyphTexture(batch.font);
        if (atlas == null) return false;
        if (!append(family, rhi, batch.mesh, color, underlay, atlas.textureView(), null, atlas.sampler(),
                batch.clipSnapshot, appliedScissor, null, batch.font, batch.label, primary, replays, null, batch.effectChain)) return false;
        TextRenderSystem.noteGlyphMeshUpload(batch.font, batch.mesh, batch.placement);
        return true;
    }

    /** Appends a complete primary/replay pair; ownership transfers to the destination stream. */
    private static boolean append(Family family, CombatantRhi rhi, MeshBuilder mesh, GpuTextureView color, GpuTextureView underlay,
                          GpuTextureView image, GpuTextureView backdrop, GpuSampler sampler, UiClipSnapshot clip,
                          GlobalScissorState.Snapshot appliedScissor, Mode materialMode, GlyphFont font, String label,
                          List<RhiGraphicsCommand> primary, List<RhiGraphicsCommand> replays, GlassInputs glass, UiEffectChain effectChain) {
        ViewportContext viewport = compatibleViewport();
        if (UiSceneResources.sharesTexture(color, underlay)) underlay = null;
        boolean scene = family.textureInputs == TextureInputs.SCENE || family.textureInputs == TextureInputs.SCENE_MATERIAL_PAIR;
        boolean materialPair = family.textureInputs == TextureInputs.MATERIAL_PAIR || family.textureInputs == TextureInputs.SCENE_MATERIAL_PAIR;
        if (rhi == null || clip == null || !clip.usesAnalyticPipeline()
                || viewport == null
                || ((family.textureInputs == TextureInputs.IMAGE || scene) && (image == null || sampler == null))
                || (materialPair && UiPbrTextureSets.directory(materialMode) == null)
                || (family.textureInputs == TextureInputs.CLIMATE_PAIR && (image == null || backdrop == null || sampler == null
                        || UiSceneResources.sharesTexture(image, backdrop)
                        || UiSceneResources.sharesTexture(color, backdrop) || UiSceneResources.sharesTexture(underlay, backdrop)))
                || mesh == null || mesh.getIndicesCount() <= 0 || !mesh.isCompatibleWith(family.base)
                || !compatibleTarget(color, viewport, image)
                || (underlay != null && !compatibleTarget(underlay, viewport, image))) return false;
        if (family.textureInputs == TextureInputs.CLIMATE_PAIR
                && (backdrop.getWidth(0) != color.getWidth(0) || backdrop.getHeight(0) != color.getHeight(0))) return false;
        if (scene && (image.getWidth(0) != color.getWidth(0) || image.getHeight(0) != color.getHeight(0))) return false;

        MeshPipelineDescriptor storageDescriptor = glass != null
                ? glass.visual().descriptor(family.storage, glass.hasUnderlay(), true) : family.storage;
        MeshPipelineDescriptor sampledDescriptor = glass != null
                ? glass.visual().descriptor(family.sampled, glass.hasUnderlay(), false) : family.sampled;
        boolean effects = effectChain != null && effectChain.active();
        if (family == Family.PRIMITIVE && !effects && RectPrimitive.accepts(clip) && supportsDrawTransport(rhi)) {
            var bounds = clip.primitives().getFirst().bounds();
            appliedScissor = RectPrimitive.scissor(bounds, viewport, appliedScissor);
            if (appliedScissor.width() == 0 || appliedScissor.height() == 0) return true;
            var pipeline = rhi.resources().nativeMeshPipelines().acquire(rhi.advancedShaders(), RectPrimitive.PIPELINE);
            if (pipeline != null) {
                CombatantRenderSystem.ui().frameCost().recordTransportDescriptor(RectPrimitive.PIPELINE);
                UIBatchUniforms.update(viewport.framebufferWidth(), viewport.framebufferHeight());
                var batch = new PipelineUniformBinding(BATCH_SLOT, UIBatchUniforms.get());
                var rect = UiClipUniforms.writeRect(RANGE_SLOT, bounds);
                return appendPair(rhi, mesh, color, underlay, pipeline, List.of(), List.of(batch, rect), List.of(),
                        appliedScissor, label, " [UI underlay]", primary, replays);
            }
        }
        UiSurfaceEffects.Admission effectAdmission = null;
        Admission admission;
        if (effects) {
            // Only explicit output contracts may specialize; capture-dependent families stay excluded.
            if (glass != null || family.surfaceOutput() == null) return false;
            effectAdmission = UiSurfaceEffects.admit(rhi, clip, effectChain, family.effectVariants());
            if (effectAdmission == null) return false;
            admission = effectAdmission.clip();
        } else {
            admission = admit(rhi, clip, storageDescriptor, sampledDescriptor);
        }
        if (admission == null) return false;
        var table = admission.table();

        UIBatchUniforms.update(viewport.framebufferWidth(), viewport.framebufferHeight());
        PipelineUniformBinding batch = new PipelineUniformBinding(BATCH_SLOT, UIBatchUniforms.get());
        PipelineUniformBinding range = table.transport() == ReadOnlyTableArena.Transport.SAMPLED_TEXTURE
                ? UiClipUniforms.writeSampledRange(RANGE_SLOT, table) : null;
        PipelineUniformBinding extra = switch (family.extraUniform) {
            case NONE -> null;
            case MSDF -> {
                MsdfTextUniforms.update(font.getPxRange(), font.getAtlasWidth(), font.getAtlasHeight());
                yield new PipelineUniformBinding(FAMILY_UNIFORM_SLOT, MsdfTextUniforms.get());
            }
            case GLASS_FRAME -> new PipelineUniformBinding(FAMILY_UNIFORM_SLOT,
                    UiGlassFrameUniforms.update(Minecraft.getInstance(),
                            viewport.framebufferWidth(), viewport.framebufferHeight()));
        };
        List<PipelineUniformBinding> uniforms = extra != null
                ? (range != null ? List.of(batch, range, extra) : List.of(batch, extra))
                : (range != null ? List.of(batch, range) : List.of(batch));
        if (glass != null) {
            var glassUniforms = new ArrayList<>(uniforms);
            glassUniforms.add(new PipelineUniformBinding(GLASS_BLEND_SLOT, glass.blend()));
            glassUniforms.add(new PipelineUniformBinding(GLASS_FRAME_SLOT, glass.frame()));
            glassUniforms.add(new PipelineUniformBinding(GLASS_STACK_SLOT, glass.stackData()));
            if (glass.hasUnderlay()) glassUniforms.add(new PipelineUniformBinding(GLASS_BACKDROP_SLOT, glass.backdrop()));
            if (glass.visual().custom()) glassUniforms.add(new PipelineUniformBinding(
                    UiGlassShaderVisual.VISUAL_SLOT, glass.visualData()));
            uniforms = List.copyOf(glassUniforms);
        }
        List<ReadOnlyTableBinding> tables = List.of(new ReadOnlyTableBinding(TABLE_SLOT, table));
        List<SampledTextureBinding> textures;
        switch (family.textureInputs) {
            case NONE -> textures = List.of();
            case IMAGE -> textures = List.of(new SampledTextureBinding(IMAGE_SLOT, image, sampler));
            case SCENE -> textures = List.of(new SampledTextureBinding(SCENE_LIGHT_SLOT, image, sampler));
            case MATERIAL_PAIR, SCENE_MATERIAL_PAIR -> {
                // The resource set owns both textures. Record the same borrowed pair for both targets.
                UiPbrTextureSets.Binding material = UiPbrTextureSets.resolve(materialMode);
                if (!compatibleTarget(color, viewport, material.view())
                        || !compatibleTarget(color, viewport, material.colorView())
                        || (underlay != null && (!compatibleTarget(underlay, viewport, material.view())
                        || !compatibleTarget(underlay, viewport, material.colorView())))) return false;
                var micro = new SampledTextureBinding(MATERIAL_MICRO_SLOT, material.view(), material.sampler());
                var materialColor = new SampledTextureBinding(MATERIAL_COLOR_SLOT, material.colorView(), material.sampler());
                textures = scene ? List.of(micro, materialColor, new SampledTextureBinding(SCENE_LIGHT_SLOT, image, sampler))
                        : List.of(micro, materialColor);
            }
            case GLASS, GLASS_UNDERLAY -> {
                var sharp = new SampledTextureBinding(IMAGE_SLOT, glass.scene(), glass.sceneSampler());
                var blur = new SampledTextureBinding(GLASS_BLUR_SLOT, glass.blur(), glass.blurSampler());
                var stack = new SampledTextureBinding(GLASS_STACK_TEXTURE_SLOT, glass.stack(), glass.stackSampler());
                textures = glass.hasUnderlay()
                        ? List.of(sharp, blur, stack, new SampledTextureBinding(GLASS_UNDERLAY_SLOT,
                                glass.underlay(), glass.underlaySampler()))
                        : List.of(sharp, blur, stack);
                if (glass.visual().needsIce()) {
                    var ice = glass.iceTextures();
                    var extended = new ArrayList<>(textures);
                    extended.add(new SampledTextureBinding(UiGlassShaderVisual.ICE_MICRO_SLOT, ice.view(), ice.sampler()));
                    extended.add(new SampledTextureBinding(UiGlassShaderVisual.ICE_COLOR_SLOT, ice.colorView(), ice.sampler()));
                    textures = List.copyOf(extended);
                } else if (glass.visual().needsClimate()) {
                    var extended = new ArrayList<>(textures);
                    extended.add(new SampledTextureBinding(UiGlassShaderVisual.CLIMATE_SLOT,
                            glass.climate(), glass.climateSampler()));
                    textures = List.copyOf(extended);
                }
            }
            case CLIMATE_PAIR -> textures = List.of(new SampledTextureBinding(CLIMATE_FIELD_SLOT, image, sampler),
                    new SampledTextureBinding(CLIMATE_BACKDROP_SLOT, backdrop, sampler));
            default -> throw new IllegalStateException("Unsupported texture inputs: " + family.textureInputs);
        }
        if (effectAdmission != null) {
            var prepared = UiSurfaceEffects.bind(effectChain, viewport, effectAdmission.responseTable(), uniforms, tables);
            uniforms = prepared.uniforms();
            tables = prepared.tables();
        }
        return appendPair(rhi, mesh, color, underlay, admission.pipeline(), textures, uniforms, tables,
                appliedScissor, label, glass != null ? " [glass overlay]" : " [UI underlay]", primary, replays);
    }

    /** Common full-viewport projection gate for native UI families. */
    static ViewportContext compatibleViewport() {
        ViewportContext viewport = ViewportContext.current();
        return viewport != null && viewport.projectionMatrix() != null && !RenderState.rendering3D
                && MeshRenderer.copyProjection(PROJECTION_SCRATCH).equals(viewport.projectionMatrix(), 0.0f)
                ? viewport : null;
    }

    static boolean compatibleTarget(GpuTextureView target, ViewportContext viewport, GpuTextureView image) {
        return UiSceneResources.isLive(target) && (image == null || UiSceneResources.canSample(target, image))
                && target.texture().getFormat() == GpuFormat.RGBA8_UNORM
                && target.getWidth(0) == viewport.framebufferWidth()
                && target.getHeight(0) == viewport.framebufferHeight();
    }

    record Admission(RhiMeshPipeline pipeline, ReadOnlyTableArena.Slice table) {}

    private static boolean vulkan(RhiCapabilities caps) {
        return caps.backendName() != null && caps.backendName().toLowerCase(Locale.ROOT).contains("vulkan");
    }

    static boolean supportsDrawTransport(CombatantRhi rhi) {
        if (rhi == null || rhi.advancedShaders() == AdvancedShaderBackend.UNSUPPORTED) return false;
        if (mojangVulkanRenderPassActive()) return false;
        var caps = rhi.capabilities();
        return vulkan(caps) || glslAtLeast(caps.glslVersion(), 420);
    }

    static boolean mojangVulkanRenderPassActive() {
        if (!combatant.client.render.engine.rhi.backend.vulkan.util.VulkanRenderStateBridge.vulkanBackendActive()) {
            return false;
        }
        var device = com.mojang.blaze3d.systems.RenderSystem.tryGetDevice();
        if (device == null) return false;
        return isMojangRenderPassActive(device.createCommandEncoder());
    }

    static boolean isMojangRenderPassActive(Object commandEncoder) {
        return commandEncoder instanceof combatant.client.mixininterface.IVulkanCommandEncoderAccess access
                && access.combatant$renderPassActive();
    }

    static boolean supportsStorageTables(CombatantRhi rhi) {
        var caps = rhi.capabilities();
        return caps.shaderStorageBuffers() && (vulkan(caps) || glslAtLeast(caps.glslVersion(), 430));
    }

    /** Report hardware/GLSL rejection separately from an unsupported compiled descriptor. */
    static void warnTransportUnavailable(CombatantRhi rhi) {
        if (rhi == null || rhi.advancedShaders() == AdvancedShaderBackend.UNSUPPORTED) {
            DebugLog.warnOnce("ui.native-clip.no-backend",
                    "[UI] Native analytic clipping unavailable: no advanced shader backend; ordinary analytic fallback");
        } else {
            var caps = rhi.capabilities();
            DebugLog.warnOnce("ui.native-clip.glsl." + caps.backendName(),
                    "[UI] Native analytic clipping unavailable on {}: GLSL {} requires at least 4.20; ordinary analytic fallback",
                    caps.backendName(), caps.glslVersion());
        }
    }

    static void warnStorageUnavailable(CombatantRhi rhi, String consumer) {
        var caps = rhi.capabilities();
        if (!caps.shaderStorageBuffers()) {
            DebugLog.warnOnce("ui." + consumer + ".no-ssbo." + caps.backendName(),
                    "[UI] {} -> sampled table on {}: shader storage buffers unavailable", consumer, caps.backendName());
        } else {
            DebugLog.warnOnce("ui." + consumer + ".storage-glsl." + caps.backendName(),
                    "[UI] {} -> sampled table on {}: GLSL {} requires at least 4.30 for SSBO",
                    consumer, caps.backendName(), caps.glslVersion());
        }
    }

    /** Resolve the actual table transport before selecting the final descriptor. */
    static Admission admit(CombatantRhi rhi, UiClipSnapshot clip, MeshPipelineDescriptor storageDescriptor,
                           MeshPipelineDescriptor sampledDescriptor) {
        if (clip == null || !clip.usesAnalyticPipeline()) return null;
        if (!supportsDrawTransport(rhi)) {
            warnTransportUnavailable(rhi);
            return null;
        }
        AdvancedShaderBackend backend = rhi.advancedShaders();
        var pipelines = rhi.resources().nativeMeshPipelines();
        boolean storageShader = supportsStorageTables(rhi);
        boolean storageSlot = storageShader && storageDescriptor != null
                && backend.supportsFragmentStorageTables(TABLE_SLOT, 1);
        RhiMeshPipeline storagePipeline = storageSlot ? pipelines.acquire(backend, storageDescriptor) : null;
        if (storagePipeline == null) {
            // A null descriptor is an intentional mixed-transport selection by the effect admission.
            if (storageDescriptor != null) {
                if (!storageShader) warnStorageUnavailable(rhi, "clip");
                else if (!storageSlot) {
                    var caps = rhi.capabilities();
                    DebugLog.warnOnce("ui.clip.storage-slot." + caps.backendName(),
                            "[UI] clip -> sampled table on {}: fragment SSBO binding {} / count 1 not supported",
                            caps.backendName(), TABLE_SLOT);
                } else {
                    DebugLog.warnOnce("ui.clip.storage-pipeline." + storageDescriptor.label(),
                            "[UI] clip -> sampled table: native storage pipeline {} unavailable; see RHI warning for reason",
                            storageDescriptor.label());
                }
            }
            var pipeline = pipelines.acquire(backend, sampledDescriptor);
            if (pipeline == null) {
                warnSampledUnavailable(sampledDescriptor);
                return null;
            }
            CombatantRenderSystem.ui().frameCost().recordTransportDescriptor(sampledDescriptor);
            return new Admission(pipeline, UiClipRecords.uploadCached(rhi,
                    ReadOnlyTableArena.Preference.SAMPLED_TEXTURE, clip));
        }
        var table = UiClipRecords.uploadCached(rhi, ReadOnlyTableArena.Preference.AUTO, clip);
        if (table.transport() == ReadOnlyTableArena.Transport.STORAGE_BUFFER) {
            CombatantRenderSystem.ui().frameCost().recordTransportDescriptor(storageDescriptor);
            return new Admission(storagePipeline, table);
        }
        // The arena logs the actual storage range/allocation reason, including cached fallback.
        var pipeline = pipelines.acquire(backend, sampledDescriptor);
        if (pipeline == null) {
            warnSampledUnavailable(sampledDescriptor);
            return null;
        }
        CombatantRenderSystem.ui().frameCost().recordTransportDescriptor(sampledDescriptor);
        return new Admission(pipeline, table);
    }

    private static void warnSampledUnavailable(MeshPipelineDescriptor sampled) {
        DebugLog.warnOnce("ui.clip.sampled-pipeline." + sampled.label(),
                "[UI] Native clip admission declined: sampled pipeline {} unavailable; see RHI warning for reason",
                sampled.label());
    }

    /** One upload for the complete admitted pair. Final read validation precedes ownership transfer. */
    static boolean appendPair(CombatantRhi rhi, MeshBuilder mesh, GpuTextureView color, GpuTextureView replay,
                              RhiMeshPipeline pipeline, List<SampledTextureBinding> textures,
                              List<PipelineUniformBinding> uniforms, List<ReadOnlyTableBinding> tables,
                              GlobalScissorState.Snapshot appliedScissor, String label, String replaySuffix,
                              List<RhiGraphicsCommand> primary, List<RhiGraphicsCommand> replays) {
        if (!UiSceneResources.isLive(color) || (replay != null && !RhiColorReplay.compatible(color, replay))) return false;
        if (UiSceneResources.sharesTexture(color, replay)) replay = null;
        for (var binding : textures) {
            if (!UiSceneResources.isLive(binding.texture()) || !UiSceneResources.canSample(color, binding.texture())
                    || (replay != null && !UiSceneResources.canSample(replay, binding.texture()))) return false;
        }
        // Sampled table ranges are read bindings too, even though they are not in textures.
        for (var binding : tables) {
            var slice = binding.slice();
            slice.requireBackend(rhi.advancedShaders());
            if (slice.transport() == ReadOnlyTableArena.Transport.SAMPLED_TEXTURE) {
                var view = slice.sampledBinding(binding.binding()).texture();
                if (!UiSceneResources.isLive(view) || !UiSceneResources.canSample(color, view)
                        || (replay != null && !UiSceneResources.canSample(replay, view))) return false;
            }
        }
        var scissor = drawScissor(appliedScissor, color.getHeight(0));
        GpuMeshHandle uploaded = rhi.dynamicMeshes().upload(mesh);
        try {
            String drawLabel = label != null ? label : pipeline.label();
            var main = command(drawLabel, pipeline, uploaded, color, textures, uniforms, tables, scissor);
            var mirror = replay == null ? null : command(drawLabel + replaySuffix,
                    pipeline, uploaded, replay, textures, uniforms, tables, scissor);
            primary.add(main);
            if (mirror != null) replays.add(mirror);
            uploaded = null;
            CombatantRenderSystem.ui().frameCost().recordTransportCommand(1 + (mirror != null ? 1 : 0));
            return true;
        } finally {
            if (uploaded != null) uploaded.close();
        }
    }

    static DrawScissor drawScissor(GlobalScissorState.Snapshot snapshot, int height) {
        if (snapshot == null) return null;
        return drawScissor(snapshot.x(), snapshot.y(), snapshot.width(), snapshot.height(), height);
    }

    static DrawScissor drawScissor(int x, int y, int width, int height, int targetHeight) {
        // Global scissor is already in framebuffer bottom-left coordinates.
        return new DrawScissor(x, targetHeight - y - height, width, height);
    }

    static boolean glslAtLeast(String version, int required) {
        if (version == null || version.isEmpty()) return false;
        int dot = version.indexOf('.');
        if (dot <= 0 || dot + 1 >= version.length()) return false;
        int end = dot + 1;
        while (end < version.length() && Character.isDigit(version.charAt(end))) end++;
        if (end == dot + 1 || end - dot > 3) return false;
        try {
            int major = Integer.parseInt(version.substring(0, dot));
            int minor = Integer.parseInt(version.substring(dot + 1, end));
            if (end == dot + 2) minor *= 10;
            return major * 100 + minor >= required;
        } catch (NumberFormatException invalid) {
            return false;
        }
    }

    private static PatchDrawCommand command(String label, RhiMeshPipeline pipeline, GpuMeshHandle mesh, GpuTextureView target,
                                            List<SampledTextureBinding> textures, List<PipelineUniformBinding> uniforms,
                                            List<ReadOnlyTableBinding> tables, DrawScissor scissor) {
        return new PatchDrawCommand(label, pipeline, List.of(target), null, mesh,
                List.of(), textures, List.of(), List.of(), null, 0L, 1, 20, uniforms, tables, scissor, 1);
    }

    private static MeshPipelineDescriptor descriptor(String name, String vertex, VertexLayoutSpec layout, AdvancedCullMode cull,
                                                     TextureInputs textureInputs, ExtraUniform extraUniform, AdvancedBlendMode blend,
                                                     boolean storage) {
        ArrayList<ShaderResourceSlot> slots = new ArrayList<>(6);
        slots.add(slot(BATCH_SLOT, ShaderResourceKind.UNIFORM_BUFFER));
        if (textureInputs == TextureInputs.IMAGE) slots.add(slot(IMAGE_SLOT, ShaderResourceKind.SAMPLED_TEXTURE));
        slots.add(slot(TABLE_SLOT, storage ? ShaderResourceKind.STORAGE_BUFFER : ShaderResourceKind.SAMPLED_TEXTURE));
        if (!storage) slots.add(slot(RANGE_SLOT, ShaderResourceKind.UNIFORM_BUFFER));
        if (extraUniform != ExtraUniform.NONE) slots.add(slot(FAMILY_UNIFORM_SLOT, ShaderResourceKind.UNIFORM_BUFFER));
        if (textureInputs == TextureInputs.MATERIAL_PAIR || textureInputs == TextureInputs.SCENE_MATERIAL_PAIR) {
            slots.add(slot(MATERIAL_MICRO_SLOT, ShaderResourceKind.SAMPLED_TEXTURE));
            slots.add(slot(MATERIAL_COLOR_SLOT, ShaderResourceKind.SAMPLED_TEXTURE));
        }
        if (textureInputs == TextureInputs.SCENE || textureInputs == TextureInputs.SCENE_MATERIAL_PAIR) {
            slots.add(slot(SCENE_LIGHT_SLOT, ShaderResourceKind.SAMPLED_TEXTURE));
        }
        if (textureInputs == TextureInputs.CLIMATE_PAIR) {
            slots.add(slot(CLIMATE_FIELD_SLOT, ShaderResourceKind.SAMPLED_TEXTURE));
            slots.add(slot(CLIMATE_BACKDROP_SLOT, ShaderResourceKind.SAMPLED_TEXTURE));
        }
        if (textureInputs == TextureInputs.GLASS || textureInputs == TextureInputs.GLASS_UNDERLAY) {
            slots.add(slot(IMAGE_SLOT, ShaderResourceKind.SAMPLED_TEXTURE));
            slots.add(slot(GLASS_BLEND_SLOT, ShaderResourceKind.UNIFORM_BUFFER));
            slots.add(slot(GLASS_BLUR_SLOT, ShaderResourceKind.SAMPLED_TEXTURE));
            slots.add(slot(GLASS_STACK_TEXTURE_SLOT, ShaderResourceKind.SAMPLED_TEXTURE));
            slots.add(slot(GLASS_FRAME_SLOT, ShaderResourceKind.UNIFORM_BUFFER));
            slots.add(slot(GLASS_STACK_SLOT, ShaderResourceKind.UNIFORM_BUFFER));
            if (textureInputs == TextureInputs.GLASS_UNDERLAY) {
                slots.add(slot(GLASS_UNDERLAY_SLOT, ShaderResourceKind.SAMPLED_TEXTURE));
                slots.add(slot(GLASS_BACKDROP_SLOT, ShaderResourceKind.UNIFORM_BUFFER));
            }
        }
        String transport = storage ? "storage" : "sampled";
        return new MeshPipelineDescriptor("UI " + name + " " + transport + " clip",
                shader("clip_" + vertex + ".vert"), shader("clip_" + name + "_" + transport + ".frag"),
                layout, new ShaderResourceLayout(slots), blend, AdvancedDepthMode.DISABLED, cull,
                List.of(GpuFormat.RGBA8_UNORM), null);
    }

    private static ShaderResourceSlot slot(int binding, ShaderResourceKind kind) {
        return new ShaderResourceSlot(binding, kind, StorageAccess.READ_ONLY);
    }

    private static Identifier shader(String path) {
        return Identifier.fromNamespaceAndPath("combatant", "shaders/ui/native/" + path);
    }
}
