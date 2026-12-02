/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.theme;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.renderpearl.api.GpuFormat;
import combatant.client.features.gui.clickgui.ClickGuiRenderer;
import combatant.client.features.gui.clickgui.ClickGuiScreen;
import combatant.client.features.gui.clickgui.ClickGuiPickerScreen;
import combatant.client.mixininterface.IMsaaTexture;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.core.RenderPhase;
import combatant.client.render.engine.core.RenderPhaseScope;
import combatant.client.render.engine.pipeline.postprocess.ScreenEffectPipelines;
import combatant.client.render.engine.postprocess.PostProcessManager;
import combatant.client.render.engine.renderer.FullScreenRenderer;
import combatant.client.render.engine.rhi.resource.TransientTargetDescriptor;
import combatant.client.render.engine.uniform.impl.ThemeShockwaveUniforms;
import combatant.client.runtime.RuntimeGate;
import combatant.client.util.logging.DebugLog;
import combatant.client.util.screen.ClientScreen;
import java.util.Arrays;

// TODO: Preserve existing visual effects; reuse shared animation math where equivalent and expose only presentation hooks needed by component styles.
public final class ThemeShockwaveRenderer {
    private static final float[] IMPULSES = new float[ThemeWave.MAX_IMPULSES * 4];

    private ThemeShockwaveRenderer() {}

    /** Runs after GUI replay; the color source is a distinct, frame-owned snapshot. */
    public static void render(RenderTarget target) {
        if (!RuntimeGate.canRunRender() || !ClickGuiRenderer.isGuiSessionActive()
                || !(ClientScreen.current() instanceof ClickGuiScreen
                || ClientScreen.current() instanceof ClickGuiPickerScreen)
                || CombatantRenderSystem.currentContext() == null || target == null) return;

        var impulses = Themes.shockwaveImpulses();
        if (impulses.isEmpty()) return;
        var destination = target.getColorTextureView();
        if (destination == null || destination.texture() == null) return;
        GpuFormat format = destination.texture().getFormat();
        if (format != GpuFormat.RGBA8_UNORM && format != GpuFormat.RGBA16_FLOAT) return;
        int width = destination.getWidth(0), height = destination.getHeight(0);
        if (width <= 0 || height <= 0) return;

        Arrays.fill(IMPULSES, 0f);
        int index = 0;
        for (var impulse : impulses) {
            IMPULSES[index++] = impulse.x();
            IMPULSES[index++] = 1f - impulse.y();
            IMPULSES[index++] = impulse.radius();
            IMPULSES[index++] = impulse.aspect();
        }

        try (RenderPhaseScope ignored = CombatantRenderSystem.phase(RenderPhase.NONE, "2d:theme_shockwave")) {
            var snapshot = CombatantRenderSystem.resources().frameTransient(new TransientTargetDescriptor(
                    "theme-shockwave-source", width, height, false, format, 1,
                    TransientTargetDescriptor.Lifetime.FRAME, "ThemeShockwave"));
            if (snapshot == null || snapshot.getColorTextureView() == null) return;
            var source = snapshot.getColorTextureView();
            if (source.texture() == destination.texture()) return;
            if (destination.texture() instanceof IMsaaTexture msaa && msaa.combatant$isMsaa()) {
                if (!CombatantRenderSystem.rhi().msaa().resolve(target, snapshot, true, false)) return;
            } else {
                PostProcessManager.copy(destination, source);
            }
            FullScreenRenderer.begin("Combatant Theme Shockwave")
                    .attachment(destination)
                    .pipeline(format == GpuFormat.RGBA16_FLOAT
                            ? ScreenEffectPipelines.THEME_SHOCKWAVE_HDR : ScreenEffectPipelines.THEME_SHOCKWAVE)
                    .uniform("ThemeShockwave", ThemeShockwaveUniforms.upload(IMPULSES))
                    .sampler("u_Texture", source, PostProcessManager.getSampler())
                    .end();
        } catch (RuntimeException | LinkageError failure) {
            DebugLog.warnOnce("theme.shockwave.render", "[Theme] Shockwave pass unavailable: %s", failure.toString());
        }
    }
}
