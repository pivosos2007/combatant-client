/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.hud.presentation;

import combatant.client.events.impl.RenderPrewarmCollectEvent;
import combatant.client.features.gui.hud.BaseHudElement;
import combatant.client.features.gui.hud.script.HudScriptLayouts;
import combatant.client.features.gui.preview.api.PreviewCatalog;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.text.TextRenderer;
import combatant.client.runtime.error.ErrorHandler;
import combatant.client.runtime.error.FailureIsolation;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Presentation shell for HUD elements: render hooks, input hooks, preview state and isolation. */
public abstract class RenderableHudElement extends BaseHudElement {

    private boolean previewEnabled;

    protected RenderableHudElement() {
        super();
    }

    protected RenderableHudElement(String id, String title, boolean defaultEnabled) {
        super(id, title, defaultEnabled);
    }

    protected RenderableHudElement(String id, String title, String description, boolean defaultEnabled) {
        super(id, title, description, defaultEnabled);
    }

    @Override
    public boolean supportsPreview() {
        return previewDefinition() != null;
    }

    @Override
    public boolean isEnabled() {
        return super.isEnabled() || previewEnabled;
    }

    /**
     * Lets an element finish a closing transition after its enabled value becomes false.
     * Disabled elements remain skipped by default.
     */
    public boolean shouldRenderWhenDisabled() {
        return false;
    }

    public void setPreviewEnabled(boolean value) {
        previewEnabled = value;
    }

    public int getRenderOrder() {
        return 0;
    }

    public final void tickSafely() {
        if (!ErrorHandler.canRun(this)) return;
        try (HudScriptLayouts.OwnerScope ignored = HudScriptLayouts.ownerScope(this)) {
            onTick();
        } catch (RuntimeException failure) {
            FailureIsolation.reportComponent(this, HudElementText.title(this), "tick", failure);
        }
    }

    public void collectRenderPrewarm(RenderPrewarmCollectEvent event) {
        if (event == null) return;
        event.font("Inter", 400)
                .font("Inter", 700)
                .font("Inter", 500)
                .font("Onest", 500)
                .font("Onest", 400)
                .font("Onest", 700)
                .font("Montserrat", 500)
                .font("Montserrat", 700)
                .font("Comfortaa", 400)
                .font("Icons", 400)
                .font("IconsNur", 400)
                .font("WeatherIcons", 400)
                .font("MediaPlayer", 400);
    }

    public void renderEngine(UiDrawContext renderer,
                             TextRenderer textRenderer,
                             GuiGraphicsExtractor ctx,
                             float tickDelta,
                             int screenW,
                             int screenH) {
    }

    public final void renderEngineSafely(UiDrawContext renderer,
                                         TextRenderer textRenderer,
                                         GuiGraphicsExtractor ctx,
                                         float tickDelta,
                                         int screenW,
                                         int screenH) {
        if (!ErrorHandler.canRun(this)) return;
        try (HudScriptLayouts.OwnerScope ignored = HudScriptLayouts.ownerScope(this)) {
            renderEngine(renderer, textRenderer, ctx, tickDelta, screenW, screenH);
        } catch (RuntimeException failure) {
            FailureIsolation.reportComponent(this, HudElementText.title(this), "render", failure);
        }
    }

    public void renderEngineForeground(UiDrawContext renderer,
                                       TextRenderer textRenderer,
                                       GuiGraphicsExtractor ctx,
                                       float tickDelta,
                                       int screenW,
                                       int screenH) {
    }

    public final void renderEngineForegroundSafely(UiDrawContext renderer,
                                                   TextRenderer textRenderer,
                                                   GuiGraphicsExtractor ctx,
                                                   float tickDelta,
                                                   int screenW,
                                                   int screenH) {
        if (!ErrorHandler.canRun(this)) return;
        try (HudScriptLayouts.OwnerScope ignored = HudScriptLayouts.ownerScope(this)) {
            renderEngineForeground(renderer, textRenderer, ctx, tickDelta, screenW, screenH);
        } catch (RuntimeException failure) {
            FailureIsolation.reportComponent(this, HudElementText.title(this), "render foreground", failure);
        }
    }

    /**
     * Records native GUI glyphs after Combatant's deferred HUD batches have been
     * inserted into the vanilla GUI stream. This is intended for content which
     * must use Minecraft's font renderer while still appearing above engine
     * backgrounds, blur and shadows.
     */
    public void renderNativeHudOverlay(GuiGraphicsExtractor ctx,
                                       int screenW,
                                       int screenH) {
    }

    public final void renderNativeHudOverlaySafely(GuiGraphicsExtractor ctx, int screenW, int screenH) {
        if (!ErrorHandler.canRun(this)) return;
        try (HudScriptLayouts.OwnerScope ignored = HudScriptLayouts.ownerScope(this)) {
            renderNativeHudOverlay(ctx, screenW, screenH);
        } catch (RuntimeException failure) {
            FailureIsolation.reportComponent(this, HudElementText.title(this), "native overlay", failure);
        }
    }

    /** Optional, explicitly supported sample presentation using the production painter. */
    public PreviewCatalog.Definition<?, ?> previewDefinition() {
        return null;
    }

    public boolean usesEngineRenderer() {
        return false;
    }

    public boolean isMouseOverInteractive(float mx, float my) {
        return false;
    }

    public final boolean isMouseOverInteractiveSafely(float mx, float my) {
        if (!ErrorHandler.canRun(this)) return false;
        try (HudScriptLayouts.OwnerScope ignored = HudScriptLayouts.ownerScope(this)) {
            return isMouseOverInteractive(mx, my);
        } catch (RuntimeException failure) {
            FailureIsolation.reportComponent(this, HudElementText.title(this), "hit test", failure);
            return false;
        }
    }

    public boolean onMouseClicked(float mx, float my, int button) {
        return false;
    }

    public final boolean mouseClickedSafely(float mx, float my, int button) {
        if (!ErrorHandler.canRun(this)) return false;
        try (HudScriptLayouts.OwnerScope ignored = HudScriptLayouts.ownerScope(this)) {
            return onMouseClicked(mx, my, button);
        } catch (RuntimeException failure) {
            FailureIsolation.reportComponent(this, HudElementText.title(this), "mouse click", failure);
            return false;
        }
    }
}
