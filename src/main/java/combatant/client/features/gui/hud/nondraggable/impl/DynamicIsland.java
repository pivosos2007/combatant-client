/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.hud.nondraggable.impl;

import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.RGBColorValue;
import combatant.client.features.gui.hud.AbstractHudElement;
import combatant.client.features.gui.hud.HudElementRegister;
import combatant.client.features.gui.hud.HudRenderUtil;
import combatant.client.features.gui.hud.MediaProgressSlider;
import combatant.client.features.gui.hud.script.HudScriptLayouts;
import combatant.client.features.gui.workspace.ClickGuiIslandSections;
import combatant.client.features.gui.workspace.GuiWorkspaceScreen;
import combatant.client.mixins.accessors.BossHealthOverlayAccessor;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.core.RenderPhase;
import combatant.client.render.engine.core.RenderPhaseScope;
import combatant.client.render.engine.core.ViewportContext;
import combatant.client.render.engine.math.HudScale;
import combatant.client.render.engine.renderer.FullScreenRenderer;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.primitive.UiGlowComponent;
import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.render.UiProjectionMode;
import combatant.client.render.engine.renderer.ui.runtime.render.UiRenderContext;
import combatant.client.render.engine.renderer.ui.runtime.script.CachedUiScriptRuntime;
import combatant.client.render.engine.renderer.ui.runtime.script.UiBoundsPatchSet;
import combatant.client.render.engine.renderer.ui.runtime.script.UiScriptColor;
import combatant.client.render.engine.renderer.ui.runtime.script.UiScriptModule;
import combatant.client.render.engine.renderer.ui.runtime.script.UiScriptModuleHandle;
import combatant.client.render.engine.renderer.ui.runtime.script.UiScriptPatchSet;
import combatant.client.render.engine.renderer.ui.runtime.script.UiScriptProps;
import combatant.client.render.engine.text.BuiltinFontCatalog;
import combatant.client.render.engine.text.TextRenderer;
import combatant.client.runtime.RuntimeGate;
import combatant.client.runtime.animation.easing.Easing;
import combatant.client.runtime.animation.interpolation.ScalarInterpolation;
import combatant.client.util.FastFps;
import combatant.client.util.media.MediaSessionService;
import combatant.client.util.media.RepeatMode;
import combatant.client.util.pvp.PvpState;
import combatant.client.util.resources.asset.UiScriptAsset;
import combatant.client.util.screen.ClientScreen;
import combatant.client.util.text.FastFormat;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.BossHealthOverlay;
import net.minecraft.client.gui.components.LerpingBossEvent;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;

import static combatant.client.features.theme.Theme.theme;

@HudElementRegister(order = 60)
@UiScriptAsset("combatant:modules/hud/static/dynamic_island")
public final class DynamicIsland extends AbstractHudElement {
    public static final DynamicIsland INSTANCE = new DynamicIsland();
    private static final float TOP_Y = 18f;
    private static final float CLOSED_HEIGHT = 35f;
    private static final float EXPANDED_HEIGHT = 98f;
    private static final float CLOSED_RADIUS = 17f;
    private static final float EXPANDED_RADIUS = 20f;

    private static final float TIME_WIDTH = 74f;
    private static final float PVP_MIN_WIDTH = 68f;
    private static final float PVP_MAX_WIDTH = 96f;
    private static final float MUSIC_EXPANDED_WIDTH = 338f;

    private static final float CONTEXT_GAP = 7f;
    private static final float CONTEXT_CHIP_H = 20f;
    private static final float CONTEXT_CHIP_Y = 7.5f;
    private static final float TIME_CONTEXT_WIDTH = 57f;
    private static final float PVP_CONTEXT_WIDTH = 46f;

    private static final float COMPACT_ART = 22f;
    private static final float COMPACT_GAP = 9f;
    private static final float COMPACT_WAVE_W = 15f;
    private static final float EXPANDED_PAD_X = 13f;
    private static final float PROGRESS_H = 5f;
    private static final float PROGRESS_Y = 52f;
    private static final float CONTROL_SIZE = 27f;
    private static final float CONTROL_GAP = 7f;
    private static final float CONTROL_ROW_GAP_Y = -5f;

    private static final float SHADOW_BLUR_CLOSED = 9f;
    private static final float SHADOW_BLUR_EXPANDED = 11f;

    private static final int ICON_PAUSE = 0xEA02;
    private static final int ICON_PLAY = 0xEA03;
    private static final int ICON_PREV = 0xEA04;
    private static final int ICON_NEXT = 0xEA05;
    private static final int ICON_SHUFFLE = 0xEA06;
    private static final int STATUS_PVP = 0xFFFF6368;
    private static final int PROGRESS_BG = 0x2AFFFFFF;
    private static final String SHADOW_COLOR = "#FF000000";
    private static final String TEXT_PRIMARY_FALLBACK = "#FFFFFFFF";
    private static final List<Float> WAVE_STOP_POSITIONS = List.of(0f, 0.55f, 1f);
    private static final float WAVE_WIDTH = 2.5f;
    private static final float WAVE_GAP = 5f;
    private static final float WAVE_GROUP_WIDTH = 12.5f;
    private static final float WAVE_GRADIENT_CENTER_FRACTION = 0.38f;
    private static final float WAVE_GRADIENT_RADIUS_X = 8.5f;
    private static final float WAVE_GRADIENT_RADIUS_Y = 9f;
    private static final float WAVE_CENTER_Y = 17.5f;
    private static final float WAVE_X_INSET = 26f;

    private final Minecraft mc = Minecraft.getInstance();
    private final MediaSessionService mediaService = MediaSessionService.get();
    private final BooleanValue syncTheme =
            bool("dynamic_island_sync_theme", true);
    private final RGBColorValue accentColor =
            visibleWhen(colorNoAlpha("dynamic_island_accent", "#6E8DFF"), () -> !this.syncTheme.get());
    private final RGBColorValue textColor =
            visibleWhen(colorNoAlpha("dynamic_island_text", "#F5F7FA"), () -> !this.syncTheme.get());
    private final RGBColorValue mutedColor =
            visibleWhen(colorNoAlpha("dynamic_island_muted", "#A9B1BC"), () -> !this.syncTheme.get());

    private final UiScriptModuleHandle moduleHandle = HudScriptLayouts.handle(DynamicIsland.class);
    private final CachedUiScriptRuntime scriptRuntime = new CachedUiScriptRuntime(HudScriptLayouts.runtimeReporter());

    private float visibilityAnim;
    private float expandAnim;
    private float contentAlpha = 1f;
    private float mainWidthAnim = -1f;
    private float heightAnim = -1f;
    private float mainCenterAnim = -1f;
    private float mainYAnim = -1f;
    private float radiusAnim = -1f;
    private float leftContextWidthAnim;
    private float rightContextWidthAnim;
    private boolean expanded;
    private String titleScrollKey = "";
    private long titleScrollStartMs;

    private IslandMode currentTargetMode = IslandMode.TIME;
    private IslandMode contentMode = IslandMode.TIME;
    private MediaSessionService.Snapshot currentSnapshot =
            MediaSessionService.Snapshot.empty(MediaSessionService.isMediaAvailable());

    private float shuffleX;
    private float shuffleY;
    private float prevX;
    private float prevY;
    private float playX;
    private float playY;
    private float nextX;
    private float nextY;
    private float repeatX;
    private float repeatY;
    private float controlSize;
    private float shuffleHover;
    private float prevHover;
    private float playHover;
    private float nextHover;
    private float repeatHover;
    private float shufflePress;
    private float prevPress;
    private float playPress;
    private float nextPress;
    private float repeatPress;
    private float progressHover;
    private float progressPress;
    private float progressX;
    private float progressY;
    private float progressW;
    private float mainBodyX;
    private float mainBodyY;
    private float mainBodyW;
    private float mainBodyH;

    private ClickGuiIslandSections.Geometry clickGuiGeometry;
    private float clickGuiActiveXAnim;
    private float clickGuiActiveWidthAnim;
    private float clickGuiActiveHoverAnim;
    private boolean clickGuiAnimInit;

    private int uiAccent;
    private int uiAccentSoft;
    private int uiTextPrimary;
    private int uiTextSecondary;
    private int uiTextMuted;

    private byte[] paletteArtworkRef;
    private int paletteArtworkLength = -1;
    private int paletteArtworkHash;
    private int[] wavePaletteColors = new int[3];
    private boolean paletteFallback;
    private int paletteFallbackAccent;
    private int paletteFallbackSoft;

    private DynamicIsland() {
        super("dynamic_island", "Dynamic Island", "hud.static.dynamic_island.description", true);
    }

    public static boolean shouldRenderInScreenOverlay(Screen screen) {
        if (INSTANCE == null) return false;
        if (screen instanceof GuiWorkspaceScreen) return INSTANCE.isEnabled();
        return INSTANCE.isScreenOverlayAllowed(screen);
    }

    public static void renderScreenOverlay(GuiGraphicsExtractor ctx, float tickDelta) {
        INSTANCE.renderScreenOverlayInternal(ctx, tickDelta);
    }

    private static void putControlBounds(UiBoundsPatchSet patches,
                                         String key,
                                         float x,
                                         float y,
                                         float size,
                                         float press) {
        float down = clamp01(press);
        float haloSize = size * (1.0f - 0.055f * down);
        float haloOffset = (size - haloSize) * 0.5f;
        float iconScale = 1.0f - 0.08f * down;
        float iconW = size * iconScale;
        float iconH = Math.max(0.0f, (size - 4.0f) * iconScale);
        putBounds(patches, key + ":hover", x - 1.0f + haloOffset, y - 1.0f + haloOffset, haloSize + 2.0f, haloSize + 2.0f);
        putBounds(patches, key, x + (size - iconW) * 0.5f, y + 4.0f + ((size - 4.0f) - iconH) * 0.5f, iconW, iconH);
        putBounds(patches, key + ":active", x + size * 0.43f, y + size - 2.5f, size * 0.14f, 1.5f);
    }

    private static void putSvgControlBounds(UiBoundsPatchSet patches,
                                            String key,
                                            float x,
                                            float y,
                                            float size,
                                            float press) {
        float down = clamp01(press);
        float haloSize = size * (1.0f - 0.055f * down);
        float haloOffset = (size - haloSize) * 0.5f;
        float iconSize = Math.max(0.0f, size * 0.70f * (1.0f - 0.08f * down));
        putBounds(patches, key + ":hover", x - 1.0f + haloOffset, y - 1.0f + haloOffset, haloSize + 2.0f, haloSize + 2.0f);
        putBounds(patches, key, x + (size - iconSize) * 0.5f, y + (size - iconSize) * 0.5f, iconSize, iconSize);
        putBounds(patches, key + ":active", x + size * 0.43f, y + size - 2.5f, size * 0.14f, 1.5f);
    }

