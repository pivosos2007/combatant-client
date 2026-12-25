/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.postprocess.effects;

import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.pipeline.postprocess.ScreenEffectPipelines;
import combatant.client.render.engine.postprocess.PostProcessManager;
import combatant.client.render.engine.renderer.FullScreenRenderer;
import combatant.client.render.engine.uniform.impl.PostProcessUniforms;

public final class KillBlur {
    private KillBlur() {}

    public static boolean render(GpuTextureView source, GpuTextureView destination, float strength) {
        if (source == null || destination == null || source == destination || strength <= .001f) return false;
        PostProcessUniforms.update(Math.min(1f, Math.max(0f, strength)), 0f, 0f, 0f);
        FullScreenRenderer.begin("Combatant Kill Blur")
                .attachment(destination)
                .pipeline(ScreenEffectPipelines.KILL_BLUR)
                .uniform("PostProcess", PostProcessUniforms.get())
                .sampler("u_Texture", source, PostProcessManager.getSampler())
                .end();
        return true;
    }
}
