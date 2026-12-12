/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.mixininterface.IMsaaTexture;
import combatant.client.render.engine.RenderState;
import combatant.client.render.engine.core.ViewportContext;
import combatant.client.render.engine.pipeline.ui.UiGeometryPipelines;
import combatant.client.render.engine.pipeline.ui.UiMaterialPipelines;
import combatant.client.render.engine.pipeline.ui.UiTexturePipelines;
import combatant.client.render.engine.pipeline.ui.UiTextPipelines;
import combatant.client.render.engine.renderer.MeshRenderer;
import combatant.client.render.engine.renderer.ui.batch.UiBatchDescriptors;
import combatant.client.render.engine.renderer.ui.clip.UiClipRecords;
import combatant.client.render.engine.renderer.ui.clip.UiClipSnapshot;
import combatant.client.render.engine.rhi.CombatantRhi;
import combatant.client.render.engine.rhi.GpuMeshHandle;
import combatant.client.render.engine.rhi.RhiCapabilities;
import combatant.client.render.engine.rhi.RhiGraphicsCommand;
import combatant.client.render.engine.rhi.pipeline.VertexLayoutSpec;
import combatant.client.render.engine.rhi.resource.ReadOnlyTableArena;
import combatant.client.render.engine.rhi.scissor.GlobalScissorState;
import combatant.client.render.engine.rhi.scissor.NativeDrawScissor;
import combatant.client.render.engine.rhi.shader.AdvancedBlendMode;
import combatant.client.render.engine.rhi.shader.AdvancedCullMode;
import combatant.client.render.engine.rhi.shader.AdvancedDepthMode;
import combatant.client.render.engine.rhi.shader.AdvancedShaderBackend;
import combatant.client.render.engine.rhi.shader.MeshPipelineDescriptor;
import combatant.client.render.engine.rhi.shader.NativeUniformBinding;
import combatant.client.render.engine.rhi.shader.PatchDrawCommand;
import combatant.client.render.engine.rhi.shader.ReadOnlyTableBinding;
import combatant.client.render.engine.rhi.shader.RhiMeshPipeline;
import combatant.client.render.engine.rhi.shader.SampledTextureBinding;
import combatant.client.render.engine.rhi.shader.ShaderResourceKind;
import combatant.client.render.engine.rhi.shader.ShaderResourceLayout;
import combatant.client.render.engine.rhi.shader.ShaderResourceSlot;
import combatant.client.render.engine.rhi.shader.StorageAccess;
import combatant.client.render.engine.text.GlyphFont;
import combatant.client.render.engine.text.TextRenderSystem;
import combatant.client.render.engine.ui.material.UiSurfaceMaterialSpec.Mode;
import combatant.client.render.engine.uniform.MeshBuilder;
import combatant.client.render.engine.uniform.impl.MsdfTextUniforms;
import combatant.client.render.engine.uniform.impl.UIBatchUniforms;
import combatant.client.render.engine.uniform.impl.UiClipUniforms;
import combatant.client.render.engine.uniform.impl.UiGlassFrameUniforms;
import combatant.client.render.engine.vertex.CombatantVertexFormats;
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
final class UiNativeClip {
    private static final int BATCH_SLOT = 0;
    private static final int IMAGE_SLOT = 1;
    private static final int TABLE_SLOT = 2;
    private static final int RANGE_SLOT = 3;
    private static final int FAMILY_UNIFORM_SLOT = 4;
    private static final int MATERIAL_MICRO_SLOT = 5;
    private static final int MATERIAL_COLOR_SLOT = 6;
    private static final int CLIMATE_FIELD_SLOT = 5;
    private static final int CLIMATE_BACKDROP_SLOT = 6;

    private enum ExtraUniform { NONE, MSDF, GLASS_FRAME }
    private enum TextureInputs { NONE, IMAGE, MATERIAL_PAIR, CLIMATE_PAIR }