    private static void putBounds(UiBoundsPatchSet patches,
                                  String key,
                                  float x,
                                  float y,
                                  float width,
                                  float height) {
        patches.put(key, x, y, width, height);
    }

    private static void patchControl(UiScriptPatchSet patches,
                                     String key,
                                     String icon,
                                     String iconColor,
                                     String phosphor,
                                     float expandedAlpha,
                                     float hover,
                                     float press,
                                     boolean active) {
        patchText(patches, key, icon, scaleHexAlpha(iconColor, expandedAlpha));
        float focus = Math.max(0.0f, hover) + Math.max(0.0f, press) * 0.65f;
        patchShape(patches, key,
                "textGlowWidth", 1.5f + Math.min(1.0f, focus) * 0.7f,
                "textGlowStrength", (0.12f + Math.min(1.0f, focus) * 0.24f) * expandedAlpha,
                "textGlowColor", scaleHexAlpha(phosphor, expandedAlpha));
        patchShape(patches, key + ":hover", "fill", scaleHexAlpha(phosphor, focus * 0.13f * expandedAlpha));
        patchShape(patches, key + ":hover", "color", scaleHexAlpha(phosphor, focus * 0.13f * expandedAlpha));
        patchShape(patches, key + ":active", "fill", scaleHexAlpha(phosphor, active ? 0.92f * expandedAlpha : 0.0f));
    }

    private static void patchSvgControl(UiScriptPatchSet patches,
                                        String key,
                                        String asset,
                                        String iconColor,
                                        String phosphor,
                                        float expandedAlpha,
                                        float hover,
                                        float press,
                                        boolean active) {
        patchImage(patches, key, asset, scaleHexAlpha(iconColor, expandedAlpha));
        float focus = Math.max(0.0f, hover) + Math.max(0.0f, press) * 0.65f;
        patchShape(patches, key + ":hover", "fill", scaleHexAlpha(phosphor, focus * 0.13f * expandedAlpha));
        patchShape(patches, key + ":hover", "color", scaleHexAlpha(phosphor, focus * 0.13f * expandedAlpha));
        patchShape(patches, key + ":active", "fill", scaleHexAlpha(phosphor, active ? 0.92f * expandedAlpha : 0.0f));
    }

    private static void patchText(UiScriptPatchSet patches,
                                  String key,
                                  String text,
                                  String color) {
        patches.text(key, text, color);
    }

    private static void patchPhosphorText(UiScriptPatchSet patches,
                                          String key,
                                          String text,
                                          String color,
                                          String glowColor,
                                          float glowWidth,
                                          float glowStrength) {
        patches.text(key, text, color);
        patches.props(key,
                "textGlowColor", glowColor,
                "textGlowWidth", glowWidth,
                "textGlowStrength", glowStrength);
    }

    private static void patchClippedText(UiScriptPatchSet patches,
                                         String key,
                                         float measuredWidth,
                                         float boxWidth,
                                         float scrollTime,
                                         float delay,
                                         float speed,
                                         float fadeWidth) {
        patches.clippedText(key, measuredWidth, boxWidth, scrollTime, delay, speed, fadeWidth);
    }

    private static void patchImage(UiScriptPatchSet patches,
                                   String key,
                                   String asset,
                                   String tint) {
        patches.image(key, asset, tint);
    }

    private static void patchShape(UiScriptPatchSet patches,
                                   String key,
                                   Object... pairs) {
        patches.props(key, pairs);
    }

    private static void patchShape(UiScriptPatchSet patches,
                                   String key,
                                   String prop,
                                   Object value) {
        patches.put(key, prop, value);
    }

    private static void patchShape(UiScriptPatchSet patches,
                                   String key,
                                   String propA,
                                   Object valueA,
                                   String propB,
                                   Object valueB) {
        patches.put(key, propA, valueA, propB, valueB);
    }

    private static String stringProp(UiScriptProps props, String key, String fallback) {
        return props.string(key, fallback);
    }

    private static float numberProp(UiScriptProps props, String key, float fallback) {
        return props.number(key, fallback);
    }

    private static boolean boolProp(UiScriptProps props, String key, boolean fallback) {
        return props.bool(key, fallback);
    }

    private static float mapNumber(Map<?, ?> map, String key, float fallback) {
        if (map == null || key == null) return fallback;
        Object value = map.get(key);
        return value instanceof Number number ? number.floatValue() : fallback;
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }

    private static float clamp01(float value) {
        return Math.max(0.0f, Math.min(1.0f, value));
    }

    private static String scaleHexAlpha(String hex, float amount) {
        return UiScriptColor.alpha(hex, amount);
    }

    private static String repeatSvg(MediaSessionService.Snapshot snapshot) {
        if (snapshot == null || !snapshot.supportsRepeat()) {
            return "repeat-off";
        }
        return snapshot.repeatMode() == RepeatMode.ONE ? "repeat-1" : "repeat";
    }

    private static boolean isSettingsLikeScreen(Screen screen) {
        if (screen == null) return false;
        String name = screen.getClass().getName();
        String simple = screen.getClass().getSimpleName();
        if (name.contains(".gui.screen.option.") || name.contains(".gui.screen.pack.")) return true;
        return simple.contains("Options")
                || simple.contains("Option")
                || simple.contains("Controls")
                || simple.contains("Keybind")
                || simple.contains("Video")
                || simple.contains("Sound")
                || simple.contains("Language")
                || simple.contains("Accessibility")
                || simple.contains("Skin")
                || simple.contains("Pack")
                || simple.contains("Datapack")
                || simple.contains("Customize")
                || simple.contains("Telemetry")
                || simple.contains("Credits");
    }

    private static String formatClock(LocalTime time) {
        return FastFormat.clock(time.getHour(), time.getMinute());
    }

    private static String formatSecondsOnly(float seconds) {
        return Math.max(0L, (long) Math.ceil(Math.max(0f, seconds))) + "s";
    }

    private static String formatShortTime(float seconds) {
        return formatShortTime((long) Math.ceil(Math.max(0f, seconds)));
    }

    private static String formatShortTime(long seconds) {
        long sec = Math.max(0L, seconds);
        long m = sec / 60L;
        long s = sec % 60L;
        return FastFormat.minutesSeconds(m, s);
    }

    private static String iconString(int codepoint) {
        return new String(Character.toChars(codepoint));
    }

    private static String hex(int argb) {
        return UiScriptColor.hex(argb);
    }

    private static boolean hit(float mx, float my, float x, float y, float w, float h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }

    @Override
    public boolean usesEngineRenderer() {
        return true;
    }

    @Override
    public int getRenderOrder() {
        return 40;
    }

    @Override
    public boolean isMouseOverInteractive(float mx, float my) {
        if (mc == null || !isInteractiveScreen(ClientScreen.current())) return false;
        if (currentTargetMode == IslandMode.CLICKGUI) {
            ClickGuiIslandSections.Geometry geometry = clickGuiGeometry;
            return geometry != null && geometry.hit(mx, my) >= 0;
        }
        if (currentTargetMode != IslandMode.MUSIC) return false;
        return hit(mx, my, mainBodyX, mainBodyY, mainBodyW, mainBodyH);
    }

    @Override
    public boolean onMouseClicked(float mx, float my, int button) {
        if (mc == null || !isInteractiveScreen(ClientScreen.current())) return false;
        if (button != combatant.client.input.InputKeys.MOUSE_LEFT) return false;

        if (currentTargetMode == IslandMode.CLICKGUI) {
            ClickGuiIslandSections.Geometry geometry = clickGuiGeometry;
            if (geometry == null) return false;
            int index = geometry.hit(mx, my);
            if (index < 0) return false;
            if (!(ClientScreen.current() instanceof GuiWorkspaceScreen workspace)) return false;
            return workspace.selectIslandSection(geometry.tabs().get(index).id());
        }

        if (currentTargetMode != IslandMode.MUSIC) return false;
        if (!hit(mx, my, mainBodyX, mainBodyY, mainBodyW, mainBodyH)) return false;

        if (expandAnim > 0.01f) {
            if (currentSnapshot != null && currentSnapshot.supportsSeek() && progressW > 1.0f
                    && MediaProgressSlider.hit(mx, my, progressX, progressY, progressW, PROGRESS_H)) {
                long duration = Math.max(0L, currentSnapshot.durationSeconds());
                if (duration > 0L) {
                    float fraction = MediaProgressSlider.fraction(mx, progressX, progressW);
                    mediaService.seekTo(MediaProgressSlider.seekSeconds(duration, fraction));
                    progressPress = 1.0f;
                }
                return true;
            }
            if (currentSnapshot != null && currentSnapshot.supportsShuffle()
                    && hit(mx, my, shuffleX, shuffleY, controlSize, controlSize)) {
                shufflePress = 1.0f;
                mediaService.toggleShuffle();
                return true;
            }
            if (hit(mx, my, prevX, prevY, controlSize, controlSize)) {
                prevPress = 1.0f;
                mediaService.previous();
                return true;
            }
            if (hit(mx, my, playX, playY, controlSize, controlSize)) {
                playPress = 1.0f;
                mediaService.playPause();
                return true;
            }
            if (hit(mx, my, nextX, nextY, controlSize, controlSize)) {
                nextPress = 1.0f;
                mediaService.next();
                return true;
            }
            if (currentSnapshot != null && currentSnapshot.supportsRepeat()
                    && hit(mx, my, repeatX, repeatY, controlSize, controlSize)) {
                repeatPress = 1.0f;
                mediaService.cycleRepeatMode();
                return true;
            }
        }

        expanded = !expanded;
        return true;
    }

    @Override
    public void renderEngine(UiDrawContext renderer,
                             TextRenderer textRenderer,
                             GuiGraphicsExtractor ctx,
                             float tickDelta,
                             int screenW,
                             int screenH) {
        renderEngineInternal(renderer, textRenderer, ctx, tickDelta, screenW, screenH, false);
    }

