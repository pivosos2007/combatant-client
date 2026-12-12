/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.pipeline.ui.UiTextPipelines;
import combatant.client.render.engine.rhi.pipeline.VertexLayoutSpec;
import combatant.client.render.engine.rhi.resource.ReadOnlyTableArena;
import combatant.client.render.engine.rhi.scissor.GlobalScissorState;
import combatant.client.render.engine.rhi.shader.AdvancedBlendMode;
import combatant.client.render.engine.rhi.shader.AdvancedCullMode;
import combatant.client.render.engine.rhi.shader.AdvancedDepthMode;
import combatant.client.render.engine.rhi.shader.MeshPipelineDescriptor;
import combatant.client.render.engine.rhi.shader.NativeUniformBinding;
import combatant.client.render.engine.rhi.shader.ReadOnlyTableBinding;
import combatant.client.render.engine.rhi.shader.SampledTextureBinding;
import combatant.client.render.engine.rhi.shader.ShaderResourceKind;
import combatant.client.render.engine.rhi.shader.ShaderResourceLayout;
import combatant.client.render.engine.rhi.shader.ShaderResourceSlot;
import combatant.client.render.engine.rhi.shader.StorageAccess;
import combatant.client.render.engine.shader.CombatantShaderSources;
import combatant.client.render.engine.text.TextRenderSystem;
import combatant.client.render.engine.uniform.impl.MsdfTextUniforms;
import combatant.client.render.engine.uniform.impl.UIBatchUniforms;
import combatant.client.render.engine.uniform.impl.UiClipUniforms;
import combatant.client.render.engine.uniform.impl.UiGlassFrameUniforms;
import combatant.client.render.engine.vertex.CombatantVertexFormats;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;

/** Prepared glass-text resource lowering. Capture, blur, glyph shaping and atlas lifetime
 * remain owned by the existing ordered UI/text paths; this stage only records a draw pair.
 */
final class UiNativeGlassText {
    private static final int BATCH = 0, GLYPH = 1, CLIP = 2, RANGE = 3;
    private static final int MSDF = 4, BLUR = 5, SCENE = 6, MATERIAL = 7;

    enum Mode {
        DEFAULT("glass", UiTextPipelines.UI_TEXT_MSDF_GLASS_FAST, false, true),
        BLEND("glass_blend", UiTextPipelines.UI_TEXT_MSDF_GLASS_BLEND_FAST, true, true),
        NEGATIVE("glass_negative", UiTextPipelines.UI_TEXT_MSDF_GLASS_NEGATIVE_FAST, true, false),
        MONOCHROME("glass_monochrome", UiTextPipelines.UI_TEXT_MSDF_GLASS_MONOCHROME_FAST, true, false),
        MONO_NEGATIVE("glass_mono_negative", UiTextPipelines.UI_TEXT_MSDF_GLASS_MONO_NEGATIVE_FAST, true, false),
        DUOTONE("glass_duotone", UiTextPipelines.UI_TEXT_MSDF_GLASS_DUOTONE_FAST, true, false),
        SOLARIZE("glass_solarize", UiTextPipelines.UI_TEXT_MSDF_GLASS_SOLARIZE_FAST, true, false);

        final RenderPipeline base;
        final boolean scene;
        final MeshPipelineDescriptor storage;
        final MeshPipelineDescriptor sampled;
        private UiNativeSurfaceEffects.Variants effectVariants;

        Mode(String material, RenderPipeline base, boolean scene, boolean uniform) {
            this.base = base;
            this.scene = scene;
            storage = UiNativeGlassText.descriptor(material, scene, uniform, true);
            sampled = UiNativeGlassText.descriptor(material, scene, uniform, false);
        }

        UiNativeSurfaceEffects.Variants effectVariants() {
            if (effectVariants == null) effectVariants = new UiNativeSurfaceEffects.Variants(storage, sampled,
                    CombatantShaderSources.SurfaceOutput.COLOR);
            return effectVariants;
        }

