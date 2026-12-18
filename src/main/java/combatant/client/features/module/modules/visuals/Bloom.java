/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;

import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.config.values.NumberValue;
import combatant.client.config.values.RGBColorValue;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.features.module.Modules;
import combatant.client.render.engine.hdr.HdrScene;
import combatant.client.render.engine.pipeline.postprocess.ScreenEffectPipelines;
import combatant.client.render.engine.postprocess.PostProcessExecutionContext;
import combatant.client.render.engine.postprocess.PostProcessManager;
import combatant.client.render.engine.postprocess.PostProcessPass;
import combatant.client.render.engine.renderer.FullScreenRenderer;
import combatant.client.render.engine.uniform.impl.BloomUniforms;
import net.minecraft.client.Minecraft;

import java.util.List;

/** Single-pass Karis-averaged soft-knee bloom post-process module. */
@ModuleInfo(id = "bloom", displayName = "Bloom", category = ModuleCategory.VISUALS, subcategory = ModuleSubcategory.COSMETIC,
        description = "module.bloom.description")
public final class Bloom extends Module implements PostProcessPass, PostProcessManager.Owner {

    private final Minecraft mc = Minecraft.getInstance();

    private final NumberValue<Float> threshold = num("bloomThreshold", "threshold", 0.78f, 0.1f, 2.0f);
    private final NumberValue<Float> intensity = num("bloomIntensity", "intensity", 0.45f, 0.0f, 2.5f);
    private final NumberValue<Float> radius = num("bloomRadius", "radius", 2.0f, 0.5f, 6.0f);
    private final NumberValue<Float> softKnee = num("bloomSoftKnee", "soft_knee", 0.5f, 0.0f, 1.0f);
    private final RGBColorValue tint = colorNoAlpha("bloomTint", "tint", "#FFFFFF");

    @Override
    public List<PostProcessPass> postProcessPasses() {
        return List.of(this);
    }

    public static boolean isActiveStatic() {
        Bloom module = Modules.get(Bloom.class);
        return module != null && module.isActive();
    }

    @Override
    public boolean isActive() {
        return isEnabled() && intensity.get() > 0.0001f
                && mc != null && mc.player != null && mc.level != null;
    }

    @Override
    public int getPriority() {
        return 4;
    }

    @Override
    public Phase getPhase() {
        return Phase.POST_HAND;
    }

    @Override
    public boolean render(PostProcessExecutionContext execution) {
        if (execution == null || execution.context() == null || !isActive()) return false;
        GpuTextureView src = execution.source();
        GpuTextureView dst = execution.destination();
        if (src == null || dst == null) return false;

        FullScreenRenderer.ensureInit();

        var context = execution.context();
        int w = context.width();
        int h = context.height();
        float invW = w > 0 ? 1.0f / w : 0.0f;
        float invH = h > 0 ? 1.0f / h : 0.0f;
        boolean hdrScene = HdrScene.active() && context.mainFramebuffer() == HdrScene.target();

        int argb = tint.getArgb();
        float tintR = ((argb >> 16) & 0xFF) / 255.0f;
        float tintG = ((argb >> 8) & 0xFF) / 255.0f;
        float tintB = (argb & 0xFF) / 255.0f;

        BloomUniforms.update(
                invW, invH, radius.get(), threshold.get(),
                tintR, tintG, tintB, intensity.get(),
                softKnee.get(), hdrScene);

        var pipeline = hdrScene ? ScreenEffectPipelines.BLOOM_COMPOSITE_HDR : ScreenEffectPipelines.BLOOM_COMPOSITE;
        FullScreenRenderer.begin("Combatant Bloom")
                .attachment(dst)
                .pipeline(pipeline)
                .uniform("BloomComposite", BloomUniforms.get())
                .sampler("u_Texture", src, PostProcessManager.getSampler())
                .end();
        return true;
    }
}