    private void renderScreenOverlayInternal(GuiGraphicsExtractor ctx, float tickDelta) {
        if (!RuntimeGate.canRunHud()) return;
        if (mc == null || mc.getWindow() == null || ctx == null) return;
        Screen currentScreen = ClientScreen.current();
        boolean workspaceScreen = currentScreen instanceof GuiWorkspaceScreen;
        if (!workspaceScreen && !isScreenOverlayAllowed(currentScreen)) return;

        FullScreenRenderer.ensureInit();
        int screenW = Math.max(1, Math.round(HudScale.virtualWidth(
                mc.getWindow().getWidth(),
                mc.getWindow().getHeight()
        )));
        int screenH = Math.max(1, Math.round(HudScale.virtualHeight(
                mc.getWindow().getWidth(),
                mc.getWindow().getHeight()
        )));

        CombatantRenderSystem.updateFrameTiming(tickDelta, tickDelta, tickDelta);
        ViewportContext.beginUnscaledLogical(ctx);
        try (RenderPhaseScope ignored = CombatantRenderSystem.phase(RenderPhase.SCREEN_TOP)) {
            CombatantRenderSystem.ui().drawContext().beginLayer();
            renderEngineInternal(CombatantRenderSystem.ui().drawContext(), TextRenderer.get(), ctx, tickDelta, screenW, screenH, true);
            CombatantRenderSystem.ui().drawContext().endLayer();
        } finally {
            ViewportContext.end(ctx);
        }
    }

    private void renderEngineInternal(UiDrawContext renderer,
                                      TextRenderer textRenderer,
                                      GuiGraphicsExtractor ctx,
                                      float tickDelta,
                                      int screenW,
                                      int screenH,
                                      boolean screenOverlayPass) {
        if (mc == null) return;
        HudScriptLayouts.pollReloadCombo(mc);
        if (moduleHandle.consumeChanged()) {
            resetScriptRuntime();
        }

        Screen currentScreen = ClientScreen.current();
        boolean chatOpen = currentScreen instanceof ChatScreen;
        GuiWorkspaceScreen workspace = currentScreen instanceof GuiWorkspaceScreen w ? w : null;
        boolean clickGuiActive = screenOverlayPass && workspace != null && isEnabled()
                && workspace.islandLifecycle() > 0.001f && !workspace.islandSections().isEmpty();
        boolean shouldShow = clickGuiActive
                || (isEnabled() && (screenOverlayPass ? isScreenOverlayAllowed(currentScreen) : currentScreen == null || chatOpen));

        currentSnapshot = mediaService.snapshot();
        IslandMode targetMode = clickGuiActive ? IslandMode.CLICKGUI : resolveMode(currentSnapshot);

        float dt = Math.max(0f, Math.min(0.1f, FastFps.frameTiming().frameDeltaSeconds()));
        visibilityAnim = ScalarInterpolation.stepByRateIeee(visibilityAnim, shouldShow ? 1f : 0f, dt, 10f);
        visibilityAnim = ScalarInterpolation.snapWithinIeee(visibilityAnim, shouldShow ? 1f : 0f, 0.002f);

        if (!shouldShow && visibilityAnim <= 0.01f) {
            currentTargetMode = targetMode;
            contentMode = targetMode;
            contentAlpha = 1f;
            clickGuiGeometry = null;
            clickGuiAnimInit = false;
            clickGuiActiveHoverAnim = 0f;
            mainWidthAnim = -1f;
            heightAnim = -1f;
            mainCenterAnim = -1f;
            mainYAnim = -1f;
            radiusAnim = -1f;
            leftContextWidthAnim = 0f;
            rightContextWidthAnim = 0f;
            setBounds(0f, 0f, 0f, 0f);
            resetControls();
            return;
        }

        currentTargetMode = targetMode;
        if (contentMode != targetMode) {
            contentAlpha = Math.max(0f, contentAlpha - dt * 14f);
            if (contentAlpha <= 0.001f) {
                contentMode = targetMode;
                contentAlpha = 0f;
            }
        } else if (contentAlpha < 1f) {
            contentAlpha = Math.min(1f, contentAlpha + dt * 9f);
        }

        if (!isInteractiveScreen(currentScreen) || targetMode != IslandMode.MUSIC) {
            expanded = false;
        }
        expandAnim = ScalarInterpolation.stepByRateIeee(expandAnim, expanded ? 1f : 0f, dt, 10f);
        expandAnim = ScalarInterpolation.snapWithinIeee(expandAnim, expanded ? 1f : 0f, 0.002f);

        updatePalette();
        updateWavePalette();

        TextRenderer fallback = textRenderer != null ? textRenderer : TextRenderer.get();
        TextRenderer titleRenderer = BuiltinFontCatalog.INTER_MEDIUM.renderer(fallback);
        TextRenderer valueRenderer = BuiltinFontCatalog.INTER_BOLD.renderer(fallback);
        TextRenderer metaRenderer = BuiltinFontCatalog.INTER_REGULAR.renderer(fallback);

        float mouseLogicalX = logicalMouseX();
        float mouseLogicalY = logicalMouseY();
        if (targetMode == IslandMode.CLICKGUI && workspace != null) {
            updateClickGuiGeometry(workspace, titleRenderer, screenW, mouseLogicalX, mouseLogicalY);
            ClickGuiIslandSections.Geometry geometry = clickGuiGeometry;
            if (geometry != null) {
                if (!clickGuiAnimInit) {
                    clickGuiActiveXAnim = geometry.activeTargetX();
                    clickGuiActiveWidthAnim = geometry.activeTargetWidth();
                    clickGuiAnimInit = true;
                } else {
                    clickGuiActiveXAnim = ScalarInterpolation.stepByRateIeee(
                            clickGuiActiveXAnim, geometry.activeTargetX(), dt, 18f);
                    clickGuiActiveWidthAnim = ScalarInterpolation.stepByRateIeee(
                            clickGuiActiveWidthAnim, geometry.activeTargetWidth(), dt, 18f);
                    clickGuiActiveXAnim = ScalarInterpolation.snapWithinIeee(
                            clickGuiActiveXAnim, geometry.activeTargetX(), 0.05f);
                    clickGuiActiveWidthAnim = ScalarInterpolation.snapWithinIeee(
                            clickGuiActiveWidthAnim, geometry.activeTargetWidth(), 0.05f);
                }
            }
        } else if (contentMode != IslandMode.CLICKGUI) {
            clickGuiGeometry = null;
        }

        IslandMetrics metrics = measureMetrics(titleRenderer, valueRenderer);
        float targetMainWidth = switch (targetMode) {
            case TIME -> TIME_WIDTH;
            case PVP -> clamp(metrics.pvpWidth(), PVP_MIN_WIDTH, PVP_MAX_WIDTH);
            case MUSIC -> ScalarInterpolation.lerpClampedNativePrecision(
                    metrics.musicCompactWidth(), MUSIC_EXPANDED_WIDTH, expandAnim);
            case CLICKGUI -> clickGuiGeometry != null ? clickGuiGeometry.width() : TIME_WIDTH;
        };
        float targetHeight = targetMode == IslandMode.CLICKGUI
                ? (clickGuiGeometry != null ? clickGuiGeometry.height() : ClickGuiIslandSections.HEIGHT)
                : ScalarInterpolation.lerpClampedNativePrecision(
                        CLOSED_HEIGHT, targetMode == IslandMode.MUSIC ? EXPANDED_HEIGHT : CLOSED_HEIGHT, expandAnim);

        boolean musicContext = targetMode == IslandMode.MUSIC;
        boolean clickGuiContext = targetMode == IslandMode.CLICKGUI;
        float contextPresence = musicContext
                ? 1f - Easing.OUT_CUBIC.applyClampedIeee(expandAnim)
                : (clickGuiContext ? 1f : 0f);
        float targetLeftContextWidth = TIME_CONTEXT_WIDTH * contextPresence;
        float targetRightContextWidth = PvpState.isActive() ? PVP_CONTEXT_WIDTH * contextPresence : 0f;
        float targetCenter = clickGuiContext && clickGuiGeometry != null
                ? clickGuiGeometry.x() + clickGuiGeometry.width() * 0.5f
                : screenW * 0.5f;
        float targetY = clickGuiContext && clickGuiGeometry != null
                ? clickGuiGeometry.y()
                : TOP_Y + bossBarOffset(screenH);
        float targetRadius = clickGuiContext
                ? targetHeight * 0.5f
                : (targetMode == IslandMode.MUSIC
                        ? ScalarInterpolation.lerpClampedNativePrecision(CLOSED_RADIUS, EXPANDED_RADIUS, expandAnim)
                        : 10f);

        if (mainWidthAnim < 0f || heightAnim < 0f || mainCenterAnim < 0f || mainYAnim < 0f || radiusAnim < 0f) {
            mainWidthAnim = targetMainWidth;
            heightAnim = targetHeight;
            mainCenterAnim = targetCenter;
            mainYAnim = targetY;
            radiusAnim = targetRadius;
            leftContextWidthAnim = targetLeftContextWidth;
            rightContextWidthAnim = targetRightContextWidth;
        } else {
            float geometryRate = 18f;
            mainWidthAnim = ScalarInterpolation.stepByRateIeee(mainWidthAnim, targetMainWidth, dt, geometryRate);
            heightAnim = ScalarInterpolation.stepByRateIeee(heightAnim, targetHeight, dt, geometryRate);
            mainCenterAnim = ScalarInterpolation.stepByRateIeee(mainCenterAnim, targetCenter, dt, geometryRate);
            mainYAnim = ScalarInterpolation.stepByRateIeee(mainYAnim, targetY, dt, geometryRate);
            radiusAnim = ScalarInterpolation.stepByRateIeee(radiusAnim, targetRadius, dt, geometryRate);
            leftContextWidthAnim = ScalarInterpolation.stepByRateIeee(leftContextWidthAnim, targetLeftContextWidth, dt, geometryRate);
            rightContextWidthAnim = ScalarInterpolation.stepByRateIeee(rightContextWidthAnim, targetRightContextWidth, dt, geometryRate);
            mainWidthAnim = ScalarInterpolation.snapWithinIeee(mainWidthAnim, targetMainWidth, 0.05f);
            heightAnim = ScalarInterpolation.snapWithinIeee(heightAnim, targetHeight, 0.05f);
            mainCenterAnim = ScalarInterpolation.snapWithinIeee(mainCenterAnim, targetCenter, 0.05f);
            mainYAnim = ScalarInterpolation.snapWithinIeee(mainYAnim, targetY, 0.05f);
            radiusAnim = ScalarInterpolation.snapWithinIeee(radiusAnim, targetRadius, 0.05f);
            leftContextWidthAnim = ScalarInterpolation.snapWithinIeee(leftContextWidthAnim, targetLeftContextWidth, 0.05f);
            rightContextWidthAnim = ScalarInterpolation.snapWithinIeee(rightContextWidthAnim, targetRightContextWidth, 0.05f);
        }

        float drawMainWidth = mainWidthAnim;
        float drawHeight = heightAnim;
        float leftGap = CONTEXT_GAP * clamp01(leftContextWidthAnim / TIME_CONTEXT_WIDTH);
        float rightGap = CONTEXT_GAP * clamp01(rightContextWidthAnim / PVP_CONTEXT_WIDTH);
        float leftOccupied = leftContextWidthAnim > 0.001f ? leftContextWidthAnim + leftGap : 0f;
        float rightOccupied = rightContextWidthAnim > 0.001f ? rightContextWidthAnim + rightGap : 0f;
        float drawWidth = leftOccupied + drawMainWidth + rightOccupied;
        float drawX = mainCenterAnim - drawMainWidth * 0.5f - leftOccupied;
        float drawY = mainYAnim;
        float mainX = leftOccupied;
        float alpha = Easing.OUT_CUBIC.applyClampedIeee(visibilityAnim);
        if (workspace != null && targetMode == IslandMode.CLICKGUI) {
            alpha *= Easing.OUT_CUBIC.applyClampedIeee(workspace.islandLifecycle());
        }
        float shellBlur = targetMode == IslandMode.MUSIC
                ? ScalarInterpolation.lerpClampedNativePrecision(SHADOW_BLUR_CLOSED, SHADOW_BLUR_EXPANDED, expandAnim)
                : SHADOW_BLUR_CLOSED;

        setBounds(drawX, drawY, drawWidth, drawHeight);
        mainBodyX = drawX + mainX;
        mainBodyY = drawY;
        mainBodyW = drawMainWidth;
        mainBodyH = drawHeight;

        float expandedContentAlpha = contentMode == IslandMode.MUSIC
                ? Easing.OUT_CUBIC.applyClampedIeee(expandAnim) : 0f;
        float compactContentAlpha = contentMode == IslandMode.MUSIC
                ? 1f - Easing.OUT_CUBIC.applyClampedIeee(expandAnim) : 0f;
        if (contentMode == IslandMode.MUSIC && expandedContentAlpha > 0.01f) {
            updateMusicControls(drawX + mainX, drawY, drawMainWidth, valueRenderer);
        } else {
            resetControls();
        }
        updateInteractionAnimation(currentScreen, dt, mouseLogicalX, mouseLogicalY);

        if (!renderScripted(renderer, fallback, titleRenderer, metaRenderer, ctx, tickDelta, screenW, screenH,
                drawWidth, drawHeight, drawMainWidth, mainX, leftContextWidthAnim, rightContextWidthAnim,
                alpha, compactContentAlpha, expandedContentAlpha, radiusAnim, shellBlur)) {
            drawFallback(renderer, drawX + mainX, drawY, drawMainWidth, drawHeight, radiusAnim, alpha);
        }
    }

