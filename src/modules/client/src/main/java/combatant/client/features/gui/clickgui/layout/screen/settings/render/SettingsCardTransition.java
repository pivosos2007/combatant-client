/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.layout.screen.settings.render;

import combatant.client.runtime.animation.easing.Easing;
import combatant.client.runtime.animation.interpolation.ScalarInterpolation;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.renderer.ui.draw.LayoutRender2D;

// TODO: Express current settings card enter/exit/property motion through shared component transitions; retain the current curve and input lifecycle.
/**
 * Card-local transition used when switching Settings sections.
 *
 * Keep this restrained. The previous blur/bloom arrival made every
 * card briefly read as a separate floating layer and exaggerated viewport clip
 * boundaries. Cards now keep most of their opacity and only settle the final
 * alpha during a short section transition.
 */
public enum SettingsCardTransition {
    ;

    private static float progress = 1.0f;

    public static SectionScope push(float sectionProgress) {
        float previous = progress;
        progress = ScalarInterpolation.clampUnitIeee(sectionProgress);
        return new SectionScope(previous);
    }

    public static CardScope beginCard() {
        float alpha = arrivalAlpha(progress);
        double previousRendererAlpha = CombatantRenderSystem.ui().drawContext().colorOpacity();
        float previousGuiAlpha = LayoutRender2D.getRenderAlphaMultiplier();
        CombatantRenderSystem.ui().drawContext().colorOpacity(previousRendererAlpha * alpha);
        LayoutRender2D.setRenderAlphaMultiplier(previousGuiAlpha * alpha);
        return new CardScope(previousRendererAlpha, previousGuiAlpha);
    }

    private static float arrivalAlpha(float p) {
        return 0.92f + 0.08f * Easing.OUT_CUBIC.applyClampedIeee(ScalarInterpolation.clampUnitIeee(p));
    }

    public static final class SectionScope implements AutoCloseable {
        private final float previous;
        private boolean closed;

        private SectionScope(float previous) {
            this.previous = previous;
        }

        @Override
        public void close() {
            if (closed) return;
            closed = true;
            progress = previous;
        }
    }

    public static final class CardScope implements AutoCloseable {
        private final double previousRendererAlpha;
        private final float previousGuiAlpha;
        private boolean closed;

        private CardScope(double previousRendererAlpha, float previousGuiAlpha) {
            this.previousRendererAlpha = previousRendererAlpha;
            this.previousGuiAlpha = previousGuiAlpha;
        }

        @Override
        public void close() {
            if (closed) return;
            closed = true;
            LayoutRender2D.restoreRenderAlphaMultiplier(previousGuiAlpha);
            CombatantRenderSystem.ui().drawContext().colorOpacity(previousRendererAlpha);
        }
    }
}
