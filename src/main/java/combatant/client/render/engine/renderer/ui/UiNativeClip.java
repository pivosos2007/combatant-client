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
import combatant.client.render.engine.pipeline.ui.UiTexturePipelines;
import combatant.client.render.engine.pipeline.ui.UiTextPipelines;
import combatant.client.render.engine.renderer.MeshRenderer;
import combatant.client.render.engine.renderer.ui.batch.UiBatchDescriptors;
import combatant.client.render.engine.renderer.ui.clip.UiClipRecords;
import combatant.client.render.engine.renderer.ui.clip.UiClipSnapshot;
import combatant.client.render.engine.renderer.ui.clip.UiMsaaClipLayer;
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
import combatant.client.render.engine.uniform.MeshBuilder;
import combatant.client.render.engine.uniform.impl.MsdfTextUniforms;
import combatant.client.render.engine.uniform.impl.UIBatchUniforms;
import combatant.client.render.engine.uniform.impl.UiClipUniforms;
import combatant.client.render.engine.vertex.CombatantVertexFormats;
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
    private static final int MSDF_SLOT = 4;

    private enum Family {
        TEXTURED("textured", "textured", UiTexturePipelines.UI_TEXTURED,
                VertexLayoutSpec.of("ui-native-clip-textured", CombatantVertexFormats.POS2_TEXTURE_COLOR,
                        PrimitiveTopology.TRIANGLES), AdvancedCullMode.BACK, true, false),
        SHAPE("shape", "shape", UiGeometryPipelines.UI_SHAPE_BATCH,
                VertexLayoutSpec.of("ui-native-clip-shape", CombatantVertexFormats.POS2_LOCAL_COLOR_RECT_PARAMS3,
                        PrimitiveTopology.TRIANGLES), AdvancedCullMode.BACK, false, false),
        PATH("path", "path", UiGeometryPipelines.UI_PATH_BATCH,
                VertexLayoutSpec.of("ui-native-clip-path", CombatantVertexFormats.POS2_COLOR_PARAMS,
                        PrimitiveTopology.TRIANGLES), AdvancedCullMode.NONE, false, false),
        BITMAP_TEXT("text_bitmap", "textured", UiTextPipelines.UI_TEXT_FAST,
                VertexLayoutSpec.of("ui-native-clip-textured", CombatantVertexFormats.POS2_TEXTURE_COLOR,
                        PrimitiveTopology.TRIANGLES), AdvancedCullMode.BACK, true, false),
        MASK_TEXT("text_mask", "textured", UiTextPipelines.UI_TEXT_MASK_FAST,
                VertexLayoutSpec.of("ui-native-clip-textured", CombatantVertexFormats.POS2_TEXTURE_COLOR,
                        PrimitiveTopology.TRIANGLES), AdvancedCullMode.BACK, true, false),
        MSDF_TEXT("text_msdf", "textured", UiTextPipelines.UI_TEXT_MSDF_FAST,
                VertexLayoutSpec.of("ui-native-clip-textured", CombatantVertexFormats.POS2_TEXTURE_COLOR,
                        PrimitiveTopology.TRIANGLES), AdvancedCullMode.BACK, true, true),
        OUTLINE_TEXT("text_outline", "text_outline", UiTextPipelines.UI_TEXT_OUTLINE_FAST,
                VertexLayoutSpec.of("ui-native-clip-outline", CombatantVertexFormats.POS2_TEXTURE_COLOR_RECT_PARAMS,
                        PrimitiveTopology.TRIANGLES), AdvancedCullMode.BACK, true, false);

        final RenderPipeline base;
        final boolean textured;
        final boolean msdf;
        final MeshPipelineDescriptor storage;
        final MeshPipelineDescriptor sampled;

        Family(String name, String vertex, RenderPipeline base, VertexLayoutSpec layout,
               AdvancedCullMode cull, boolean textured, boolean msdf) {
            this.base = base;
            this.textured = textured;
            this.msdf = msdf;
            this.storage = descriptor(name, vertex, layout, cull, textured, msdf, true);
            this.sampled = descriptor(name, vertex, layout, cull, textured, msdf, false);
        }
    }

    private static final Matrix4f PROJECTION_SCRATCH = new Matrix4f();

    private UiNativeClip() {}

    static boolean draw(CombatantRhi rhi, MeshBuilder mesh, GpuTextureView color, GpuTextureView underlay,
                        GpuTextureView image, GpuSampler sampler, UiClipSnapshot clip) {
        ArrayList<RhiGraphicsCommand> commands = new ArrayList<>(2);
        if (!append(Family.TEXTURED, rhi, mesh, color, underlay, image, sampler, clip, GlobalScissorState.snapshot(),
                null, null, commands, commands)) return false;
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
        else if (batch.type == UiBatchDescriptors.SHAPE) family = Family.SHAPE;
        else if (batch.type == UiBatchDescriptors.PATH) family = Family.PATH;
        else return false;
        return append(family, rhi, batch.mesh, color, underlay,
                family.textured ? batch.view : null, family.textured ? batch.sampler : null,
                batch.clipSnapshot, appliedScissor, null, null, primary, replays);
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
        if (family != Family.OUTLINE_TEXT && family.msdf != batch.font.isMsdf()) return false;
        var atlas = TextRenderSystem.resolvedGlyphTexture(batch.font);
        if (atlas == null) return false;
        if (!append(family, rhi, batch.mesh, color, underlay, atlas.getTextureView(), atlas.getSampler(),
                batch.clipSnapshot, appliedScissor, batch.font, batch.label, primary, replays)) return false;
        TextRenderSystem.noteGlyphMeshUpload(batch.font, batch.mesh, batch.placement);
        return true;
    }

    /** Appends a complete primary/replay pair; ownership transfers to the destination stream. */
    private static boolean append(Family family, CombatantRhi rhi, MeshBuilder mesh, GpuTextureView color, GpuTextureView underlay,
                          GpuTextureView image, GpuSampler sampler, UiClipSnapshot clip,
                          GlobalScissorState.Snapshot appliedScissor, GlyphFont font, String label,
                          List<RhiGraphicsCommand> primary, List<RhiGraphicsCommand> replays) {
        ViewportContext viewport = ViewportContext.current();
        if (rhi == null || clip == null || !clip.usesAnalyticPipeline()
                || viewport == null || viewport.projectionMatrix() == null || RenderState.rendering3D
                || UiMsaaClipLayer.active() || rhi.shapeClip().isActive()
                || (family.textured && (image == null || sampler == null))
                || mesh == null || mesh.getIndicesCount() <= 0 || !mesh.isCompatibleWith(family.base)
                || !MeshRenderer.copyProjection(PROJECTION_SCRATCH).equals(viewport.projectionMatrix(), 0.0f)
                || !compatibleTarget(color, viewport, image)
                || (underlay != null && !compatibleTarget(underlay, viewport, image))) return false;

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
        List<NativeUniformBinding> uniforms;
        if (family.msdf) {
            MsdfTextUniforms.update(font.getPxRange(), font.getAtlasWidth(), font.getAtlasHeight());
            NativeUniformBinding msdf = new NativeUniformBinding(MSDF_SLOT, MsdfTextUniforms.get());
            uniforms = range != null ? List.of(batch, range, msdf) : List.of(batch, msdf);
        } else {
            uniforms = range != null ? List.of(batch, range) : List.of(batch);
        }
        List<ReadOnlyTableBinding> tables = List.of(new ReadOnlyTableBinding(TABLE_SLOT, table));
        List<SampledTextureBinding> textures = family.textured
                ? List.of(new SampledTextureBinding(IMAGE_SLOT, image, sampler)) : List.of();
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
                                                     boolean textured, boolean msdf, boolean storage) {
        ArrayList<ShaderResourceSlot> slots = new ArrayList<>(5);
        slots.add(slot(BATCH_SLOT, ShaderResourceKind.UNIFORM_BUFFER));
        if (textured) slots.add(slot(IMAGE_SLOT, ShaderResourceKind.SAMPLED_TEXTURE));
        slots.add(slot(TABLE_SLOT, storage ? ShaderResourceKind.STORAGE_BUFFER : ShaderResourceKind.SAMPLED_TEXTURE));
        if (!storage) slots.add(slot(RANGE_SLOT, ShaderResourceKind.UNIFORM_BUFFER));
        if (msdf) slots.add(slot(MSDF_SLOT, ShaderResourceKind.UNIFORM_BUFFER));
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