        static Mode resolve(RenderPipeline pipeline, boolean blend) {
            if (blend) return BLEND; // same override as appendLiquidGlassBlendGlyphMeshCommand
            for (Mode mode : VALUES) if (mode != BLEND && mode.base == pipeline) return mode;
            return null;
        }
        private static final Mode[] VALUES = values();
    }

    private UiNativeGlassText() {}

    /** Called only after scene/blur preparation. No capture, submission or extra glyph upload. */
    static boolean append(UiCaptureDrawStream stream, TextBatch batch,
                          GpuTextureView color, GpuTextureView replay,
                          GpuTextureView scene, GpuSampler sceneSampler,
                          GpuTextureView blur, GpuSampler blurSampler) {
        if (!batch.liquidGlass || !batch.clipSnapshot.usesAnalyticPipeline()
                || batch.font == null || !batch.font.isMsdf() || batch.placement == null
                || !batch.placement.screenLike() || batch.mesh == null) return false;
        Mode mode = Mode.resolve(batch.pipeline, batch.backdropBlend != null);
        if (mode == null || !batch.mesh.isCompatibleWith(mode.base)) return false;
        var scissor = GlobalScissorState.snapshot();
        var viewport = UiNativeClip.compatibleViewport();
        if (viewport == null || !UiPassCompiler.matchesScissor(batch.scissorSnapshot, scissor)) return false;
        if (UiSceneResources.sharesTexture(color, replay)) replay = null;
        if (!UiNativeClip.compatibleTarget(color, viewport, null)
                || (replay != null && !UiNativeClip.compatibleTarget(replay, viewport, null))) return false;
        var atlas = TextRenderSystem.resolvedGlyphTexture(batch.font);
        if (atlas == null || !reads(color, replay, atlas.getTextureView())
                || !UiNativeClip.singleSample(atlas.getTextureView()) || !reads(color, replay, blur)
                || !rgba8(blur) || blurSampler == null
                || (mode.scene && (!reads(color, replay, scene) || !rgba8(scene) || sceneSampler == null
                        || scene.getWidth(0) != color.getWidth(0) || scene.getHeight(0) != color.getHeight(0)))) return false;
        GpuSampler glyphSampler = mode == Mode.BLEND ? atlas.getSampler()
                : RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
        if (glyphSampler == null) return false;
        if (batch.mesh.isBuilding()) batch.mesh.end();
        if (batch.mesh.getIndicesCount() <= 0) return false;

        var rhi = CombatantRenderSystem.rhi();
        UiNativeSurfaceEffects.Admission effectAdmission = null;
        UiNativeClip.Admission admission;
        if (batch.effectChain.active()) {
            effectAdmission = UiNativeSurfaceEffects.admit(rhi, batch.clipSnapshot, batch.effectChain, mode.effectVariants());
            if (effectAdmission == null) return false;
            admission = effectAdmission.clip();
        } else {
            admission = UiNativeClip.admit(rhi, batch.clipSnapshot, mode.storage, mode.sampled);
        }
        if (admission == null) return false;
        var table = admission.table();
        UIBatchUniforms.update(viewport.framebufferWidth(), viewport.framebufferHeight());
        MsdfTextUniforms.update(batch.font.getPxRange(), batch.font.getAtlasWidth(), batch.font.getAtlasHeight());
        var uniforms = new ArrayList<NativeUniformBinding>(4);
        uniforms.add(new NativeUniformBinding(BATCH, UIBatchUniforms.get()));
        uniforms.add(new NativeUniformBinding(MSDF, MsdfTextUniforms.get()));
        if (table.transport() == ReadOnlyTableArena.Transport.SAMPLED_TEXTURE)
            uniforms.add(UiClipUniforms.writeSampledRange(RANGE, table));
        if (mode == Mode.DEFAULT) uniforms.add(new NativeUniformBinding(MATERIAL,
                UiGlassFrameUniforms.update(Minecraft.getInstance(), viewport.framebufferWidth(), viewport.framebufferHeight())));
        else if (mode == Mode.BLEND) uniforms.add(new NativeUniformBinding(MATERIAL,
                TextRenderSystem.uploadUiBlend(batch.backdropBlend)));
        var glyph = new SampledTextureBinding(GLYPH, atlas.getTextureView(), glyphSampler);
        var blurred = new SampledTextureBinding(BLUR, blur, blurSampler);
        var textures = mode.scene ? List.of(glyph, blurred, new SampledTextureBinding(SCENE, scene, sceneSampler))
                : List.of(glyph, blurred);
        List<ReadOnlyTableBinding> tables = List.of(new ReadOnlyTableBinding(CLIP, table));
        List<NativeUniformBinding> boundUniforms = uniforms;
        if (effectAdmission != null) {
            var prepared = UiNativeSurfaceEffects.bind(batch.effectChain, viewport, effectAdmission.responseTable(), uniforms, tables);
            boundUniforms = prepared.uniforms();
            tables = prepared.tables();
        }
        stream.prepareNative();
        if (!UiNativeClip.appendPair(rhi, batch.mesh, color, replay, admission.pipeline(), textures, boundUniforms, tables,
                scissor, batch.label, " [UI underlay]", stream.primary(), stream.replays())) return false;
        TextRenderSystem.noteGlyphMeshUpload(batch.font, batch.mesh, batch.placement);
        return true;
    }