    private void updateClickGuiGeometry(GuiWorkspaceScreen workspace,
                                        TextRenderer titleRenderer,
                                        int screenW,
                                        float mouseX,
                                        float mouseY) {
        List<ClickGuiIslandSections.Section> sections = workspace.islandSections();
        if (sections.isEmpty()) {
            clickGuiGeometry = null;
            return;
        }
        float[] widths = new float[sections.size()];
        for (int i = 0; i < sections.size(); i++) {
            String label = sections.get(i).label();
            float textWidth = measureWidth(titleRenderer, label, 15.48f / 18f);
            widths[i] = ClickGuiIslandSections.tabWidth(textWidth);
        }
        clickGuiGeometry = ClickGuiIslandSections.layout(
                sections, workspace.activeIslandSectionId(), widths, screenW, mouseX, mouseY);
    }

    private boolean renderScripted(UiDrawContext renderer,
                                   TextRenderer textRenderer,
                                   TextRenderer titleRenderer,
                                   TextRenderer metaRenderer,
                                   GuiGraphicsExtractor ctx,
                                   float tickDelta,
                                   int screenW,
                                   int screenH,
                                   float width,
                                   float height,
                                   float mainWidth,
                                   float mainX,
                                   float leftContextWidth,
                                   float rightContextWidth,
                                   float alpha,
                                   float compactAlpha,
                                   float expandedAlpha,
                                   float radius,
                                   float shellBlur) {
        if (moduleHandle.isRuntimeBlocked()) return false;

        UiScriptModule loaded = ensureModule();
        if (loaded == null) return false;

        UiScriptProps props = buildProps(
                screenW, screenH, width, height, mainWidth, mainX,
                leftContextWidth, rightContextWidth, alpha, compactAlpha, expandedAlpha,
                radius, shellBlur, titleRenderer, metaRenderer
        );
        long treeSignature = islandStructuralSignature(props);
        UiRuntime baked = scriptRuntime.bake(
                moduleHandle,
                loaded,
                "dynamic_island",
                treeSignature,
                width,
                height,
                textRenderer,
                x,
                y,
                width,
                height,
                props::asMap,
                () -> islandRuntimePatches(props)
        );
        if (baked == null) return false;
        baked.render(new UiRenderContext(renderer, textRenderer, ctx, tickDelta, UiProjectionMode.UNSCALED_LOGICAL),
                () -> baked.patchBoundsByKey(islandBoundsPatches(props)));
        return true;
    }

    private long islandStructuralSignature(UiScriptProps props) {
        long h = 0xcbf29ce484222325L;
        h = CachedUiScriptRuntime.mix(h, stringProp(props, "mode", ""));
        h = CachedUiScriptRuntime.mix(h, !stringProp(props, "artworkTexture", "").isEmpty());
        h = CachedUiScriptRuntime.mix(h, boolProp(props, "showShuffle", false));
        h = CachedUiScriptRuntime.mix(h, boolProp(props, "showRepeat", false));
        Object tabsValue = props.get("clickGuiTabs");
        if (tabsValue instanceof Iterable<?> tabs) {
            for (Object item : tabs) {
                if (!(item instanceof Map<?, ?> tab)) continue;
                h = CachedUiScriptRuntime.mix(h, String.valueOf(tab.get("label")));
                h = CachedUiScriptRuntime.mix(h, String.valueOf(tab.get("id")));
            }
        }
        return h;
    }

