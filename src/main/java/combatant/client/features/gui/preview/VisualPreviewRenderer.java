/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.preview;

import combatant.client.features.gui.clickgui.util.ClickGuiHintOverlay;
import combatant.client.features.gui.clickgui.util.ClickGuiI18n;
import combatant.client.features.gui.hud.HudRenderUtil;
import combatant.client.features.gui.preview.api.PreviewFrame;
import combatant.client.features.gui.preview.render.VisualPreviewBackgroundRenderer;
import combatant.client.features.theme.Theme;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.core.RenderPhase;
import combatant.client.render.engine.core.RenderPhaseScope;
import combatant.client.render.engine.core.ViewportContext;
import combatant.client.render.engine.math.HudScale;
import combatant.client.render.engine.renderer.ui.UiDeferredScheduler;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.draw.LayoutRender2D;
import combatant.client.render.engine.renderer.ui.primitive.UiRectComponent;
import combatant.client.render.engine.text.BuiltinFontCatalog;
import combatant.client.render.helpers.SystemCursor;
import combatant.client.util.FastFps;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

public enum VisualPreviewRenderer {
    ;

    public static void renderTopLayer(GuiGraphicsExtractor context, float tickDelta) {
        VisualPreviewScreen screen = VisualPreviewRuntime.activeScreen();
        if (screen == null || context == null
                || screen.provider().requiresWorld() && !WorldRequiredVisualPreview.available()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getWindow() == null) return;
        screen.updateFrameState();

        float width = Math.max(1.0f, HudScale.virtualWidth(mc.getWindow().getWidth(), mc.getWindow().getHeight()));
        float height = Math.max(1.0f, HudScale.virtualHeight(mc.getWindow().getWidth(), mc.getWindow().getHeight()));
        float settingsReserve = screen.settingsVisible() ? Math.min(430.0f, width * 0.38f) : 20.0f;
        float subjectX = 24.0f + screen.provider().leftPanelWidth(width);
        float subjectY = 42.0f;
        float subjectW = Math.max(1.0f, width - subjectX - settingsReserve);
        float subjectH = Math.max(1.0f, height - subjectY - 42.0f);
        VisualPreviewSceneContext scene = new VisualPreviewSceneContext(
                mc, screen, width, height, subjectX, subjectY, subjectW, subjectH, tickDelta
        );

        CombatantRenderSystem.ensureFrameContext();
        ViewportContext.beginUnscaledLogical(context);
        try (RenderPhaseScope ignored = CombatantRenderSystem.phase(RenderPhase.SCREEN_TOP, "visual_preview")) {
            SystemCursor.beginFrame(context);
            try {
                renderBackgroundBase(width, height);
                UiDeferredScheduler.deferAction(() -> {
                    if (VisualPreviewRuntime.activeScreen() == screen)
                        VisualPreviewBackgroundRenderer.render(scene);
                });
                renderBackgroundShade(width, height);
                UiDeferredScheduler.deferAction(() -> {
                    if (VisualPreviewRuntime.activeScreen() != screen
                            || screen.provider().requiresWorld() && !WorldRequiredVisualPreview.available()) return;
                    boolean worldAvailable = mc.player != null && mc.level != null;
                    try (PreviewFrame.Scope ignoredFrame = PreviewFrame.enter(
                            new PreviewFrame(PreviewFrame.Mode.SAMPLE, worldAvailable,
                                    screen.provider().id(), java.util.Map.of()))) {
                        screen.provider().renderSubject(scene);
                    }
                });
                renderChrome(scene);
            } finally {
                SystemCursor.endFrame();
            }
        } finally {
            ViewportContext.end(context);
        }
    }

    private static void renderBackgroundBase(float width, float height) {
        UiDrawContext renderer = CombatantRenderSystem.ui().drawContext();
        renderer.beginLayer();
        int base = HudRenderUtil.mixColor(Theme.theme().windowBg() | 0xFF000000, 0xFF000000, 0.20f);
        int lift = HudRenderUtil.mixColor(Theme.theme().windowHeader() | 0xFF000000, Theme.theme().accent() | 0xFF000000, 0.12f);
        CombatantRenderSystem.ui().drawContext().submit(UiRectComponent.fill(0.0, 0.0, width, height,
                lift, base, HudRenderUtil.mixColor(base, 0xFF000000, 0.45f), base));
        renderer.endLayer();
    }