    private static boolean rgba8(GpuTextureView view) {
        return UiNativeClip.singleSample(view) && view.texture().getFormat() == GpuFormat.RGBA8_UNORM;
    }

    private static boolean reads(GpuTextureView color, GpuTextureView replay, GpuTextureView view) {
        return UiSceneResources.canSample(color, view) && (replay == null || UiSceneResources.canSample(replay, view));
    }

    private static MeshPipelineDescriptor descriptor(String material, boolean scene, boolean uniform, boolean storage) {
        var slots = new ArrayList<ShaderResourceSlot>(8);
        slots.add(slot(BATCH, ShaderResourceKind.UNIFORM_BUFFER));
        slots.add(slot(GLYPH, ShaderResourceKind.SAMPLED_TEXTURE));
        slots.add(slot(CLIP, storage ? ShaderResourceKind.STORAGE_BUFFER : ShaderResourceKind.SAMPLED_TEXTURE));
        if (!storage) slots.add(slot(RANGE, ShaderResourceKind.UNIFORM_BUFFER));
        slots.add(slot(MSDF, ShaderResourceKind.UNIFORM_BUFFER));
        slots.add(slot(BLUR, ShaderResourceKind.SAMPLED_TEXTURE));
        if (scene) slots.add(slot(SCENE, ShaderResourceKind.SAMPLED_TEXTURE));
        if (uniform) slots.add(slot(MATERIAL, ShaderResourceKind.UNIFORM_BUFFER));
        Identifier vertex = Identifier.fromNamespaceAndPath("combatant", "shaders/ui/native/clip_textured.vert");
        Identifier fragment = Identifier.fromNamespaceAndPath("combatant", "shaders/ui/text/text_msdf_" + material + ".frag");
        return new MeshPipelineDescriptor("UI text " + material + (storage ? " storage clip" : " sampled clip"),
                vertex, CombatantShaderSources.nativeClipVariantId(fragment, storage),
                VertexLayoutSpec.of("ui-native-clip-textured", CombatantVertexFormats.POS2_TEXTURE_COLOR, PrimitiveTopology.TRIANGLES),
                new ShaderResourceLayout(slots), AdvancedBlendMode.ALPHA, AdvancedDepthMode.DISABLED,
                AdvancedCullMode.BACK, List.of(GpuFormat.RGBA8_UNORM), null, 1);
    }

    private static ShaderResourceSlot slot(int binding, ShaderResourceKind kind) {
        return new ShaderResourceSlot(binding, kind, StorageAccess.READ_ONLY);
    }
}