    private Map<String, ? extends Map<String, ?>> islandRuntimePatches(UiScriptProps props) {
        UiScriptPatchSet patches = UiScriptPatchSet.create(160);
        float rootAlpha = numberProp(props, "alpha", 0.0f);
        float compactAlpha = numberProp(props, "compactAlpha", 0.0f);
        float expandedAlpha = numberProp(props, "expandedAlpha", 0.0f);
        float contextAlpha = numberProp(props, "contextAlpha", 0.0f);
        float contentVisibility = numberProp(props, "contentAlpha", 1.0f);
        float width = numberProp(props, "width", 0.0f);
        float mainWidth = numberProp(props, "mainWidth", width);
        float progress = clamp01(numberProp(props, "progress", 0.0f));
        String mode = stringProp(props, "mode", "");
        boolean musicMode = "music".equals(mode);
        boolean clickGuiMode = "clickgui".equals(mode);
        boolean pvpMode = "pvp".equals(mode);
        boolean timeMode = "time".equals(mode);
        String primary = stringProp(props, "textPrimary", TEXT_PRIMARY_FALLBACK);
        String secondary = stringProp(props, "textSecondary", "#99FFFFFF");
        String muted = stringProp(props, "textMuted", "#66FFFFFF");
        String accent = stringProp(props, "accent", "#FF6E8DFF");
        String phosphor = stringProp(props, "phosphor", accent);
        String phosphorDim = stringProp(props, "phosphorDim", accent);
        String matrixOff = stringProp(props, "matrixOff", "#45FFFFFF");
        float shellBlur = numberProp(props, "shellBlur", SHADOW_BLUR_CLOSED);

        patchShape(patches, "content", "runtimeOpacity", contentVisibility);

        if (musicMode || clickGuiMode) {
            String shadow = scaleHexAlpha(SHADOW_COLOR, rootAlpha);
            patchShape(patches, "shell:shadow",
                    "color", shadow,
                    "fill", shadow,
                    "radius", props.get("radius"),
                    "blur", shellBlur);
        }

        if (timeMode) {
            patchShape(patches, "time:box",
                    "fill", scaleHexAlpha(stringProp(props, "timeFill", "#7A000000"), rootAlpha),
                    "stroke", scaleHexAlpha(stringProp(props, "timeStroke", "#1AFFFFFF"), rootAlpha));
            patchText(patches, "time", stringProp(props, "time", ""), scaleHexAlpha(primary, rootAlpha));
        }

        if (pvpMode) {
            patchShape(patches, "pvp:chip",
                    "fill", scaleHexAlpha(stringProp(props, "pvpFill", "#DBFF6368"), rootAlpha),
                    "stroke", scaleHexAlpha(stringProp(props, "pvpStroke", "#57FF9C9F"), rootAlpha));
            patchText(patches, "pvp:timer", stringProp(props, "pvpTimer", "0s"), scaleHexAlpha(primary, rootAlpha));
        }

        if (musicMode || clickGuiMode) {
            float visibleContext = rootAlpha * contextAlpha;
            patchShape(patches, "context:time:box",
                    "fill", scaleHexAlpha(stringProp(props, "contextFill", "#5C000000"), visibleContext),
                    "stroke", scaleHexAlpha(stringProp(props, "contextStroke", "#1AFFFFFF"), visibleContext));
            patchText(patches, "context:time", stringProp(props, "time", ""),
                    scaleHexAlpha(primary, visibleContext));
            float pvpContextAlpha = boolProp(props, "pvpContextVisible", false) ? visibleContext : 0f;
            patchShape(patches, "context:pvp:box",
                    "fill", scaleHexAlpha(stringProp(props, "pvpFill", "#DBFF6368"), pvpContextAlpha),
                    "stroke", scaleHexAlpha(stringProp(props, "pvpStroke", "#57FF9C9F"), pvpContextAlpha));
            patchText(patches, "context:pvp", stringProp(props, "pvpTimer", ""),
                    scaleHexAlpha(primary, pvpContextAlpha));
        }

        if (musicMode) {
            float compactVisible = rootAlpha * compactAlpha;
            patchText(patches, "music:elapsed:compact", stringProp(props, "elapsed", "0:00"),
                    scaleHexAlpha(secondary, compactVisible));
            patchText(patches, "music:title:compact", stringProp(props, "title", ""),
                    scaleHexAlpha(primary, compactVisible));
            float compactTitleW = Math.max(0.0f, mainWidth - 124.0f);
            patchClippedText(patches, "music:title:compact",
                    numberProp(props, "titleWidthCompact", 0.0f), compactTitleW,
                    numberProp(props, "titleScrollTime", 0.0f), 1.0f, 18.0f, 15.0f);
            patchShape(patches, "music:divider", "fill", scaleHexAlpha(muted, 0.4f * compactVisible));
            String artworkTexture = stringProp(props, "artworkTexture", "");
            if (!artworkTexture.isEmpty()) {
                patchImage(patches, "artwork:compact", artworkTexture, scaleHexAlpha("#FFFFFFFF", compactVisible));
            } else {
                patchShape(patches, "artwork:compact:fallback",
                        "fill", scaleHexAlpha(accent, 0.92f * compactVisible),
                        "stroke", scaleHexAlpha("#33FFFFFF", compactVisible));
            }
            patchWaveBars(patches, props, compactVisible);

            float expandedVisible = rootAlpha * expandedAlpha;
            String expandedTexture = stringProp(props, "artworkTexture", "");
            if (!expandedTexture.isEmpty()) {
                patchImage(patches, "artwork:expanded", expandedTexture, scaleHexAlpha("#FFFFFFFF", expandedVisible));
            } else {
                patchShape(patches, "artwork:expanded:fallback",
                        "fill", scaleHexAlpha(accent, 0.92f * expandedVisible),
                        "stroke", scaleHexAlpha("#33FFFFFF", expandedVisible));
            }
            patchText(patches, "music:title:expanded", stringProp(props, "title", ""),
                    scaleHexAlpha(primary, expandedVisible));
            float expandedTitleW = Math.max(0.0f, mainWidth - 72.0f);
            patchClippedText(patches, "music:title:expanded",
                    numberProp(props, "titleWidthExpanded", 0.0f), expandedTitleW,
                    numberProp(props, "titleScrollTime", 0.0f), 1.0f, 18.0f, 16.0f);
            patchText(patches, "music:artist:expanded", stringProp(props, "artist", ""),
                    scaleHexAlpha(secondary, expandedVisible));
            patchClippedText(patches, "music:artist:expanded",
                    numberProp(props, "artistWidthExpanded", 0.0f), expandedTitleW,
                    numberProp(props, "titleScrollTime", 0.0f), 1.4f, 14.0f, 16.0f);
            float focus = Math.max(numberProp(props, "progressHover", 0.0f), numberProp(props, "progressPress", 0.0f));
            float progressDrawHeight = PROGRESS_H + MediaProgressSlider.HOVER_EXTRA * focus;
            float progressRadius = Math.max(1f, progressDrawHeight * 0.5f);
            patchShape(patches, "music:progress:bg",
                    "fill", scaleHexAlpha(stringProp(props, "progressBg", "#2AFFFFFF"), expandedVisible),
                    "radius", progressRadius);
            patchShape(patches, "music:progress:fill",
                    "fill", scaleHexAlpha(accent, expandedVisible * (progress > 0.0001f ? 1f : 0f)),
                    "radius", progressRadius);
            boolean supportsSeek = boolProp(props, "supportsSeek", false);
            patchShape(patches, "music:progress:thumb",
                    "fill", scaleHexAlpha(accent, expandedVisible * (supportsSeek ? focus : 0f)));
            patchText(patches, "music:elapsed:expanded", stringProp(props, "elapsed", "0:00"),
                    scaleHexAlpha(secondary, expandedVisible));
            patchText(patches, "music:total:expanded", stringProp(props, "total", "0:00"),
                    scaleHexAlpha(secondary, expandedVisible));
            boolean shuffleActive = boolProp(props, "shuffleActive", false);
            boolean repeatActive = boolProp(props, "repeatActive", false);
            if (boolProp(props, "showShuffle", false)) {
                patchControl(patches, "music:shuffle", stringProp(props, "iconShuffle", ""),
                        stringProp(props, "shuffleColor", secondary), phosphor, expandedVisible,
                        numberProp(props, "shuffleHover", 0.0f), numberProp(props, "shufflePress", 0.0f), shuffleActive);
            }
            patchControl(patches, "music:prev", stringProp(props, "iconPrev", ""), primary, phosphor, expandedVisible,
                    numberProp(props, "prevHover", 0.0f), numberProp(props, "prevPress", 0.0f), false);
            patchControl(patches, "music:play", stringProp(props, "iconPlay", ""), phosphor, phosphor, expandedVisible,
                    numberProp(props, "playHover", 0.0f), numberProp(props, "playPress", 0.0f), true);
            patchControl(patches, "music:next", stringProp(props, "iconNext", ""), primary, phosphor, expandedVisible,
                    numberProp(props, "nextHover", 0.0f), numberProp(props, "nextPress", 0.0f), false);
            if (boolProp(props, "showRepeat", false)) {
                patchSvgControl(patches, "music:repeat", stringProp(props, "repeatAsset", "repeat-off"),
                        stringProp(props, "repeatColor", secondary), phosphor, expandedVisible,
                        numberProp(props, "repeatHover", 0.0f), numberProp(props, "repeatPress", 0.0f), repeatActive);
            }
        }

        if (clickGuiMode) {
            float hover = clamp01(numberProp(props, "clickGuiActiveHover", 0.0f));
            float clickGuiHeight = Math.max(1.0f, numberProp(props, "height", 34.0f));
            String halo = scaleHexAlpha(phosphor, rootAlpha * hover * 0.62f);
            patchShape(patches, "clickgui:active:halo",
                    "fill", halo, "color", halo, "radius", clickGuiHeight * 0.5f);
            patchShape(patches, "clickgui:active",
                    "startColor", scaleHexAlpha(phosphorDim, rootAlpha * 0.82f),
                    "endColor", scaleHexAlpha(phosphor, rootAlpha * 0.30f),
                    "stroke", scaleHexAlpha(phosphor, rootAlpha * 0.22f),
                    "radius", Math.max(0.5f, (clickGuiHeight - ClickGuiIslandSections.ACTIVE_PAD * 2.0f) * 0.5f));
            Object tabsValue = props.get("clickGuiTabs");
            if (tabsValue instanceof Iterable<?> tabs) {
                int index = 0;
                for (Object item : tabs) {
                    if (!(item instanceof Map<?, ?> tab)) continue;
                    String label = String.valueOf(tab.get("label"));
                    boolean active = Boolean.TRUE.equals(tab.get("active"));
                    boolean hovered = Boolean.TRUE.equals(tab.get("hovered"));
                    float textAlpha = active ? 1.0f : (hovered ? 0.90f : 0.58f);
                    String textColor = active || hovered ? primary : secondary;
                    patchText(patches, "clickgui:tab:" + index, label,
                            scaleHexAlpha(textColor, rootAlpha * textAlpha));
                    if (index > 0) {
                        patchShape(patches, "clickgui:separator:" + index, "fill",
                                scaleHexAlpha(matrixOff, rootAlpha * 0.34f));
                    }
                    index++;
                }
            }
        }

        return patches.asMap();
    }

    private void patchWaveBars(UiScriptPatchSet patches, UiScriptProps props, float visibleAlpha) {
        int[] palette = wavePaletteColors;
        String first = hex(palette[0] | 0xFF000000);
        String second = hex(palette[1] | 0xFF000000);
        String third = hex(palette[2] | 0xFF000000);
        List<String> stops = List.of(
                scaleHexAlpha(first, visibleAlpha),
                scaleHexAlpha(second, visibleAlpha),
                scaleHexAlpha(third, visibleAlpha));
        boolean playing = boolProp(props, "playing", false);
        float mainX = numberProp(props, "mainX", 0.0f);
        float mainWidth = numberProp(props, "mainWidth", numberProp(props, "width", 0.0f));
        float waveX = mainX + mainWidth - WAVE_X_INSET;
        float gradientCenterX = waveX + WAVE_GROUP_WIDTH * WAVE_GRADIENT_CENTER_FRACTION;
        float t = Util.getMillis() / 1000.0f;
        for (int i = 0; i < 3; i++) {
            float barHeight = playing
                    ? (float) (3.0 + Math.abs(Math.sin(t * 5.2 + i * 0.85)) * 8.0)
                    : 4.0f + i;
            float barX = waveX + i * WAVE_GAP;
            float centerX = (gradientCenterX - barX) / WAVE_WIDTH;
            patchShape(patches, "wave:" + i,
                    "centerX", centerX,
                    "centerY", 0.5f,
                    "radiusX", WAVE_GRADIENT_RADIUS_X / WAVE_WIDTH,
                    "radiusY", WAVE_GRADIENT_RADIUS_Y / Math.max(0.01f, barHeight),
                    "gradientColors", stops,
                    "gradientPositions", WAVE_STOP_POSITIONS,
                    "fill", stops.get(0));
        }
    }

    private Map<String, UiBounds> islandBoundsPatches(UiScriptProps props) {
        UiBoundsPatchSet patches = UiBoundsPatchSet.create(160);
        float rootX = x;
        float rootY = y;
        float width = numberProp(props, "width", 0.0f);
        float height = numberProp(props, "height", 0.0f);
        float mainX = numberProp(props, "mainX", 0.0f);
        float mainWidth = numberProp(props, "mainWidth", width);
        float leftContextWidth = numberProp(props, "leftContextWidth", 0.0f);
        float rightContextWidth = numberProp(props, "rightContextWidth", 0.0f);
        String mode = stringProp(props, "mode", "");
        boolean musicMode = "music".equals(mode);
        boolean clickGuiMode = "clickgui".equals(mode);
        boolean pvpMode = "pvp".equals(mode);

        putBounds(patches, "dynamic-island", rootX, rootY, width, height);
        putBounds(patches, "content", rootX, rootY, width, height);
        if (musicMode || clickGuiMode) {
            putBounds(patches, "shell:shadow", rootX + mainX, rootY, mainWidth, height);
            float rightX = mainX + mainWidth + CONTEXT_GAP;
            putBounds(patches, "context:time:box", rootX, rootY + CONTEXT_CHIP_Y, leftContextWidth, CONTEXT_CHIP_H);
            putBounds(patches, "context:time", rootX, rootY + 10.1f, Math.max(1.0f, leftContextWidth), 14.0f);
            putBounds(patches, "context:pvp:box", rootX + rightX, rootY + CONTEXT_CHIP_Y, rightContextWidth, CONTEXT_CHIP_H);
            putBounds(patches, "context:pvp", rootX + rightX, rootY + 10.1f, Math.max(1.0f, rightContextWidth), 14.0f);
        }

        if (musicMode) {
            putMusicCompactBounds(patches, rootX, rootY, props, mainX, mainWidth);
            putMusicExpandedBounds(patches, rootX, rootY, props, mainWidth);
        } else if (clickGuiMode) {
            putClickGuiBounds(patches, rootX, rootY, props, mainX, mainWidth, height);
        } else if (pvpMode) {
            float chipW = Math.min(mainWidth - 16.0f, Math.max(42.0f, 54.0f));
            float chipX = mainX + (mainWidth - chipW) * 0.5f;
            putBounds(patches, "pvp:chip", rootX + chipX, rootY + CONTEXT_CHIP_Y, chipW, CONTEXT_CHIP_H);
            putBounds(patches, "pvp:timer", rootX + chipX, rootY + 10.1f, chipW, 14.0f);
        } else {
            putBounds(patches, "time:box", rootX + mainX, rootY + CONTEXT_CHIP_Y, mainWidth, CONTEXT_CHIP_H);
            putBounds(patches, "time", rootX + mainX, rootY + 7.8f, Math.max(1.0f, mainWidth), 20.0f);
        }
        return patches.asMap();
    }