    private enum Family {
        TEXTURED("textured", "textured", UiTexturePipelines.UI_TEXTURED,
                VertexLayoutSpec.of("ui-native-clip-textured", CombatantVertexFormats.POS2_TEXTURE_COLOR,
                        PrimitiveTopology.TRIANGLES), AdvancedCullMode.BACK, TextureInputs.IMAGE, ExtraUniform.NONE),
        TEXTURED_SHAPE("textured_shape", "textured_shape", UiTexturePipelines.UI_TEXTURED_SHAPE_BATCH,
                VertexLayoutSpec.of("ui-native-clip-textured-shape", CombatantVertexFormats.POS2_TEXTURE_LOCAL_COLOR_RECT_PARAMS,
                        PrimitiveTopology.TRIANGLES), AdvancedCullMode.BACK, TextureInputs.IMAGE, ExtraUniform.NONE),
        SHAPE("shape", "shape", UiGeometryPipelines.UI_SHAPE_BATCH,
                VertexLayoutSpec.of("ui-native-clip-shape", CombatantVertexFormats.POS2_LOCAL_COLOR_RECT_PARAMS3,
                        PrimitiveTopology.TRIANGLES), AdvancedCullMode.BACK, TextureInputs.NONE, ExtraUniform.NONE),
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
        CLIMATE_PRIMITIVE("climate_primitive", "material_primitive", UiMaterialPipelines.UI_MATERIAL_CLIMATE_BATCH,
                VertexLayoutSpec.of("ui-native-clip-material-primitive", CombatantVertexFormats.POS2_LOCAL_COLOR_RECT_PARAMS10,
                        PrimitiveTopology.TRIANGLES), AdvancedCullMode.NONE, TextureInputs.CLIMATE_PAIR, ExtraUniform.GLASS_FRAME),
        BITMAP_TEXT("text_bitmap", "textured", UiTextPipelines.UI_TEXT_FAST,
                VertexLayoutSpec.of("ui-native-clip-textured", CombatantVertexFormats.POS2_TEXTURE_COLOR,
                        PrimitiveTopology.TRIANGLES), AdvancedCullMode.BACK, TextureInputs.IMAGE, ExtraUniform.NONE),
        MASK_TEXT("text_mask", "textured", UiTextPipelines.UI_TEXT_MASK_FAST,
                VertexLayoutSpec.of("ui-native-clip-textured", CombatantVertexFormats.POS2_TEXTURE_COLOR,
                        PrimitiveTopology.TRIANGLES), AdvancedCullMode.BACK, TextureInputs.IMAGE, ExtraUniform.NONE),
        MSDF_TEXT("text_msdf", "textured", UiTextPipelines.UI_TEXT_MSDF_FAST,
                VertexLayoutSpec.of("ui-native-clip-textured", CombatantVertexFormats.POS2_TEXTURE_COLOR,
                        PrimitiveTopology.TRIANGLES), AdvancedCullMode.BACK, TextureInputs.IMAGE, ExtraUniform.MSDF),
        OUTLINE_TEXT("text_outline", "text_outline", UiTextPipelines.UI_TEXT_OUTLINE_FAST,
                VertexLayoutSpec.of("ui-native-clip-outline", CombatantVertexFormats.POS2_TEXTURE_COLOR_RECT_PARAMS,
                        PrimitiveTopology.TRIANGLES), AdvancedCullMode.BACK, TextureInputs.IMAGE, ExtraUniform.NONE);

        final RenderPipeline base;
        final TextureInputs textureInputs;
        final ExtraUniform extraUniform;
        final MeshPipelineDescriptor storage;
        final MeshPipelineDescriptor sampled;

        Family(String name, String vertex, RenderPipeline base, VertexLayoutSpec layout,
               AdvancedCullMode cull, TextureInputs textureInputs, ExtraUniform extraUniform) {
            this.base = base;
            this.textureInputs = textureInputs;
            this.extraUniform = extraUniform;
            this.storage = descriptor(name, vertex, layout, cull, textureInputs, extraUniform, true);
            this.sampled = descriptor(name, vertex, layout, cull, textureInputs, extraUniform, false);
        }
    }

    private static final Matrix4f PROJECTION_SCRATCH = new Matrix4f();

    private UiNativeClip() {}

    static boolean draw(CombatantRhi rhi, MeshBuilder mesh, GpuTextureView color, GpuTextureView underlay,
                        GpuTextureView image, GpuSampler sampler, UiClipSnapshot clip) {
        ArrayList<RhiGraphicsCommand> commands = new ArrayList<>(2);
        if (!append(Family.TEXTURED, rhi, mesh, color, underlay, image, null, sampler, clip, GlobalScissorState.snapshot(),
                null, null, null, commands, commands)) return false;
        try {
            rhi.drawMeshes(commands);
        } finally {
            for (RhiGraphicsCommand command : commands) command.mesh().close();
        }
        return true;
    }