    private static void renderBackgroundShade(float width, float height) {
        UiDrawContext renderer = CombatantRenderSystem.ui().drawContext();
        renderer.beginLayer();
        CombatantRenderSystem.ui().drawContext().submit(UiRectComponent.fill(0.0, 0.0, width, height,
                0x1804080D, 0x0804080D, 0x4002060B, 0x2A02060B));
        renderer.endLayer();
    }

    private static void renderChrome(VisualPreviewSceneContext scene) {
        UiDrawContext renderer = CombatantRenderSystem.ui().drawContext();
        renderer.beginLayer();
        float scale = Math.max(0.85f, Math.min(1.35f, scene.height() / 720.0f));
        float titleSize = 13.0f * scale;

        if (scene.screen().provider().showSceneTitle()) {
            LayoutRender2D.drawText(
                    BuiltinFontCatalog.ONEST_MEDIUM.renderer(),
                    scene.screen().provider().title() + " | " + Math.max(0, FastFps.getFps()) + " FPS",
                    20.0f * scale,
                    17.0f * scale,
                    titleSize,
                    Theme.theme().textPrimary() | 0xFF000000,
                    false
            );
        }
        scene.screen().provider().renderOverlay(scene, renderer);
        scene.screen().renderSettings(scene.width(), scene.height());
        renderHints(scene);
        renderer.endLayer();
    }

    private static void renderHints(VisualPreviewSceneContext scene) {
        float hintX = scene.screen().provider().leftPanelWidth(scene.width()) > 0 ? scene.subjectX() : 0;
        float hintW = hintX > 0 ? scene.subjectWidth() : scene.width();
        String settings = scene.screen().settingsVisible()
                ? hint("settings.hide", "Alt+S - hide settings")
                : hint("settings.show", "Alt+S - show settings");
        String reset = hint("reset", "R - reset view");
        String back = hint("back", "Esc - back to ClickGui");
        VisualPreviewInteractionProfile profile = scene.screen().provider().interactionProfile();
        if (scene.screen().provider().controlMode() == VisualPreviewControlMode.HAND_VIEW) {
            ClickGuiHintOverlay.renderBottomLeft(
                    hintX, 0.0f, hintW, scene.height(), 2.0f, 1.0f,
                    hint("hand.orbit", "LMB/RMB - orbit camera"),
                    hint("hand.rotate_subject", "MMB - rotate subject"),
                    hint("hand.distance", "Wheel - camera distance"),
                    reset,
                    settings,
                    back
            );
        } else if (profile.equals(VisualPreviewInteractionProfile.FIXED)) {
            ClickGuiHintOverlay.renderBottomLeft(
                    hintX, 0.0f, hintW, scene.height(), 2.0f, 1.0f,
                    hint("fixed", "Fixed camera for ViewModel positioning"),
                    settings,
                    back
            );
        } else if (profile.cameraMode() == VisualPreviewCameraMode.FREE_FLY) {
            ClickGuiHintOverlay.renderBottomLeft(
                    hintX, 0.0f, hintW, scene.height(), 2.0f, 1.0f,
                    hint("free_look", "LMB/RMB - look around"),
                    hint("free_fly", "WASD/Space/Shift - fly"),
                    hint("free_speed", "Wheel - flight speed"),
                    reset,
                    settings,
                    back
            );
        } else if (profile.middleSubjectDrag()) {
            ClickGuiHintOverlay.renderBottomLeft(
                    hintX, 0.0f, hintW, scene.height(), 2.0f, 1.0f,
                    hint("object.orbit", "LMB/RMB - orbit camera"),
                    hint("object.rotate_middle", "MMB - rotate subject"),
                    hint("object.distance", "Wheel - camera distance"),
                    reset,
                    settings,
                    back
            );
        } else {
            ClickGuiHintOverlay.renderBottomLeft(
                    hintX, 0.0f, hintW, scene.height(), 2.0f, 1.0f,
                    hint("object.rotate", "LMB - rotate subject"),
                    hint("object.zoom", "Wheel - zoom subject"),
                    reset,
                    settings,
                    back
            );
        }
    }

    private static String hint(String suffix, String fallback) {
        return ClickGuiI18n.tr("clickgui.hints.visual_preview." + suffix, fallback);
    }
}