    private void putClickGuiBounds(UiBoundsPatchSet patches,
                                   float rootX,
                                   float rootY,
                                   UiScriptProps props,
                                   float mainX,
                                   float mainWidth,
                                   float height) {
        float activeX = numberProp(props, "clickGuiActiveX", 0.0f);
        float activeWidth = Math.max(1.0f, numberProp(props, "clickGuiActiveWidth", 1.0f));
        float pad = ClickGuiIslandSections.ACTIVE_PAD;
        putBounds(patches, "clickgui:active:halo",
                rootX + mainX + activeX, rootY, Math.max(1.0f, activeWidth), height);
        putBounds(patches, "clickgui:active",
                rootX + mainX + activeX + pad, rootY + pad,
                Math.max(1.0f, activeWidth - pad * 2.0f), Math.max(1.0f, height - pad * 2.0f));
        Object tabsValue = props.get("clickGuiTabs");
        if (tabsValue instanceof Iterable<?> tabs) {
            int index = 0;
            for (Object item : tabs) {
                if (!(item instanceof Map<?, ?> tab)) continue;
                float relativeX = mapNumber(tab, "x", 0.0f);
                float tabWidth = Math.max(1.0f, mapNumber(tab, "width", 1.0f));
                putBounds(patches, "clickgui:tab:" + index,
                        rootX + mainX + relativeX, rootY + (height - 17.0f) * 0.5f - 1.0f,
                        tabWidth, 17.0f);
                if (index > 0) {
                    float sepH = Math.max(1.0f, height - 13.6f);
                    putBounds(patches, "clickgui:separator:" + index,
                            rootX + mainX + relativeX, rootY + (height - sepH) * 0.5f,
                            0.75f, sepH);
                }
                index++;
            }
        }
    }

    private void putMusicCompactBounds(UiBoundsPatchSet patches,
                                       float rootX,
                                       float rootY,
                                       UiScriptProps props,
                                       float mainX,
                                       float width) {
        float waveX = rootX + mainX + width - WAVE_X_INSET;
        putBounds(patches, "music:elapsed:compact", rootX + mainX + 11.0f, rootY + 10.5f, 38.0f, 13.0f);
        putBounds(patches, "music:divider", rootX + mainX + 49.0f, rootY + 7.0f, 1.0f, 18.0f);
        boolean hasArtwork = !stringProp(props, "artworkTexture", "").isEmpty();
        if (hasArtwork) {
            putBounds(patches, "artwork:compact", rootX + mainX + 58.0f, rootY + 6.5f, 22.0f, 22.0f);
        } else {
            putBounds(patches, "artwork:compact:fallback", rootX + mainX + 58.0f, rootY + 6.5f, 22.0f, 22.0f);
        }
        float titleW = Math.max(0.0f, width - 124.0f);
        putBounds(patches, "music:title:compact:clip", rootX + mainX + 89.0f, rootY + 8.5f, titleW, 18.0f);
        putBounds(patches, "music:title:compact", rootX + mainX + 89.0f, rootY + 8.5f, titleW, 18.0f);

        float t = Util.getMillis() / 1000.0f;
        boolean playing = boolProp(props, "playing", false);
        for (int i = 0; i < 3; i++) {
            float barH = playing
                    ? (float) (3.0 + Math.abs(Math.sin(t * 5.2 + i * 0.85)) * 8.0)
                    : 4.0f + i;
            putBounds(patches, "wave:" + i,
                    waveX + i * WAVE_GAP, rootY + WAVE_CENTER_Y - barH * 0.5f,
                    WAVE_WIDTH, barH);
        }
    }

    private void putMusicExpandedBounds(UiBoundsPatchSet patches,
                                        float rootX,
                                        float rootY,
                                        UiScriptProps props,
                                        float width) {
        float mainX = numberProp(props, "mainX", 0.0f);
        boolean hasArtwork = !stringProp(props, "artworkTexture", "").isEmpty();
        if (hasArtwork) {
            putBounds(patches, "artwork:expanded", rootX + mainX + 13.0f, rootY + 11.0f, 36.0f, 36.0f);
        } else {
            putBounds(patches, "artwork:expanded:fallback", rootX + mainX + 13.0f, rootY + 11.0f, 36.0f, 36.0f);
        }
        float titleW = Math.max(0.0f, width - 72.0f);
        putBounds(patches, "music:title:expanded:clip", rootX + mainX + 59.0f, rootY + 11.0f, titleW, 16.0f);
        putBounds(patches, "music:title:expanded", rootX + mainX + 59.0f, rootY + 11.0f, titleW, 16.0f);
        putBounds(patches, "music:artist:expanded:clip", rootX + mainX + 59.0f, rootY + 28.0f, titleW, 14.0f);
        putBounds(patches, "music:artist:expanded", rootX + mainX + 59.0f, rootY + 28.0f, titleW, 14.0f);

        float progress = clamp01(numberProp(props, "progress", 0.0f));
        MediaProgressSlider.Metrics slider = MediaProgressSlider.metrics(
                progressX, progressY, progressW, PROGRESS_H, progress,
                numberProp(props, "progressHover", 0.0f), numberProp(props, "progressPress", 0.0f), 1f);
        putBounds(patches, "music:progress:bg",
                slider.x(), slider.drawY(), slider.width(), slider.drawHeight());
        putBounds(patches, "music:progress:fill",
                slider.x(), slider.drawY(), Math.max(0.001f, slider.width() * progress), slider.drawHeight());
        float thumbRadius = slider.thumbSize() * 0.5f;
        putBounds(patches, "music:progress:thumb",
                slider.thumbX() - thumbRadius, slider.thumbY() - thumbRadius,
                slider.thumbSize(), slider.thumbSize());
        putBounds(patches, "music:elapsed:expanded", rootX + mainX + 13.0f, rootY + 65.0f, 44.0f, 14.0f);
        putBounds(patches, "music:total:expanded", rootX + mainX + width - 57.0f, rootY + 65.0f, 44.0f, 14.0f);

        if (boolProp(props, "showShuffle", false)) {
            putControlBounds(patches, "music:shuffle", shuffleX, shuffleY, controlSize,
                    numberProp(props, "shufflePress", 0.0f));
        }
        putControlBounds(patches, "music:prev", prevX, prevY, controlSize, numberProp(props, "prevPress", 0.0f));
        putControlBounds(patches, "music:play", playX, playY, controlSize, numberProp(props, "playPress", 0.0f));
        putControlBounds(patches, "music:next", nextX, nextY, controlSize, numberProp(props, "nextPress", 0.0f));
        if (boolProp(props, "showRepeat", false)) {
            putSvgControlBounds(patches, "music:repeat", repeatX, repeatY, controlSize,
                    numberProp(props, "repeatPress", 0.0f));
        }
    }