    /** Lowers supported batch families without submitting or crossing capture barriers. */
    static boolean appendBatch(CombatantRhi rhi, DrawBatch batch, GpuTextureView color, GpuTextureView underlay,
                               GlobalScissorState.Snapshot appliedScissor,
                               List<RhiGraphicsCommand> primary, List<RhiGraphicsCommand> replays) {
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
                batch.clipSnapshot, appliedScissor, batch.materialMode, null, null, primary, replays);
    }

    /** The caller owns the ordered snapshot and field; this method records but never captures or submits. */
    static boolean appendClimate(CombatantRhi rhi, DrawBatch batch, GpuTextureView color, GpuTextureView underlay,
                                 GpuTextureView field, GpuTextureView backdrop, GpuSampler sampler,
                                 GlobalScissorState.Snapshot appliedScissor,
                                 List<RhiGraphicsCommand> primary, List<RhiGraphicsCommand> replays) {
        if (batch.type != UiBatchDescriptors.CLIMATE_PRIMITIVE) return false;
        return append(Family.CLIMATE_PRIMITIVE, rhi, batch.mesh, color, underlay, field, backdrop, sampler,
                batch.clipSnapshot, appliedScissor, null, null, null, primary, replays);
    }

    /** Only ordinary screen/UI glyphs are admitted; glass/world passes retain their own contracts. */
    static boolean appendText(CombatantRhi rhi, TextBatch batch, GpuTextureView color, GpuTextureView underlay,
                              GlobalScissorState.Snapshot appliedScissor,
                              List<RhiGraphicsCommand> primary, List<RhiGraphicsCommand> replays) {
        if (batch.liquidGlass || batch.font == null || batch.placement == null || !batch.placement.screenLike()) return false;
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
        if (!append(family, rhi, batch.mesh, color, underlay, atlas.getTextureView(), null, atlas.getSampler(),
                batch.clipSnapshot, appliedScissor, null, batch.font, batch.label, primary, replays)) return false;
        TextRenderSystem.noteGlyphMeshUpload(batch.font, batch.mesh, batch.placement);
        return true;
    }

    /** Appends a complete primary/replay pair; ownership transfers to the destination stream. */
    private static boolean append(Family family, CombatantRhi rhi, MeshBuilder mesh, GpuTextureView color, GpuTextureView underlay,
                          GpuTextureView image, GpuTextureView backdrop, GpuSampler sampler, UiClipSnapshot clip,
                          GlobalScissorState.Snapshot appliedScissor, Mode materialMode, GlyphFont font, String label,
                          List<RhiGraphicsCommand> primary, List<RhiGraphicsCommand> replays) {
        ViewportContext viewport = ViewportContext.current();
        if (UiSceneResources.sharesTexture(color, underlay)) underlay = null;
        if (rhi == null || clip == null || !clip.usesAnalyticPipeline()
                || viewport == null || viewport.projectionMatrix() == null || RenderState.rendering3D
                || (family.textureInputs == TextureInputs.IMAGE && (image == null || sampler == null))
                || (family.textureInputs == TextureInputs.MATERIAL_PAIR && UiPbrTextureSets.directory(materialMode) == null)
                || (family.textureInputs == TextureInputs.CLIMATE_PAIR && (image == null || backdrop == null || sampler == null
                        || UiSceneResources.sharesTexture(image, backdrop)
                        || UiSceneResources.sharesTexture(color, backdrop) || UiSceneResources.sharesTexture(underlay, backdrop)))
                || mesh == null || mesh.getIndicesCount() <= 0 || !mesh.isCompatibleWith(family.base)
                || !MeshRenderer.copyProjection(PROJECTION_SCRATCH).equals(viewport.projectionMatrix(), 0.0f)
                || !compatibleTarget(color, viewport, image)
                || (underlay != null && !compatibleTarget(underlay, viewport, image))) return false;
        if (family.textureInputs == TextureInputs.CLIMATE_PAIR
                && (backdrop.getWidth(0) != color.getWidth(0) || backdrop.getHeight(0) != color.getHeight(0))) return false;

        RhiCapabilities caps = rhi.capabilities();
        boolean vulkan = caps.backendName() != null && caps.backendName().toLowerCase(Locale.ROOT).contains("vulkan");
        // Sampled variants use explicit GLSL 4.20 binding qualifiers; SSBO variants require 4.30.
        if (!vulkan && !glslAtLeast(caps.glslVersion(), 420)) return false;
        AdvancedShaderBackend backend = rhi.advancedShaders();
        if (backend == AdvancedShaderBackend.UNSUPPORTED) return false;
        var pipelines = rhi.resources().nativeMeshPipelines();
        boolean storageShader = caps.shaderStorageBuffers() && (vulkan || glslAtLeast(caps.glslVersion(), 430));
        RhiMeshPipeline storagePipeline = storageShader ? pipelines.acquire(backend, family.storage) : null;
        RhiMeshPipeline pipeline;
        ReadOnlyTableArena.Slice table;
        if (storagePipeline == null) {
            pipeline = pipelines.acquire(backend, family.sampled);
            if (pipeline == null) return false;
            table = UiClipRecords.uploadCached(rhi, ReadOnlyTableArena.Preference.SAMPLED_TEXTURE, clip);
        } else {
            table = UiClipRecords.uploadCached(rhi, ReadOnlyTableArena.Preference.AUTO, clip);
            pipeline = table.transport() == ReadOnlyTableArena.Transport.STORAGE_BUFFER
                    ? storagePipeline : pipelines.acquire(backend, family.sampled);
            if (pipeline == null) return false;
        }

        UIBatchUniforms.update(viewport.framebufferWidth(), viewport.framebufferHeight());
        NativeUniformBinding batch = new NativeUniformBinding(BATCH_SLOT, UIBatchUniforms.get());
        NativeUniformBinding range = table.transport() == ReadOnlyTableArena.Transport.SAMPLED_TEXTURE
                ? UiClipUniforms.writeSampledRange(RANGE_SLOT, table) : null;
        NativeUniformBinding extra = switch (family.extraUniform) {
            case NONE -> null;
            case MSDF -> {
                MsdfTextUniforms.update(font.getPxRange(), font.getAtlasWidth(), font.getAtlasHeight());
                yield new NativeUniformBinding(FAMILY_UNIFORM_SLOT, MsdfTextUniforms.get());
            }
            case GLASS_FRAME -> new NativeUniformBinding(FAMILY_UNIFORM_SLOT,
                    UiGlassFrameUniforms.update(Minecraft.getInstance(),
                            viewport.framebufferWidth(), viewport.framebufferHeight()));
        };
        List<NativeUniformBinding> uniforms = extra != null
                ? (range != null ? List.of(batch, range, extra) : List.of(batch, extra))
                : (range != null ? List.of(batch, range) : List.of(batch));
        List<ReadOnlyTableBinding> tables = List.of(new ReadOnlyTableBinding(TABLE_SLOT, table));
        List<SampledTextureBinding> textures;
        switch (family.textureInputs) {
            case NONE -> textures = List.of();
            case IMAGE -> textures = List.of(new SampledTextureBinding(IMAGE_SLOT, image, sampler));
            case MATERIAL_PAIR -> {
                // The resource set owns both textures. Record the same borrowed pair for both targets.
                UiPbrTextureSets.Binding material = UiPbrTextureSets.resolve(materialMode);
                if (!compatibleTarget(color, viewport, material.view())
                        || !compatibleTarget(color, viewport, material.colorView())
                        || (underlay != null && (!compatibleTarget(underlay, viewport, material.view())
                        || !compatibleTarget(underlay, viewport, material.colorView())))) return false;
                textures = List.of(new SampledTextureBinding(MATERIAL_MICRO_SLOT, material.view(), material.sampler()),
                        new SampledTextureBinding(MATERIAL_COLOR_SLOT, material.colorView(), material.sampler()));
            }
            case CLIMATE_PAIR -> textures = List.of(new SampledTextureBinding(CLIMATE_FIELD_SLOT, image, sampler),
                    new SampledTextureBinding(CLIMATE_BACKDROP_SLOT, backdrop, sampler));
            default -> throw new IllegalStateException("Unsupported texture inputs: " + family.textureInputs);
        }
        NativeDrawScissor scissor = nativeScissor(appliedScissor, color.getHeight(0));

        GpuMeshHandle uploaded = rhi.dynamicMeshes().upload(mesh);
        try {
            String drawLabel = label != null ? label : pipeline.label();
            PatchDrawCommand main = command(drawLabel, pipeline, uploaded, color, textures, uniforms, tables, scissor);
            PatchDrawCommand replay = underlay == null || underlay == color ? null
                    : command(drawLabel + " [UI underlay]", pipeline, uploaded, underlay, textures, uniforms, tables, scissor);
            primary.add(main);
            if (replay != null) replays.add(replay);
            uploaded = null;
        } finally {
            if (uploaded != null) uploaded.close();
        }
        return true;
    }

    private static boolean compatibleTarget(GpuTextureView target, ViewportContext viewport, GpuTextureView image) {
        return target != null && (image == null || target.texture() != image.texture())
                && target.texture().getFormat() == GpuFormat.RGBA8_UNORM
                && (!(target.texture() instanceof IMsaaTexture msaa) || msaa.combatant$getSamples() == 1)
                && target.getWidth(0) == viewport.framebufferWidth()
                && target.getHeight(0) == viewport.framebufferHeight();
    }

    static NativeDrawScissor nativeScissor(GlobalScissorState.Snapshot snapshot, int height) {
        if (snapshot == null) return null;
        // Global scissor is already in framebuffer bottom-left coordinates.
        return new NativeDrawScissor(snapshot.x(), height - snapshot.y() - snapshot.height(),
                snapshot.width(), snapshot.height());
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
                                            List<SampledTextureBinding> textures, List<NativeUniformBinding> uniforms,
                                            List<ReadOnlyTableBinding> tables, NativeDrawScissor scissor) {
        return new PatchDrawCommand(label, pipeline, List.of(target), null, mesh,
                List.of(), textures, List.of(), List.of(), null, 0L, 1, 20, uniforms, tables, scissor, 1);
    }

    private static MeshPipelineDescriptor descriptor(String name, String vertex, VertexLayoutSpec layout, AdvancedCullMode cull,
                                                     TextureInputs textureInputs, ExtraUniform extraUniform, boolean storage) {
        ArrayList<ShaderResourceSlot> slots = new ArrayList<>(6);
        slots.add(slot(BATCH_SLOT, ShaderResourceKind.UNIFORM_BUFFER));
        if (textureInputs == TextureInputs.IMAGE) slots.add(slot(IMAGE_SLOT, ShaderResourceKind.SAMPLED_TEXTURE));
        slots.add(slot(TABLE_SLOT, storage ? ShaderResourceKind.STORAGE_BUFFER : ShaderResourceKind.SAMPLED_TEXTURE));
        if (!storage) slots.add(slot(RANGE_SLOT, ShaderResourceKind.UNIFORM_BUFFER));
        if (extraUniform != ExtraUniform.NONE) slots.add(slot(FAMILY_UNIFORM_SLOT, ShaderResourceKind.UNIFORM_BUFFER));
        if (textureInputs == TextureInputs.MATERIAL_PAIR) {
            slots.add(slot(MATERIAL_MICRO_SLOT, ShaderResourceKind.SAMPLED_TEXTURE));
            slots.add(slot(MATERIAL_COLOR_SLOT, ShaderResourceKind.SAMPLED_TEXTURE));
        }
        if (textureInputs == TextureInputs.CLIMATE_PAIR) {
            slots.add(slot(CLIMATE_FIELD_SLOT, ShaderResourceKind.SAMPLED_TEXTURE));
            slots.add(slot(CLIMATE_BACKDROP_SLOT, ShaderResourceKind.SAMPLED_TEXTURE));
        }
        String transport = storage ? "storage" : "sampled";
        return new MeshPipelineDescriptor("UI " + name + " " + transport + " clip",
                shader("clip_" + vertex + ".vert"), shader("clip_" + name + "_" + transport + ".frag"),
                layout, new ShaderResourceLayout(slots), AdvancedBlendMode.ALPHA, AdvancedDepthMode.DISABLED, cull,
                List.of(GpuFormat.RGBA8_UNORM), null, 1);
    }

    private static ShaderResourceSlot slot(int binding, ShaderResourceKind kind) {
        return new ShaderResourceSlot(binding, kind, StorageAccess.READ_ONLY);
    }

    private static Identifier shader(String path) {
        return Identifier.fromNamespaceAndPath("combatant", "shaders/ui/native/" + path);
    }
}