    private UiScriptProps buildProps(int screenW,
                                     int screenH,
                                     float width,
                                     float height,
                                     float mainWidth,
                                     float mainX,
                                     float leftContextWidth,
                                     float rightContextWidth,
                                     float alpha,
                                     float compactAlpha,
                                     float expandedAlpha,
                                     float radius,
                                     float shellBlur,
                                     TextRenderer titleRenderer,
                                     TextRenderer metaRenderer) {
        UiScriptProps props = UiScriptProps.create(96);
        String title = currentSnapshot != null ? currentSnapshot.title() : "";
        String artist = currentSnapshot != null ? currentSnapshot.artist() : "";
        long duration = currentSnapshot != null ? currentSnapshot.durationSeconds() : 0L;
        IslandMode mode = contentMode;
        boolean musicMode = mode == IslandMode.MUSIC;
        boolean clickGuiMode = mode == IslandMode.CLICKGUI;
        boolean pvpActive = PvpState.isActive();
        float contextAlpha = musicMode ? compactAlpha : (clickGuiMode ? 1f : 0f);
        boolean pvpContextVisible = (musicMode || clickGuiMode) && pvpActive && rightContextWidth > 0.5f;

        props.put("screenW", screenW);
        props.put("screenH", screenH);
        props.put("width", width);
        props.put("height", height);
        props.put("mainWidth", mainWidth);
        props.put("mainX", mainX);
        props.put("leftContextWidth", leftContextWidth);
        props.put("rightContextWidth", rightContextWidth);
        props.put("contextGap", CONTEXT_GAP);
        props.put("pvpContextVisible", pvpContextVisible);
        props.put("contextAlpha", contextAlpha);
        props.put("mode", mode.name().toLowerCase());
        props.put("alpha", alpha);
        props.put("compactAlpha", compactAlpha);
        props.put("expandedAlpha", expandedAlpha);
        props.put("contentAlpha", contentAlpha);
        props.put("expand", expandAnim);
        props.put("expanded", expanded);
        props.put("radius", radius);
        props.put("shellBlur", shellBlur);
        props.put("time", formatClock(LocalTime.now()));
        props.put("pvpTimer", pvpActive ? formatSecondsOnly(predictedPvpSeconds()) : "");
        props.put("clickGuiActiveHover", clickGuiActiveHoverAnim);

        ArrayList<LinkedHashMap<String, Object>> clickGuiTabs = new ArrayList<>();
        ClickGuiIslandSections.Geometry geometry = clickGuiGeometry;
        if (geometry != null) {
            for (ClickGuiIslandSections.Tab tab : geometry.tabs()) {
                LinkedHashMap<String, Object> item = new LinkedHashMap<>();
                item.put("id", tab.id());
                item.put("label", tab.label());
                item.put("x", tab.x());
                item.put("width", tab.width());
                item.put("active", tab.active());
                item.put("hovered", tab.hovered());
                clickGuiTabs.add(item);
            }
        }
        props.put("clickGuiTabs", clickGuiTabs);
        props.put("clickGuiActiveX", clickGuiAnimInit ? clickGuiActiveXAnim
                : (geometry != null ? geometry.activeTargetX() : 0.0f));
        props.put("clickGuiActiveWidth", clickGuiAnimInit ? clickGuiActiveWidthAnim
                : (geometry != null ? geometry.activeTargetWidth() : 0.0f));

        props.put("title", title);
        props.put("artist", artist);
        props.put("titleWidthCompact", measureWidth(titleRenderer, title, 0.82f));
        props.put("titleWidthExpanded", measureWidth(titleRenderer, title, 0.86f));
        props.put("artistWidthExpanded", measureWidth(metaRenderer, artist, 0.72f));
        props.put("titleScrollTime", titleScrollSeconds(title, artist, duration));
        props.put("elapsed", formatShortTime(currentSnapshot != null ? currentSnapshot.predictedPositionSeconds() : 0L));
        props.put("total", formatShortTime(currentSnapshot != null ? currentSnapshot.durationSeconds() : 0L));
        props.put("progress", currentSnapshot != null && currentSnapshot.durationSeconds() > 0
                ? ScalarInterpolation.clampUnitIeee((float) currentSnapshot.predictedPositionSeconds()
                        / (float) currentSnapshot.durationSeconds())
                : 0f);
        props.put("playing", currentSnapshot != null && currentSnapshot.isPlaying());
        props.put("supportsSeek", currentSnapshot != null && currentSnapshot.supportsSeek());
        props.put("progressHover", progressHover);
        props.put("progressPress", progressPress);
        props.put("progressX", progressX - x);
        props.put("progressY", progressY - y);
        props.put("progressW", progressW);
        props.put("progressBaseH", PROGRESS_H);
        props.put("progressUnit", 1f);
        props.put("progressBg", hex(PROGRESS_BG));
        props.put("waveColors", List.of(
                hex(wavePaletteColors[0] | 0xFF000000),
                hex(wavePaletteColors[1] | 0xFF000000),
                hex(wavePaletteColors[2] | 0xFF000000)));

        Identifier artwork = currentSnapshot != null ? currentSnapshot.artworkTexture() : null;
        props.put("artworkTexture", artwork != null ? artwork.toString() : "");

        int accent = uiAccent;
        int accentSoft = uiAccentSoft;
        int primary = uiTextPrimary;
        int secondary = uiTextSecondary;
        int muted = uiTextMuted;
        props.put("accent", hex(accent));
        props.put("accentSoft", hex(accentSoft));
        props.put("phosphor", hex(accent));
        props.put("phosphorDim", hex(accentSoft));
        props.put("matrixOff", hex(mixColor(accent, 0xFF000000, 0.55f)));
        props.put("displayBg", hex(0xFF000000));
        props.put("textPrimary", hex(primary));
        props.put("textSecondary", hex(secondary));
        props.put("textMuted", hex(muted));
        props.put("contextFill", hex(0x5C000000));
        props.put("contextStroke", hex(0x1AFFFFFF));
        props.put("timeFill", hex(0x7A000000));
        props.put("timeStroke", hex(0x1AFFFFFF));
        props.put("pvpFill", hex(HudRenderUtil.scaleAlpha(STATUS_PVP, 0.86f)));
        props.put("pvpStroke", hex(HudRenderUtil.scaleAlpha(
                mixColor(STATUS_PVP, 0xFFFFFFFF, 0.32f), 0.34f)));

        props.put("shuffleX", shuffleX - x);
        props.put("shuffleY", shuffleY - y);
        props.put("prevX", prevX - x);
        props.put("prevY", prevY - y);
        props.put("playX", playX - x);
        props.put("playY", playY - y);
        props.put("nextX", nextX - x);
        props.put("nextY", nextY - y);
        props.put("repeatX", repeatX - x);
        props.put("repeatY", repeatY - y);
        props.put("controlSize", controlSize);
        props.put("showShuffle", currentSnapshot != null && currentSnapshot.supportsShuffle());
        props.put("showRepeat", currentSnapshot != null && currentSnapshot.supportsRepeat());
        props.put("shuffleHover", shuffleHover);
        props.put("prevHover", prevHover);
        props.put("playHover", playHover);
        props.put("nextHover", nextHover);
        props.put("repeatHover", repeatHover);
        props.put("shufflePress", shufflePress);
        props.put("prevPress", prevPress);
        props.put("playPress", playPress);
        props.put("nextPress", nextPress);
        props.put("repeatPress", repeatPress);
        props.put("iconShuffle", iconString(ICON_SHUFFLE));
        props.put("iconPrev", iconString(ICON_PREV));
        props.put("iconPlay", iconString(currentSnapshot != null && currentSnapshot.isPlaying() ? ICON_PAUSE : ICON_PLAY));
        props.put("iconNext", iconString(ICON_NEXT));
        boolean shuffleActive = currentSnapshot != null && currentSnapshot.supportsShuffle()
                && currentSnapshot.isShuffleActive();
        RepeatMode repeatMode = currentSnapshot != null ? currentSnapshot.repeatMode() : RepeatMode.OFF;
        boolean repeatActive = currentSnapshot != null && currentSnapshot.supportsRepeat()
                && (repeatMode == RepeatMode.ALL || repeatMode == RepeatMode.ONE);
        props.put("shuffleActive", shuffleActive);
        props.put("repeatActive", repeatActive);
        props.put("shuffleColor", hex(shuffleActive ? accent : secondary));
        props.put("repeatColor", hex(repeatActive ? accent : secondary));
        props.put("repeatAsset", repeatSvg(currentSnapshot));
        return props;
    }

    private float titleScrollSeconds(String title, String artist, long durationSeconds) {
        String key = (title != null ? title : "") + "\u0000" + (artist != null ? artist : "");
        long now = Util.getMillis();
        if (!key.equals(titleScrollKey)) {
            titleScrollKey = key;
            titleScrollStartMs = now;
            return 0.0f;
        }
        return Math.max(0.0f, (now - titleScrollStartMs) / 1000.0f);
    }

    private UiScriptModule ensureModule() {
        if (mc == null || mc.getResourceManager() == null) return null;
        if (!moduleHandle.ensureLoaded(mc.getResourceManager())) {
            HudScriptLayouts.reportLoadError(moduleHandle);
            return null;
        }
        moduleHandle.consumeChanged();
        return moduleHandle.module();
    }

    private void resetScriptRuntime() {
        scriptRuntime.reset();
    }

    private IslandMode resolveMode(MediaSessionService.Snapshot snapshot) {
        if (snapshot != null && snapshot.hasSession()) return IslandMode.MUSIC;
        if (PvpState.isActive()) return IslandMode.PVP;
        return IslandMode.TIME;
    }

    private IslandMetrics measureMetrics(TextRenderer titleRenderer,
                                         TextRenderer valueRenderer) {
        float pvpTimerW = reservedTimeWidth(valueRenderer, formatSecondsOnly(predictedPvpSeconds()), 0.84f);
        float pvpWidth = 24f + pvpTimerW;

        String title = currentSnapshot != null ? currentSnapshot.title() : "";
        float titleW = measureWidth(titleRenderer, title, 0.82f);
        String compactElapsed = formatShortTime(currentSnapshot != null
                ? currentSnapshot.predictedPositionSeconds() : 0L);
        float elapsedW = reservedTimeWidth(valueRenderer, compactElapsed, 0.72f);
        float musicWidth = 10f + elapsedW + 18f + COMPACT_ART + COMPACT_GAP + titleW
                + COMPACT_GAP + COMPACT_WAVE_W + 10f;
        return new IslandMetrics(pvpWidth, clamp(musicWidth, 226f, 308f));
    }

    private void updateMusicControls(float drawX, float drawY, float width, TextRenderer valueRenderer) {
        progressX = drawX + EXPANDED_PAD_X;
        progressW = Math.max(0f, width - EXPANDED_PAD_X * 2f);
        progressY = drawY + PROGRESS_Y;
        float timeH = measureHeight(valueRenderer, 0.80f);

        controlSize = CONTROL_SIZE;
        float controlGap = CONTROL_GAP;
        boolean showShuffle = currentSnapshot != null && currentSnapshot.supportsShuffle();
        boolean showRepeat = currentSnapshot != null && currentSnapshot.supportsRepeat();
        int activeControls = 3 + (showShuffle ? 1 : 0) + (showRepeat ? 1 : 0);
        float totalControlsW = controlSize * activeControls + controlGap * Math.max(0, activeControls - 1);
        float controlsX = drawX + (width - totalControlsW) * 0.5f;
        float controlsY = progressY + PROGRESS_H + timeH + CONTROL_ROW_GAP_Y;
        float cursorX = controlsX;

        if (showShuffle) {
            shuffleX = cursorX;
            shuffleY = controlsY;
            cursorX += controlSize + controlGap;
        } else {
            shuffleX = shuffleY = 0f;
        }
        prevX = cursorX;
        prevY = controlsY;
        cursorX += controlSize + controlGap;
        playX = cursorX;
        playY = controlsY;
        cursorX += controlSize + controlGap;
        nextX = cursorX;
        nextY = controlsY;
        cursorX += controlSize + controlGap;
        if (showRepeat) {
            repeatX = cursorX;
            repeatY = controlsY;
        } else {
            repeatX = repeatY = 0f;
        }
    }

    private boolean isInteractiveScreen(Screen screen) {
        return screen instanceof ChatScreen
                || screen instanceof GuiWorkspaceScreen
                || isScreenOverlayAllowed(screen);
    }

    private boolean isScreenOverlayAllowed(Screen screen) {
        if (screen == null || screen instanceof ChatScreen || screen instanceof GuiWorkspaceScreen) return false;
        return !isSettingsLikeScreen(screen);
    }

    private float bossBarOffset(int logicalScreenH) {
        if (mc == null || mc.gui == null || mc.getWindow() == null) return 0f;
        BossHealthOverlay bossBarHud = mc.gui.hud.getBossOverlay();
        if (bossBarHud == null) return 0f;
        Map<UUID, LerpingBossEvent> bars;
        try {
            bars = ((BossHealthOverlayAccessor) bossBarHud).getBars();
        } catch (Throwable ignored) {
            return 0f;
        }
        if (bars == null || bars.isEmpty()) return 0f;

        int scaledH = Math.max(1, mc.getWindow().getGuiScaledHeight());
        int rows = 0;
        int y = 12;
        for (LerpingBossEvent ignored : bars.values()) {
            rows++;
            y += 19;
            if (y >= scaledH / 3) break;
        }
        if (rows <= 0) return 0f;

        float bossBottomScaled = 17f + 19f * (rows - 1);
        float hudScale = HudScale.scale(mc.getWindow().getWidth(), mc.getWindow().getHeight());
        float windowScale = (float) mc.getWindow().getGuiScale();
        float bossBottomLogical = (bossBottomScaled + 8f) * windowScale / Math.max(0.001f, hudScale);
        return Math.max(0f, Math.min(logicalScreenH * 0.30f, bossBottomLogical) - TOP_Y);
    }

    private void drawFallback(UiDrawContext renderer,
                              float drawX,
                              float drawY,
                              float drawWidth,
                              float drawHeight,
                              float radius,
                              float alpha) {
        renderer.submit(UiGlowComponent.roundedRectSoftShadow(
                drawX, drawY, drawWidth, drawHeight, radius, SHADOW_BLUR_CLOSED, 1f,
                HudRenderUtil.scaleAlpha(0xFF000000, alpha)));
    }

    private float logicalMouseX() {
        if (mc == null || mc.getWindow() == null) return -1.0e6f;
        int fbw = mc.getWindow().getWidth();
        int fbh = mc.getWindow().getHeight();
        float uiScale = HudScale.scale(fbw, fbh);
        return HudScale.toVirtual((float) combatant.client.input.MousePosition.xpos(mc), uiScale);
    }

    private float logicalMouseY() {
        if (mc == null || mc.getWindow() == null) return -1.0e6f;
        int fbw = mc.getWindow().getWidth();
        int fbh = mc.getWindow().getHeight();
        float uiScale = HudScale.scale(fbw, fbh);
        return HudScale.toVirtual((float) combatant.client.input.MousePosition.ypos(mc), uiScale);
    }

    private void updateInteractionAnimation(Screen currentScreen, float dt, float mx, float my) {
        float decaySpeed = 16.0f;
        progressPress = ScalarInterpolation.stepByRateIeee(progressPress, 0f, dt, decaySpeed);
        shufflePress = ScalarInterpolation.stepByRateIeee(shufflePress, 0f, dt, decaySpeed);
        prevPress = ScalarInterpolation.stepByRateIeee(prevPress, 0f, dt, decaySpeed);
        playPress = ScalarInterpolation.stepByRateIeee(playPress, 0f, dt, decaySpeed);
        nextPress = ScalarInterpolation.stepByRateIeee(nextPress, 0f, dt, decaySpeed);
        repeatPress = ScalarInterpolation.stepByRateIeee(repeatPress, 0f, dt, decaySpeed);

        boolean interactive = isInteractiveScreen(currentScreen);
        if (!interactive) {
            progressHover = ScalarInterpolation.stepByRateIeee(progressHover, 0f, dt, 14f);
            shuffleHover = ScalarInterpolation.stepByRateIeee(shuffleHover, 0f, dt, 14f);
            prevHover = ScalarInterpolation.stepByRateIeee(prevHover, 0f, dt, 14f);
            playHover = ScalarInterpolation.stepByRateIeee(playHover, 0f, dt, 14f);
            nextHover = ScalarInterpolation.stepByRateIeee(nextHover, 0f, dt, 14f);
            repeatHover = ScalarInterpolation.stepByRateIeee(repeatHover, 0f, dt, 14f);
            clickGuiActiveHoverAnim = ScalarInterpolation.stepByRateIeee(clickGuiActiveHoverAnim, 0f, dt, 16f);
            return;
        }

        boolean clickGuiHover = currentTargetMode == IslandMode.CLICKGUI
                && clickGuiGeometry != null
                && clickGuiGeometry.hit(mx, my) == clickGuiGeometry.activeIndex();
        clickGuiActiveHoverAnim = ScalarInterpolation.stepByRateIeee(
                clickGuiActiveHoverAnim, clickGuiHover ? 1f : 0f, dt, 16f);
        clickGuiActiveHoverAnim = ScalarInterpolation.snapWithinIeee(
                clickGuiActiveHoverAnim, clickGuiHover ? 1f : 0f, 0.002f);

        boolean music = currentTargetMode == IslandMode.MUSIC && contentMode == IslandMode.MUSIC;
        boolean expandedInteractive = music && expandAnim > 0.01f && controlSize > 0f;
        boolean showShuffle = currentSnapshot != null && currentSnapshot.supportsShuffle();
        boolean showRepeat = currentSnapshot != null && currentSnapshot.supportsRepeat();
        boolean seek = currentSnapshot != null && currentSnapshot.supportsSeek();

        progressHover = ScalarInterpolation.stepByRateIeee(progressHover,
                expandedInteractive && seek && progressW > 1f
                        && MediaProgressSlider.hit(mx, my, progressX, progressY, progressW, PROGRESS_H)
                        ? 1f : 0f, dt, 16f);
        shuffleHover = ScalarInterpolation.stepByRateIeee(shuffleHover,
                expandedInteractive && showShuffle && hit(mx, my, shuffleX, shuffleY, controlSize, controlSize)
                        ? 1f : 0f, dt, 16f);
        prevHover = ScalarInterpolation.stepByRateIeee(prevHover,
                expandedInteractive && hit(mx, my, prevX, prevY, controlSize, controlSize) ? 1f : 0f, dt, 16f);
        playHover = ScalarInterpolation.stepByRateIeee(playHover,
                expandedInteractive && hit(mx, my, playX, playY, controlSize, controlSize) ? 1f : 0f, dt, 16f);
        nextHover = ScalarInterpolation.stepByRateIeee(nextHover,
                expandedInteractive && hit(mx, my, nextX, nextY, controlSize, controlSize) ? 1f : 0f, dt, 16f);
        repeatHover = ScalarInterpolation.stepByRateIeee(repeatHover,
                expandedInteractive && showRepeat && hit(mx, my, repeatX, repeatY, controlSize, controlSize)
                        ? 1f : 0f, dt, 16f);
    }

    private void resetControls() {
        shuffleX = shuffleY = 0f;
        prevX = prevY = 0f;
        playX = playY = 0f;
        nextX = nextY = 0f;
        repeatX = repeatY = 0f;
        progressX = progressY = progressW = 0f;
        controlSize = 0f;
        shuffleHover = 0f;
        prevHover = 0f;
        playHover = 0f;
        nextHover = 0f;
        repeatHover = 0f;
        progressHover = 0f;
        shufflePress = 0f;
        prevPress = 0f;
        playPress = 0f;
        nextPress = 0f;
        repeatPress = 0f;
        progressPress = 0f;
    }

    private void updatePalette() {
        if (syncTheme.get()) {
            int accent = theme().accent();
            uiAccent = accent;
            uiAccentSoft = theme().accentSoft();
            uiTextPrimary = theme().textPrimary();
            uiTextSecondary = theme().textMuted();
            uiTextMuted = HudRenderUtil.mixColor(uiTextSecondary, 0xFF000000, 0.18f);
            return;
        }

        int accent = accentColor.getArgb() | 0xFF000000;
        uiAccent = accent;
        uiAccentSoft = mixColor(accent, 0xFF000000, 0.55f);
        uiTextPrimary = textColor.getArgb() | 0xFF000000;
        uiTextSecondary = mutedColor.getArgb() | 0xFF000000;
        uiTextMuted = mixColor(uiTextSecondary, 0xFF000000, 0.18f);
    }

    private void updateWavePalette() {
        byte[] artwork = currentSnapshot != null && currentSnapshot.media() != null
                ? currentSnapshot.media().artworkPng() : null;
        if (artwork == null || artwork.length == 0) {
            if (!paletteFallback || paletteFallbackAccent != uiAccent || paletteFallbackSoft != uiAccentSoft) {
                paletteFallback = true;
                paletteFallbackAccent = uiAccent;
                paletteFallbackSoft = uiAccentSoft;
                wavePaletteColors = DynamicIslandArtworkPalette.fallback(
                        HudRenderUtil.mixColor(uiAccent, uiAccentSoft, 0.35f),
                        HudRenderUtil.mixColor(uiAccent, 0xFFFFFFFF, 0.10f),
                        uiAccentSoft);
            }
            paletteArtworkRef = null;
            paletteArtworkLength = 0;
            paletteArtworkHash = 0;
            return;
        }
        if (!paletteFallback && paletteArtworkRef == artwork
                && paletteArtworkLength == artwork.length) {
            return;
        }
        int hash = Arrays.hashCode(artwork);
        if (!paletteFallback && paletteArtworkLength == artwork.length && paletteArtworkHash == hash) {
            paletteArtworkRef = artwork;
            return;
        }
        paletteArtworkRef = artwork;
        paletteArtworkLength = artwork.length;
        paletteArtworkHash = hash;
        paletteFallback = false;
        wavePaletteColors = DynamicIslandArtworkPalette.sample(artwork,
                HudRenderUtil.mixColor(uiAccent, uiAccentSoft, 0.35f),
                HudRenderUtil.mixColor(uiAccent, 0xFFFFFFFF, 0.10f),
                uiAccentSoft);
    }

    private float predictedPvpSeconds() {
        Float secondsLeft = PvpState.getSecondsLeft();
        if (!PvpState.isActive() || secondsLeft == null) return 0f;
        long sinceUpdate = Math.max(0L, Util.getMillis() - PvpState.getLastUpdateMs());
        return Math.max(0f, secondsLeft - sinceUpdate / 1000f);
    }

    private static int mixColor(int from, int to, float amount) {
        return HudRenderUtil.mixColor(from, to, amount);
    }

    private record WidthKey(TextRenderer renderer, String text, int scaleBits) {
    }

    private record WidthValue(float width, long expiresMs) {
    }

    private static final long WIDTH_CACHE_TTL_MS = 500L;
    private final java.util.HashMap<WidthKey, WidthValue> widthCache = new java.util.HashMap<>();

    private float measureWidth(TextRenderer renderer, String text, float scale) {
        if (renderer == null || text == null || text.isEmpty()) return 0f;
        long nowMs = Util.getMillis();
        WidthKey key = new WidthKey(renderer, text, Float.floatToIntBits(scale));
        WidthValue cached = widthCache.get(key);
        if (cached != null && cached.expiresMs() > nowMs) return cached.width();
        renderer.begin(scale, true, false);
        try {
            float width = (float) renderer.getWidth(text, false);
            if (widthCache.size() >= 32) widthCache.clear();
            widthCache.put(key, new WidthValue(width, nowMs + WIDTH_CACHE_TTL_MS));
            return width;
        } finally {
            renderer.end();
        }
    }

    private float measureHeight(TextRenderer renderer, float scale) {
        if (renderer == null) return 0f;
        renderer.begin(scale, true, false);
        try {
            return (float) renderer.getHeight(false);
        } finally {
            renderer.end();
        }
    }

    private float reservedTimeWidth(TextRenderer renderer, String text, float scale) {
        return measureWidth(renderer, reserveTimeTemplate(text), scale);
    }

    private String reserveTimeTemplate(String text) {
        if (text == null || text.isEmpty()) return "0:00";
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            out.append(Character.isDigit(c) ? '8' : c);
        }
        return out.toString();
    }

    private enum IslandMode {
        TIME,
        MUSIC,
        PVP,
        CLICKGUI
    }

    private record IslandMetrics(float pvpWidth, float musicCompactWidth) {
    }
}
