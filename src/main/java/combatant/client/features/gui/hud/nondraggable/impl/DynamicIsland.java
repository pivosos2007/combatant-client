/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.hud.nondraggable.impl;

import combatant.client.config.ConfigSingleton;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.ModeValue;
import combatant.client.config.values.NumberValue;
import combatant.client.config.values.RGBAColorValue;
import combatant.client.config.values.RGBColorValue;
import combatant.client.features.gui.clickgui.ClickGuiRenderer;
import combatant.client.features.gui.clickgui.ClickGuiScreen;
import combatant.client.features.gui.hud.AbstractHudElement;
import combatant.client.features.gui.hud.HudElementRegister;
import combatant.client.features.gui.hud.HudRenderUtil;
import combatant.client.features.gui.hud.script.HudScriptLayouts;
import combatant.client.features.module.Modules;
import combatant.client.features.module.modules.misc.ClickGui;
import combatant.client.mixins.accessors.BossHealthOverlayAccessor;
import combatant.client.runtime.animation.easing.Easing;
import combatant.client.runtime.animation.interpolation.ScalarInterpolation;
import combatant.client.util.FastFps;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.core.RenderPhase;
import combatant.client.render.engine.core.RenderPhaseScope;
import combatant.client.render.engine.core.ViewportContext;
import combatant.client.render.engine.math.HudScale;
import combatant.client.render.engine.renderer.FullScreenRenderer;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.draw.LayoutRender2D;
import combatant.client.render.engine.renderer.ui.primitive.UiBlurComponent;
import combatant.client.render.engine.renderer.ui.primitive.UiBoxComponent;
import combatant.client.render.engine.renderer.ui.primitive.UiRectComponent;
import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.core.UiDynamicPatchBuffer;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.render.UiProjectionMode;
import combatant.client.render.engine.renderer.ui.runtime.render.UiRenderContext;
import combatant.client.render.engine.renderer.ui.runtime.script.CachedUiScriptRuntime;
import combatant.client.render.engine.renderer.ui.runtime.script.UiScriptColor;
import combatant.client.render.engine.renderer.ui.runtime.script.UiScriptModule;
import combatant.client.render.engine.renderer.ui.runtime.script.UiScriptModuleHandle;
import combatant.client.render.engine.renderer.ui.runtime.script.UiScriptProps;
import combatant.client.render.engine.text.BuiltinFontCatalog;
import combatant.client.render.engine.text.TextRenderer;
import combatant.client.runtime.RuntimeGate;
import combatant.client.util.media.MediaSessionService;
import combatant.client.util.media.RepeatMode;
import combatant.client.util.pvp.PvpState;
import combatant.client.util.resources.asset.UiScriptAsset;
import combatant.client.util.screen.ClientScreen;
import combatant.client.util.text.FastFormat;
import java.time.LocalTime;
import java.util.ArrayList;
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
@ConfigSingleton
public final class DynamicIsland extends AbstractHudElement {
    public static final DynamicIsland INSTANCE = new DynamicIsland();
    private static final float TOP_Y = 18f;
    private static final float CLOSED_HEIGHT = 35f;
    private static final float EXPANDED_HEIGHT = 98f;
    private static final float CLOSED_CHAMFER = 4.5f;
    private static final float EXPANDED_CHAMFER = 6.5f;

    private static final float TIME_WIDTH = 82f;
    private static final float PVP_MIN_WIDTH = 84f;
    private static final float PVP_MAX_WIDTH = 108f;
    private static final float MUSIC_EXPANDED_WIDTH = 338f;

    private static final float COMPACT_STATUS_W = 50f;
    private static final float EXPANDED_PAD_X = 13f;
    private static final float PROGRESS_H = 5f;
    private static final float CONTROL_SIZE = 27f;
    private static final float CONTROL_GAP = 7f;
    private static final float CONTROL_TIME_GAP = 10f;
    private static final float CONTROL_ROW_GAP_Y = -5f;

    private static final int ICON_PAUSE = 0xEA02;
    private static final int ICON_PLAY = 0xEA03;
    private static final int ICON_PREV = 0xEA04;
    private static final int ICON_NEXT = 0xEA05;
    private static final int ICON_SHUFFLE = 0xEA06;

    private static final int STATUS_PVP = 0xFFFF6368;

    private final Minecraft mc = Minecraft.getInstance();
    private final MediaSessionService mediaService = MediaSessionService.get();
    private final BooleanValue syncTheme =
            bool("dynamic_island_sync_theme", true);
    private final ModeValue panelStyle =
            visibleWhen(mode("dynamic_island_panel_style", HudRenderUtil.PANEL_STYLE_DEFAULT, new String[]{HudRenderUtil.PANEL_STYLE_DEFAULT, HudRenderUtil.PANEL_STYLE_ACCENT, HudRenderUtil.PANEL_STYLE_GRADIENT}), () -> this.syncTheme.get());
    private final NumberValue<Integer> themeMix =
            visibleWhen(num("dynamic_island_theme_mix", 100, 0, 100), () -> this.syncTheme.get());
    private final NumberValue<Integer> themeGradientStrength =
            visibleWhen(num("dynamic_island_theme_gradient_strength", 72, 0, 100), () -> this.syncTheme.get() && HudRenderUtil.PANEL_STYLE_GRADIENT.equals(this.panelStyle.get()));
    private final NumberValue<Integer> themeAlpha =
            visibleWhen(num("dynamic_island_theme_alpha", 200, 0, 255), () -> this.syncTheme.get());
    private final BooleanValue blur =
            bool("dynamic_island_blur", true);
    private final NumberValue<Integer> blurAlpha =
            visibleWhen(num("dynamic_island_blur_alpha", 120, 0, 255), () -> this.blur.get());
    private final RGBAColorValue bgColor =
            visibleWhen(color("dynamic_island_bg", "#E614171D"), () -> !this.syncTheme.get());
    private final RGBColorValue accentColor =
            visibleWhen(colorNoAlpha("dynamic_island_accent", "#6E8DFF"), () -> !this.syncTheme.get());
    private final RGBColorValue textColor =
            visibleWhen(colorNoAlpha("dynamic_island_text", "#F5F7FA"), () -> !this.syncTheme.get());
    private final RGBColorValue mutedColor =
            visibleWhen(colorNoAlpha("dynamic_island_muted", "#A9B1BC"), () -> !this.syncTheme.get());

    private final UiScriptModuleHandle moduleHandle = HudScriptLayouts.handle(DynamicIsland.class);
    private final CachedUiScriptRuntime scriptRuntime = new CachedUiScriptRuntime(HudScriptLayouts.runtimeReporter());
    private final AlphaColorCache alphaColors = new AlphaColorCache();
    private final DynamicPatchCache patchCache = new DynamicPatchCache();
    private BoundsCache boundsCache;
    private static final String[] PROGRESS_DOT_KEYS = keys("music:progress:dot:", 32);
    private static final String[] WAVE_KEYS = keys("wave:", 3);
    private static final String[] CLICKGUI_TAB_KEYS = keys("clickgui:tab:", 16);
    private static final String[] CLICKGUI_SEP_KEYS = keys("clickgui:separator:", 16);
    private static final String ICON_SHUFFLE_STR = iconString(ICON_SHUFFLE);
    private static final String ICON_PREV_STR = iconString(ICON_PREV);
    private static final String ICON_PAUSE_STR = iconString(ICON_PAUSE);
    private static final String ICON_PLAY_STR = iconString(ICON_PLAY);
    private static final String ICON_NEXT_STR = iconString(ICON_NEXT);
    private int cachedClockMinute = -1;
    private String cachedClockText = "00:00";
    private long cachedPvpSeconds = Long.MIN_VALUE;
    private String cachedPvpText = "PVP 00";
    private String cachedPvpTemplate = "PVP 88";
    private long cachedElapsedSeconds = Long.MIN_VALUE;
    private String cachedElapsedText = "0:00";
    private long cachedTotalSeconds = Long.MIN_VALUE;
    private String cachedTotalText = "0:00";
    private TextRenderer cachedHeightRenderer;
    private int cachedHeightScaleBits;
    private float cachedHeightValue;

    private float visibilityAnim;
    private float expandAnim;
    private float widthAnim = -1f;
    private float mainWidthAnim = -1f;
    private float heightAnim = -1f;
    private boolean expanded;
    private boolean clickGuiShellVisible;
    private String titleScrollKey = "";
    private long titleScrollStartMs;

    private IslandMode currentMode = IslandMode.TIME;
    private MediaSessionService.Snapshot currentSnapshot = MediaSessionService.Snapshot.empty(MediaSessionService.isMediaAvailable());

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
    private float bodyHover;
    private float bodyPress;
    private float ledSignalEnvelope;
    private float progressHover;
    private float progressPress;
    private float mainBodyX;
    private float mainBodyY;
    private float mainBodyW;
    private float mainBodyH;
    private float progressX;
    private float progressY;
    private float progressW;

    private int uiDisplayBg;
    private int uiDisplayBgStart;
    private int uiDisplayBgEnd;
    private float uiDisplayBgAngle = 90.0f;
    private int uiPhosphor;
    private int uiPhosphorDim;
    private int uiMatrixOff;
    private int uiTextPrimary;
    private int uiTextSecondary;

    private DynamicIsland() {
        super("dynamic_island", "Dynamic Island", "hud.static.dynamic_island.description", true);
    }

    public static boolean shouldRenderInScreenOverlay(Screen screen) {
        return INSTANCE != null && INSTANCE.isScreenOverlayAllowed(screen);
    }

    public static void renderScreenOverlay(GuiGraphicsExtractor ctx, float tickDelta) {
        INSTANCE.renderScreenOverlayInternal(ctx, tickDelta);
    }

    public static void renderClickGuiShell(UiDrawContext renderer,
                                           TextRenderer textRenderer,
                                           GuiGraphicsExtractor ctx,
                                           float tickDelta,
                                           int screenW,
                                           int screenH) {
        if (INSTANCE == null || !INSTANCE.isEnabled() || !INSTANCE.clickGuiEnabled()) return;
        if (!(ClientScreen.current() instanceof ClickGuiScreen)) return;
        INSTANCE.renderEngineInternal(renderer, textRenderer, ctx, tickDelta, screenW, screenH, true);
    }

    public static boolean shouldOwnClickGuiTabShell() {
        if (INSTANCE == null || !INSTANCE.isEnabled() || !INSTANCE.clickGuiEnabled()) return false;
        return ClientScreen.current() instanceof ClickGuiScreen;
    }

    private static String[] keys(String prefix, int count) {
        String[] out = new String[count];
        for (int i = 0; i < count; i++) out[i] = prefix + i;
        return out;
    }

    private static String tabKey(int index) {
        return index < CLICKGUI_TAB_KEYS.length ? CLICKGUI_TAB_KEYS[index] : "clickgui:tab:" + index;
    }

    private static String sepKey(int index) {
        return index < CLICKGUI_SEP_KEYS.length ? CLICKGUI_SEP_KEYS[index] : "clickgui:separator:" + index;
    }

    private String cachedClock(LocalTime time) {
        int minuteKey = time.getHour() * 60 + time.getMinute();
        if (minuteKey != cachedClockMinute) {
            cachedClockMinute = minuteKey;
            cachedClockText = formatClock(time);
        }
        return cachedClockText;
    }

    private String cachedPvp(float seconds) {
        long remaining = Math.max(0L, (long) Math.ceil(Math.max(0f, seconds)));
        if (remaining != cachedPvpSeconds) {
            cachedPvpSeconds = remaining;
            cachedPvpText = remaining < 100L ? "PVP " + FastFormat.pad2(remaining) : "PVP " + remaining;
            cachedPvpTemplate = reserveTimeTemplate(cachedPvpText);
        }
        return cachedPvpText;
    }

    private String cachedElapsed(long seconds) {
        long clamped = Math.max(0L, seconds);
        if (clamped != cachedElapsedSeconds) {
            cachedElapsedSeconds = clamped;
            cachedElapsedText = formatShortTime(clamped);
        }
        return cachedElapsedText;
    }

    private String cachedTotal(long seconds) {
        long clamped = Math.max(0L, seconds);
        if (clamped != cachedTotalSeconds) {
            cachedTotalSeconds = clamped;
            cachedTotalText = formatShortTime(clamped);
        }
        return cachedTotalText;
    }

    private String alphaHex(int argb, float amount) {
        return alphaColors.get(argb, amount);
    }

    private static final class AlphaColorCache {
        private static final int SIZE = 128;
        private static final int MASK = SIZE - 1;
        private final long[] keys = new long[SIZE];
        private final String[] values = new String[SIZE];

        String get(int argb, float amount) {
            int scaledAlpha = Math.round(((argb >>> 24) & 0xFF) * clamp01(amount));
            int scaledArgb = (argb & 0x00FFFFFF) | (scaledAlpha << 24);
            long key = (scaledArgb & 0xFFFFFFFFL) + 1L;
            int slot = (scaledArgb * 0x9E3779B9) >>> 25;
            if (keys[slot & MASK] == key && values[slot & MASK] != null) return values[slot & MASK];
            String encoded = UiScriptColor.hex(scaledArgb);
            keys[slot & MASK] = key;
            values[slot & MASK] = encoded;
            return encoded;
        }
    }

    private void putControlBounds(BoundsCache cache,
                                  String key,
                                  float cx,
                                  float cy,
                                  float size,
                                  float press) {
        float down = clamp01(press);
        float haloSize = size * (1.0f - 0.055f * down);
        float haloOffset = (size - haloSize) * 0.5f;
        float iconScale = 1.0f - 0.08f * down;
        float iconW = size * iconScale;
        float iconH = Math.max(0.0f, (size - 4.0f) * iconScale);
        cache.set(key + ":hover", cx - 1.0f + haloOffset, cy - 1.0f + haloOffset, haloSize + 2.0f, haloSize + 2.0f);
        cache.set(key, cx + (size - iconW) * 0.5f, cy + 4.0f + ((size - 4.0f) - iconH) * 0.5f, iconW, iconH);
        cache.set(key + ":active", cx + size * 0.43f, cy + size - 2.5f, size * 0.14f, 1.5f);
    }

    private void putSvgControlBounds(BoundsCache cache,
                                     String key,
                                     float cx,
                                     float cy,
                                     float size,
                                     float press) {
        float down = clamp01(press);
        float haloSize = size * (1.0f - 0.055f * down);
        float haloOffset = (size - haloSize) * 0.5f;
        float iconSize = Math.max(0.0f, size * 0.74f * (1.0f - 0.08f * down));
        cache.set(key + ":hover", cx - 1.0f + haloOffset, cy - 1.0f + haloOffset, haloSize + 2.0f, haloSize + 2.0f);
        cache.set(key, cx + (size - iconSize) * 0.5f, cy + (size - iconSize) * 0.5f, iconSize, iconSize);
        cache.set(key + ":active", cx + size * 0.43f, cy + size - 2.5f, size * 0.14f, 1.5f);
    }

    private void patchControlDynamic(UiDynamicPatchBuffer patches,
                                     String key,
                                     String hoverKey,
                                     String activeKey,
                                     String icon,
                                     int iconArgb,
                                     int phosphorArgb,
                                     float expandedAlpha,
                                     float hover,
                                     float press,
                                     boolean active) {
        String glowHex = alphaHex(phosphorArgb, expandedAlpha);
        patches.put(key, "text", icon);
        patches.put(key, "color", alphaHex(iconArgb, expandedAlpha));
        float focus = Math.max(0.0f, hover) + Math.max(0.0f, press) * 0.65f;
        patches.putFloat(key, "textGlowWidth", 1.5f + Math.min(1.0f, focus) * 0.7f);
        patches.putFloat(key, "textGlowStrength", (0.12f + Math.min(1.0f, focus) * 0.24f) * expandedAlpha);
        patches.put(key, "textGlowColor", glowHex);
        patchShapeColor(patches, hoverKey, alphaHex(phosphorArgb, focus * 0.13f * expandedAlpha));
        patchShapeColor(patches, activeKey, alphaHex(phosphorArgb, active ? 0.92f * expandedAlpha : 0.0f));
    }

    private void patchSvgControlDynamic(UiDynamicPatchBuffer patches,
                                        String key,
                                        String hoverKey,
                                        String activeKey,
                                        String asset,
                                        int iconArgb,
                                        int phosphorArgb,
                                        float expandedAlpha,
                                        float hover,
                                        float press,
                                        boolean active) {
        patches.put(key, "asset", asset);
        patches.put(key, "tint", alphaHex(iconArgb, expandedAlpha));
        float focus = Math.max(0.0f, hover) + Math.max(0.0f, press) * 0.65f;
        patchShapeColor(patches, hoverKey, alphaHex(phosphorArgb, focus * 0.13f * expandedAlpha));
        patchShapeColor(patches, activeKey, alphaHex(phosphorArgb, active ? 0.92f * expandedAlpha : 0.0f));
    }

    private static void patchShapeColor(UiDynamicPatchBuffer patches, String key, String color) {
        patches.put(key, "color", color);
        patches.put(key, "fill", color);
    }

    private static void patchPhosphorDynamic(UiDynamicPatchBuffer patches,
                                             String key,
                                             String text,
                                             String colorHex,
                                             float glowWidth,
                                             float glowStrength) {
        patches.put(key, "text", text);
        patches.put(key, "color", colorHex);
        patches.put(key, "textGlowColor", colorHex);
        patches.putFloat(key, "textGlowWidth", glowWidth);
        patches.putFloat(key, "textGlowStrength", glowStrength);
    }

    private static void patchClippedDynamic(UiDynamicPatchBuffer patches,
                                            String key,
                                            float measuredWidth,
                                            float boxWidth,
                                            float scrollTime,
                                            float delay,
                                            float speed,
                                            float fadeWidth) {
        float overflow = Math.max(0.0f, measuredWidth - Math.max(0.0f, boxWidth));
        float offset = overflow <= 1.0f ? 0.0f : Math.min(overflow, Math.max(0.0f, scrollTime - delay) * speed);
        patches.putFloat(key, "textOffsetX", -offset);
        patches.putBoolean(key, "textFade", overflow > 1.0f);
        patches.putFloat(key, "fadeLeft", offset > 0.5f ? fadeWidth : 0.0f);
        patches.putFloat(key, "fadeRight", overflow > 1.0f ? fadeWidth : 0.0f);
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

    private static float clamp01(float value) {
        return Math.max(0.0f, Math.min(1.0f, value));
    }

    private static String repeatSvg(MediaSessionService.Snapshot snapshot) {
        if (snapshot == null || !snapshot.supportsRepeat()) {
            return "repeat-off";
        }
        return snapshot.repeatMode() == RepeatMode.ONE ? "repeat-1" : "repeat";
    }

    private static boolean clickGuiEnabled() {
        ClickGui clickGui = Modules.get(ClickGui.class);
        return clickGui != null && clickGui.isEnabled();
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

    private static String formatPvpTelemetry(float seconds) {
        long remaining = Math.max(0L, (long) Math.ceil(Math.max(0f, seconds)));
        return remaining < 100L ? "PVP " + FastFormat.pad2(remaining) : "PVP " + remaining;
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

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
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
        return mc != null && isInteractiveScreen(ClientScreen.current()) && contains(mx, my);
    }

    @Override
    public boolean onMouseClicked(float mx, float my, int button) {
        if (mc == null || !isInteractiveScreen(ClientScreen.current())) return false;
        if (!contains(mx, my)) return false;
        if (currentMode != IslandMode.MUSIC || button != combatant.client.input.InputKeys.MOUSE_LEFT) return false;

        if (expandAnim > 0.01f) {
            if (progressW > 1.0f && currentSnapshot != null && currentSnapshot.supportsSeek()
                    && hit(mx, my, progressX - 2.0f, progressY - 5.0f, progressW + 4.0f, PROGRESS_H + 10.0f)) {
                float fraction = clamp01((mx - progressX) / progressW);
                long duration = Math.max(0L, currentSnapshot.durationSeconds());
                if (duration > 0L) {
                    mediaService.seekTo(Math.round(duration * fraction));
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

        // Context chips are part of the overall bounds but are not the toggle surface.
        if (hit(mx, my, mainBodyX, mainBodyY, mainBodyW, mainBodyH)) {
            bodyPress = 1.0f;
            expanded = !expanded;
            return true;
        }
        return false;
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
        // ClickGUI owns a single screen-stratum render path. Its shell is emitted from
        // ClickGuiRenderer after the active section, never as a later top overlay.
        if (currentScreen instanceof ClickGuiScreen) return;
        boolean clickGuiOverlay = isEnabled() && clickGuiEnabled();
        if (!clickGuiOverlay && !isScreenOverlayAllowed(currentScreen)) return;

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
        boolean clickGuiVisible = clickGuiEnabled();
        boolean clickGuiTabShellScreen = currentScreen instanceof ClickGuiScreen;
        // The tab-bar state (tab list, hover tests) is only meaningful while the ClickGUI shell is the
        // active screen; building it every frame for the always-on island was pure overhead.
        ClickGuiRenderer.ClickGuiIslandState clickGuiState = clickGuiVisible && clickGuiTabShellScreen
                ? ClickGuiRenderer.islandState()
                : null;
        boolean clickGuiBridge = isEnabled()
                && screenOverlayPass
                && clickGuiState != null
                && clickGuiState.lifecycle() > 0.001f
                && clickGuiState.tabBarW() > 1.0f;
        if (clickGuiVisible && clickGuiTabShellScreen && !clickGuiBridge) {
            clickGuiShellVisible = false;
            setBounds(0f, 0f, 0f, 0f);
            resetControls();
            return;
        }
        boolean shouldShow = clickGuiBridge
                || (isEnabled() && (screenOverlayPass ? isScreenOverlayAllowed(currentScreen) : currentScreen == null || chatOpen));
        currentSnapshot = mediaService.snapshot();
        currentMode = clickGuiBridge ? IslandMode.CLICKGUI : resolveMode(currentSnapshot);

        if (!isInteractiveScreen(currentScreen) || currentMode != IslandMode.MUSIC) {
            expanded = false;
        }

        float dt = FastFps.frameTiming().frameDeltaSeconds();
        visibilityAnim = ScalarInterpolation.stepByRateIeee(visibilityAnim, shouldShow ? 1f : 0f, dt, 10f);
        expandAnim = ScalarInterpolation.stepByRateIeee(expandAnim, expanded ? 1f : 0f, dt, 10f);
        visibilityAnim = ScalarInterpolation.snapWithinIeee(visibilityAnim, shouldShow ? 1f : 0f, 0.002f);
        expandAnim = ScalarInterpolation.snapWithinIeee(expandAnim, expanded ? 1f : 0f, 0.002f);
        clickGuiShellVisible = clickGuiBridge && visibilityAnim > 0.01f;

        if (!shouldShow && visibilityAnim <= 0.01f) {
            setBounds(0f, 0f, 0f, 0f);
            resetControls();
            return;
        }

        updatePalette();
        TextRenderer fallback = textRenderer != null ? textRenderer : TextRenderer.get();
        TextRenderer titleRenderer = BuiltinFontCatalog.ONEST_MEDIUM.renderer(fallback);
        TextRenderer valueRenderer = BuiltinFontCatalog.MATRIX_SANS_PRINT.renderer(fallback);
        TextRenderer metaRenderer = BuiltinFontCatalog.ONEST_REGULAR.renderer(fallback);

        IslandMetrics metrics = measureMetrics(titleRenderer, valueRenderer);
        float targetMainWidth = switch (currentMode) {
            case TIME -> TIME_WIDTH;
            case PVP -> clamp(metrics.pvpWidth, PVP_MIN_WIDTH, PVP_MAX_WIDTH);
            case MUSIC -> ScalarInterpolation.lerpClampedNativePrecision(metrics.musicCompactWidth, MUSIC_EXPANDED_WIDTH, expandAnim);
            case CLICKGUI -> clickGuiState.tabBarW();
        };
        float targetHeight = currentMode == IslandMode.CLICKGUI
                ? clickGuiState.tabBarH()
                : ScalarInterpolation.lerpClampedNativePrecision(CLOSED_HEIGHT, currentMode == IslandMode.MUSIC ? EXPANDED_HEIGHT : CLOSED_HEIGHT, expandAnim);

        if (currentMode == IslandMode.CLICKGUI) {
            // Tab geometry is authoritative and must remain 1:1.
            mainWidthAnim = targetMainWidth;
            heightAnim = targetHeight;
        } else {
            mainWidthAnim = mainWidthAnim < 0f ? targetMainWidth
                    : ScalarInterpolation.stepByRateIeee(mainWidthAnim, targetMainWidth, dt, 12f);
            heightAnim = heightAnim < 0f ? targetHeight
                    : ScalarInterpolation.stepByRateIeee(heightAnim, targetHeight, dt, 12f);
        }
        mainWidthAnim = ScalarInterpolation.snapWithinIeee(mainWidthAnim, targetMainWidth, 0.05f);
        heightAnim = ScalarInterpolation.snapWithinIeee(heightAnim, targetHeight, 0.05f);

        float drawMainWidth = mainWidthAnim;
        float drawHeight = heightAnim;
        float drawWidth = drawMainWidth;
        widthAnim = drawWidth;
        float drawX = currentMode == IslandMode.CLICKGUI
                ? clickGuiState.tabBarX()
                : (screenW - drawMainWidth) * 0.5f;
        float drawY = currentMode == IslandMode.CLICKGUI
                ? clickGuiState.tabBarY() - (1.0f - Easing.OUT_CUBIC.applyClampedIeee(clickGuiState.lifecycle())) * 18.0f
                : TOP_Y + bossBarOffset(screenH);
        float mainX = 0.0f;
        float alpha = Easing.OUT_CUBIC.applyClampedIeee(visibilityAnim);
        float bezelCut = currentMode == IslandMode.CLICKGUI
                ? CLOSED_CHAMFER
                : ScalarInterpolation.lerpClampedNativePrecision(CLOSED_CHAMFER, EXPANDED_CHAMFER, expandAnim);
        int accent = accentFor(currentMode);

        setBounds(drawX, drawY, drawWidth, drawHeight);
        mainBodyX = drawX + mainX;
        mainBodyY = drawY;
        mainBodyW = drawMainWidth;
        mainBodyH = drawHeight;

        float expandedContentAlpha = currentMode == IslandMode.MUSIC ? Easing.OUT_CUBIC.applyClampedIeee(expandAnim) : 0f;
        float compactContentAlpha = currentMode == IslandMode.MUSIC ? 1f - Easing.OUT_CUBIC.applyClampedIeee(expandAnim) : 0f;
        if (expandedContentAlpha > 0.01f) {
            updateMusicControls(drawX + mainX, drawY, drawMainWidth, valueRenderer);
        } else {
            resetControls();
        }
        updateInteractionAnimation(isInteractiveScreen(currentScreen), dt);
        updateLedSignal(dt);

        if (!renderScripted(renderer, fallback, titleRenderer, metaRenderer, ctx, tickDelta, screenW, screenH, drawWidth, drawHeight,
                drawMainWidth, mainX, alpha, compactContentAlpha, expandedContentAlpha, bezelCut, accent)) {
            drawFallback(renderer, drawX + mainX, drawY, drawMainWidth, drawHeight, bezelCut, alpha);
        }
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
                                   float alpha,
                                   float compactAlpha,
                                   float expandedAlpha,
                                   float bezelCut,
                                   int accent) {
        if (moduleHandle.isRuntimeBlocked()) return false;

        UiScriptModule loaded = ensureModule();
        if (loaded == null) return false;

        boolean pvpActive = PvpState.isActive();
        String mode = currentMode.name().toLowerCase(java.util.Locale.ROOT);
        Identifier artwork = currentSnapshot != null ? currentSnapshot.artworkTexture() : null;
        String artworkTexture = artwork != null ? artwork.toString() : "";
        boolean showShuffle = currentSnapshot != null && currentSnapshot.supportsShuffle();
        boolean showRepeat = currentSnapshot != null && currentSnapshot.supportsRepeat();
        boolean shuffleActive = showShuffle && currentSnapshot.isShuffleActive();
        RepeatMode repeatMode = currentSnapshot != null ? currentSnapshot.repeatMode() : RepeatMode.OFF;
        boolean repeatActive = showRepeat && (repeatMode == RepeatMode.ALL || repeatMode == RepeatMode.ONE);
        boolean playing = currentSnapshot != null && currentSnapshot.isPlaying();
        long duration = currentSnapshot != null ? currentSnapshot.durationSeconds() : 0L;
        long position = currentSnapshot != null ? currentSnapshot.predictedPositionSeconds() : 0L;
        float progress = duration > 0L ? ScalarInterpolation.clampUnitIeee((float) position / (float) duration) : 0f;
        String title = currentSnapshot != null ? currentSnapshot.title() : "";
        String artist = currentSnapshot != null ? currentSnapshot.artist() : "";
        String clockText = cachedClock(LocalTime.now());
        String pvpText = pvpActive ? cachedPvp(predictedPvpSeconds()) : "";
        String elapsedText = cachedElapsed(position);
        String totalText = cachedTotal(duration);
        ClickGuiRenderer.ClickGuiIslandState clickGuiState = currentMode == IslandMode.CLICKGUI
                ? ClickGuiRenderer.islandState() : null;
        int modePhosphor = currentMode == IslandMode.PVP
                ? HudRenderUtil.mixColor(accent, 0xFFFFFFFF, 0.12f) : uiPhosphor;
        int modePhosphorDim = currentMode == IslandMode.PVP
                ? HudRenderUtil.mixColor(modePhosphor, uiDisplayBg, 0.48f) : uiPhosphorDim;
        int modeMatrixOff = currentMode == IslandMode.PVP
                ? HudRenderUtil.mixColor(modePhosphor, uiDisplayBg, 0.86f) : uiMatrixOff;
        float titleWidthCompact = currentMode == IslandMode.MUSIC ? measureWidth(titleRenderer, title, 0.82f) : 0f;
        float titleWidthExpanded = currentMode == IslandMode.MUSIC ? measureWidth(titleRenderer, title, 0.86f) : 0f;
        float artistWidthExpanded = currentMode == IslandMode.MUSIC ? measureWidth(metaRenderer, artist, 0.72f) : 0f;
        float titleScrollTime = currentMode == IslandMode.MUSIC ? titleScrollSeconds(title, artist, duration) : 0f;
        boolean blurEnabled = blur.get();
        float blurStrength = blurAlpha.get() / 255.0f;
        String repeatAsset = showRepeat ? repeatSvg(currentSnapshot) : "repeat-off";

        patchCache.update(
                mode, width, height, mainWidth, mainX, alpha, compactAlpha, expandedAlpha, bezelCut,
                blurEnabled, blurStrength, pvpActive, artworkTexture, playing, progress,
                showShuffle, showRepeat, shuffleActive, repeatActive, repeatAsset,
                clockText, pvpText, title, artist, elapsedText, totalText,
                titleWidthCompact, titleWidthExpanded, artistWidthExpanded, titleScrollTime,
                modePhosphor, modePhosphorDim, modeMatrixOff, clickGuiState
        );

        long treeSignature = islandStructuralSignature(mode, blurEnabled, !artworkTexture.isEmpty(),
                pvpActive, expandAnim > 0.5f, showShuffle, showRepeat, clickGuiState);
        UiRuntime baked = scriptRuntime.bakeDynamic(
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
                () -> buildProps(
                        screenW, screenH, width, height, mainWidth, mainX,
                        alpha, compactAlpha, expandedAlpha, bezelCut, accent,
                        titleRenderer, metaRenderer
                ).asMap(),
                patchCache
        );
        if (baked == null) return false;
        BoundsCache cache = boundsCacheFor(boundsCache, baked);
        boundsCache = cache;
        // Apply animated geometry after runtime layout, which can restore the authored bounds.
        baked.render(new UiRenderContext(renderer, textRenderer, ctx, tickDelta, UiProjectionMode.UNSCALED_LOGICAL),
                () -> patchIslandBounds(cache, width, height, mainX, mainWidth, mode,
                        !artworkTexture.isEmpty(), pvpActive, playing, progress,
                        showShuffle, showRepeat, clickGuiState));
        return true;
    }

    private static BoundsCache boundsCacheFor(BoundsCache current, UiRuntime runtime) {
        if (current != null && current.runtime == runtime && current.revision == runtime.treeRevision()) {
            return current;
        }
        return new BoundsCache(runtime);
    }

    private long islandStructuralSignature(String mode,
                                           boolean blurEnabled,
                                           boolean hasArtwork,
                                           boolean pvpActive,
                                           boolean expandedLayout,
                                           boolean showShuffle,
                                           boolean showRepeat,
                                           ClickGuiRenderer.ClickGuiIslandState clickGuiState) {
        long h = 0xcbf29ce484222325L;
        h = CachedUiScriptRuntime.mix(h, mode);
        h = CachedUiScriptRuntime.mix(h, blurEnabled);
        h = CachedUiScriptRuntime.mix(h, hasArtwork);
        h = CachedUiScriptRuntime.mix(h, "music".equals(mode));
        h = CachedUiScriptRuntime.mix(h, pvpActive);
        h = CachedUiScriptRuntime.mix(h, expandedLayout);
        h = CachedUiScriptRuntime.mix(h, showShuffle);
        h = CachedUiScriptRuntime.mix(h, showRepeat);
        if (clickGuiState != null) {
            for (ClickGuiRenderer.ClickGuiIslandTab tab : clickGuiState.tabs()) {
                h = CachedUiScriptRuntime.mix(h, tab.label() == null ? "" : tab.label());
            }
        }
        return h;
    }

    private final class DynamicPatchCache implements CachedUiScriptRuntime.DynamicPatchFactory {
        String mode = "time";
        float width, height, mainWidth, mainX, alpha, compactAlpha, expandedAlpha, bezelCut;
        boolean blurEnabled, pvpActive, playing, showShuffle, showRepeat, shuffleActive, repeatActive;
        float blurStrength, progress, titleWidthCompact, titleWidthExpanded, artistWidthExpanded, titleScrollTime;
        String artworkTexture = "", repeatAsset = "repeat-off";
        String clockText = "00:00", pvpText = "", title = "", artist = "", elapsedText = "0:00", totalText = "0:00";
        int modePhosphor, modePhosphorDim, modeMatrixOff;
        ClickGuiRenderer.ClickGuiIslandState clickGuiState;

        void update(String mode, float width, float height, float mainWidth, float mainX,
                    float alpha, float compactAlpha, float expandedAlpha, float bezelCut,
                    boolean blurEnabled, float blurStrength, boolean pvpActive, String artworkTexture,
                    boolean playing, float progress, boolean showShuffle, boolean showRepeat,
                    boolean shuffleActive, boolean repeatActive, String repeatAsset,
                    String clockText, String pvpText, String title, String artist,
                    String elapsedText, String totalText,
                    float titleWidthCompact, float titleWidthExpanded, float artistWidthExpanded,
                    float titleScrollTime, int modePhosphor, int modePhosphorDim, int modeMatrixOff,
                    ClickGuiRenderer.ClickGuiIslandState clickGuiState) {
            this.mode = mode;
            this.width = width;
            this.height = height;
            this.mainWidth = mainWidth;
            this.mainX = mainX;
            this.alpha = alpha;
            this.compactAlpha = compactAlpha;
            this.expandedAlpha = expandedAlpha;
            this.bezelCut = bezelCut;
            this.blurEnabled = blurEnabled;
            this.blurStrength = blurStrength;
            this.pvpActive = pvpActive;
            this.artworkTexture = artworkTexture;
            this.playing = playing;
            this.progress = progress;
            this.showShuffle = showShuffle;
            this.showRepeat = showRepeat;
            this.shuffleActive = shuffleActive;
            this.repeatActive = repeatActive;
            this.repeatAsset = repeatAsset;
            this.clockText = clockText;
            this.pvpText = pvpText;
            this.title = title;
            this.artist = artist;
            this.elapsedText = elapsedText;
            this.totalText = totalText;
            this.titleWidthCompact = titleWidthCompact;
            this.titleWidthExpanded = titleWidthExpanded;
            this.artistWidthExpanded = artistWidthExpanded;
            this.titleScrollTime = titleScrollTime;
            this.modePhosphor = modePhosphor;
            this.modePhosphorDim = modePhosphorDim;
            this.modeMatrixOff = modeMatrixOff;
            this.clickGuiState = clickGuiState;
        }

        @Override
        public void write(UiDynamicPatchBuffer patches) {
            if (patches == null) return;
            float surfaceBlurAlpha = (blurEnabled ? blurStrength : 0.0f) * alpha;
            String phosphorHex = alphaColors.get(modePhosphor, 1.0f);
            patches.putFloat("shell:surface", "chamfer", bezelCut);
            patches.put("shell:surface", "fill", alphaHex(uiDisplayBg, alpha));
            patches.put("shell:surface", "startColor", alphaHex(uiDisplayBgStart, alpha));
            patches.put("shell:surface", "endColor", alphaHex(uiDisplayBgEnd, alpha));
            patches.putFloat("shell:surface", "angle", uiDisplayBgAngle);
            patches.put("shell:surface", "materialAccent", phosphorHex);
            patches.putFloat("shell:surface", "materialResponse", clamp01(ledSignalEnvelope));
            patches.putFloat("shell:surface", "blurAlpha", surfaceBlurAlpha);
            patches.putFloat("shell:surface", "blurBrightness", 1.0f);
            float shellInteraction = bodyHover * 0.025f + bodyPress * 0.045f;
            patches.put("shell:interaction", "fill", alphaHex(modePhosphor, shellInteraction * alpha));

            if ("time".equals(mode)) {
                patchPhosphorDynamic(patches, "time", clockText, alphaHex(modePhosphor, alpha), 2.0f, 0.24f);
                return;
            }
            if ("pvp".equals(mode)) {
                patchPhosphorDynamic(patches, "pvp:timer", pvpText, alphaHex(modePhosphor, alpha), 2.0f, 0.30f);
                return;
            }
            if ("clickgui".equals(mode)) {
                patches.put("clickgui:active", "startColor", alphaHex(modePhosphorDim, alpha * 0.82f));
                patches.put("clickgui:active", "endColor", alphaHex(modePhosphor, alpha * 0.30f));
                patches.put("clickgui:active", "stroke", alphaHex(modePhosphor, alpha * 0.22f));
                if (clickGuiState != null) {
                    List<ClickGuiRenderer.ClickGuiIslandTab> tabs = clickGuiState.tabs();
                    for (int i = 0, n = tabs.size(); i < n; i++) {
                        ClickGuiRenderer.ClickGuiIslandTab tab = tabs.get(i);
                        float textAlpha = tab.active() ? 1.0f : (tab.hovered() ? 0.88f : 0.62f);
                        String tk = tabKey(i);
                        patches.put(tk, "text", tab.label());
                        patches.put(tk, "color", alphaHex(tab.active() || tab.hovered() ? uiTextPrimary : uiTextSecondary, alpha * textAlpha));
                        if (i > 0) {
                            patches.put(sepKey(i), "fill", alphaHex(modeMatrixOff, alpha * 0.34f));
                        }
                    }
                }
                return;
            }

            // Music mode
            float compactVisible = alpha * compactAlpha;
            String compactPhosphor = alphaHex(modePhosphor, compactVisible);
            patchPhosphorDynamic(patches, "music:clock:compact", clockText, compactPhosphor, 1.7f, 0.20f);
            patches.put("music:title:compact", "text", title);
            patches.put("music:title:compact", "color", alphaHex(uiTextPrimary, compactVisible));
            float compactTitleW = Math.max(0.0f, mainWidth - 82.0f - (pvpActive ? 50.0f : 24.0f) - 7.0f);
            patchClippedDynamic(patches, "music:title:compact", titleWidthCompact, compactTitleW, titleScrollTime, 1.0f, 18.0f, 15.0f);
            patches.put("music:divider", "fill", alphaHex(modePhosphorDim, 0.46f * compactVisible));
            if (pvpActive) {
                patchPhosphorDynamic(patches, "music:pvp:compact", pvpText, compactPhosphor, 1.8f, 0.28f);
            } else {
                patches.put(WAVE_KEYS[0], "fill", alphaHex(modePhosphor, 0.64f * compactVisible));
                patches.put(WAVE_KEYS[1], "fill", alphaHex(modePhosphor, 0.74f * compactVisible));
                patches.put(WAVE_KEYS[2], "fill", alphaHex(modePhosphor, 0.84f * compactVisible));
            }
            boolean hasArtwork = !artworkTexture.isEmpty();
            if (hasArtwork) {
                patches.put("artwork:compact", "asset", artworkTexture);
                patches.put("artwork:compact", "tint", alphaHex(0xFFFFFFFF, compactVisible));
            } else {
                patches.put("artwork:compact:fallback", "fill", alphaHex(modePhosphorDim, 0.72f * compactVisible));
            }

            float expandedVisible = alpha * expandedAlpha;
            String expandedPhosphor = alphaHex(modePhosphor, expandedVisible);
            patchPhosphorDynamic(patches, "music:label:expanded", "NOW PLAYING", alphaHex(modePhosphorDim, expandedVisible), 1.5f, 0.14f);
            patchPhosphorDynamic(patches, "music:elapsed:header", elapsedText, expandedPhosphor, 1.7f, 0.20f);
            patches.put("music:title:expanded", "text", title);
            patches.put("music:title:expanded", "color", alphaHex(uiTextPrimary, expandedVisible));
            float expandedTextW = Math.max(0.0f, mainWidth - 63.0f);
            patchClippedDynamic(patches, "music:title:expanded", titleWidthExpanded, expandedTextW, titleScrollTime, 1.0f, 18.0f, 16.0f);
            patches.put("music:artist:expanded", "text", artist);
            patches.put("music:artist:expanded", "color", alphaHex(uiTextSecondary, expandedVisible));
            patchClippedDynamic(patches, "music:artist:expanded", artistWidthExpanded, expandedTextW, titleScrollTime, 1.4f, 14.0f, 16.0f);
            float progressFocus = Math.max(progressHover, progressPress);
            int currentDot = Math.max(0, Math.min(31, Math.round(progress * 31.0f)));
            String primaryDot = alphaHex(uiTextPrimary, expandedVisible);
            String playedDot = expandedPhosphor;
            String offDot = alphaHex(modeMatrixOff, expandedVisible);
            for (int i = 0; i < 32; i++) {
                patchShapeColor(patches, PROGRESS_DOT_KEYS[i], i == currentDot ? primaryDot : (i <= currentDot ? playedDot : offDot));
            }
            patchShapeColor(patches, "music:progress:focus", alphaHex(modePhosphor, (0.10f + progressFocus * 0.12f) * expandedVisible));
            patchPhosphorDynamic(patches, "music:elapsed:expanded", elapsedText, expandedPhosphor, 1.5f, 0.14f);
            patchPhosphorDynamic(patches, "music:total:expanded", totalText, expandedPhosphor, 1.5f, 0.14f);
            patches.put("artwork:expanded:frame", "fill", alphaHex(modePhosphorDim, 0.16f * expandedVisible));
            if (hasArtwork) {
                patches.put("artwork:expanded", "asset", artworkTexture);
                patches.put("artwork:expanded", "tint", alphaHex(0xFFFFFFFF, expandedVisible));
            } else {
                patches.put("artwork:expanded:fallback", "fill", alphaHex(modePhosphorDim, 0.72f * expandedVisible));
            }
            if (showShuffle) {
                patchControlDynamic(patches, "music:shuffle", "music:shuffle:hover", "music:shuffle:active",
                        ICON_SHUFFLE_STR, shuffleActive ? modePhosphor : uiTextSecondary, modePhosphor,
                        expandedVisible, shuffleHover, shufflePress, shuffleActive);
            }
            patchControlDynamic(patches, "music:prev", "music:prev:hover", "music:prev:active",
                    ICON_PREV_STR, uiTextPrimary, modePhosphor, expandedVisible, prevHover, prevPress, false);
            patchControlDynamic(patches, "music:play", "music:play:hover", "music:play:active",
                    playing ? ICON_PAUSE_STR : ICON_PLAY_STR, modePhosphor, modePhosphor,
                    expandedVisible, playHover, playPress, true);
            patchControlDynamic(patches, "music:next", "music:next:hover", "music:next:active",
                    ICON_NEXT_STR, uiTextPrimary, modePhosphor, expandedVisible, nextHover, nextPress, false);
            if (showRepeat) {
                patchSvgControlDynamic(patches, "music:repeat", "music:repeat:hover", "music:repeat:active",
                        repeatAsset, repeatActive ? modePhosphor : uiTextSecondary, modePhosphor,
                        expandedVisible, repeatHover, repeatPress, repeatActive);
            }
        }
    }

    private void patchIslandBounds(BoundsCache cache,
                                   float width,
                                   float height,
                                   float mainX,
                                   float mainWidth,
                                   String mode,
                                   boolean hasArtwork,
                                   boolean pvpActive,
                                   boolean playing,
                                   float progress,
                                   boolean showShuffle,
                                   boolean showRepeat,
                                   ClickGuiRenderer.ClickGuiIslandState clickGuiState) {
        if (cache == null || cache.root == null) return;
        float rootX = x;
        float rootY = y;
        cache.set("dynamic-island", rootX, rootY, width, height);
        cache.set("content", rootX, rootY, width, height);
        cache.set("shell:surface", rootX + mainX, rootY, mainWidth, height);
        cache.set("shell:interaction", rootX + mainX, rootY, mainWidth, height);

        if ("clickgui".equals(mode)) {
            float activeX = clickGuiState != null ? clickGuiState.activeX() - clickGuiState.tabBarX() : 0.0f;
            float activeWidth = Math.max(1.0f, clickGuiState != null ? clickGuiState.activeW() : 1.0f);
            float activePad = 4.0f;
            cache.set("clickgui:active",
                    rootX + mainX + activeX + activePad, rootY + activePad,
                    Math.max(1.0f, activeWidth - activePad * 2.0f), Math.max(1.0f, height - activePad * 2.0f));
            if (clickGuiState != null) {
                List<ClickGuiRenderer.ClickGuiIslandTab> tabs = clickGuiState.tabs();
                float sepH = Math.max(1.0f, height - 13.6f);
                for (int i = 0, n = tabs.size(); i < n; i++) {
                    ClickGuiRenderer.ClickGuiIslandTab tab = tabs.get(i);
                    float relativeX = tab.relativeX();
                    cache.set(tabKey(i), rootX + mainX + relativeX, rootY + (height - 17.0f) * 0.5f - 1.0f,
                            Math.max(1.0f, tab.width()), 17.0f);
                    if (i > 0) {
                        cache.set(sepKey(i), rootX + mainX + relativeX, rootY + (height - sepH) * 0.5f, 0.75f, sepH);
                    }
                }
            }
            return;
        }
        if ("pvp".equals(mode)) {
            cache.set("pvp:timer", rootX + mainX + 7.0f, rootY + 7.5f, Math.max(1.0f, mainWidth - 14.0f), 20.0f);
            return;
        }
        if (!"music".equals(mode)) {
            cache.set("time", rootX + mainX + 7.0f, rootY + 7.5f, Math.max(1.0f, mainWidth - 14.0f), 20.0f);
            return;
        }

        // Music compact
        cache.set("music:clock:compact", rootX + mainX + 9.0f, rootY + 10.3f, 40.0f, 14.0f);
        cache.set("music:divider", rootX + mainX + 52.0f, rootY + 8.0f, 0.75f, 19.0f);
        cache.set(hasArtwork ? "artwork:compact" : "artwork:compact:fallback",
                rootX + mainX + 58.0f, rootY + 8.5f, 18.0f, 18.0f);
        float statusW = pvpActive ? 50.0f : 24.0f;
        float compactTitleW = Math.max(0.0f, mainWidth - 82.0f - statusW - 7.0f);
        cache.set("music:title:compact:clip", rootX + mainX + 82.0f, rootY + 8.7f, compactTitleW, 18.0f);
        cache.set("music:title:compact", rootX + mainX + 82.0f, rootY + 8.7f, compactTitleW, 18.0f);
        if (pvpActive) {
            cache.set("music:pvp:compact", rootX + mainX + mainWidth - 55.0f, rootY + 10.5f, 48.0f, 14.0f);
        } else {
            float waveX = mainX + mainWidth - 19.0f;
            float centerY = 17.5f;
            float t = Util.getMillis() / 1000.0f;
            for (int i = 0; i < 3; i++) {
                float barH = playing
                        ? (float) (3.0f + Math.abs(Math.sin(t * 5.2f + i * 0.85f)) * 7.0f)
                        : 3.0f + i;
                cache.set(WAVE_KEYS[i], rootX + waveX + i * 4.0f, rootY + centerY - barH * 0.5f, 1.7f, barH);
            }
        }

        // Music expanded
        float progressWidth = Math.max(1.0f, mainWidth - 26.0f);
        cache.set("music:label:expanded", rootX + mainX + 13.0f, rootY + 7.0f, 90.0f, 12.0f);
        cache.set("music:elapsed:header", rootX + mainX + mainWidth - 61.0f, rootY + 7.0f, 48.0f, 12.0f);
        cache.set("artwork:expanded:frame", rootX + mainX + 12.0f, rootY + 23.0f, 30.0f, 30.0f);
        cache.set(hasArtwork ? "artwork:expanded" : "artwork:expanded:fallback",
                rootX + mainX + 14.0f, rootY + 25.0f, 26.0f, 26.0f);
        float titleW = Math.max(0.0f, mainWidth - 63.0f);
        cache.set("music:title:expanded:clip", rootX + mainX + 50.0f, rootY + 22.5f, titleW, 16.0f);
        cache.set("music:title:expanded", rootX + mainX + 50.0f, rootY + 22.5f, titleW, 16.0f);
        cache.set("music:artist:expanded:clip", rootX + mainX + 50.0f, rootY + 38.0f, titleW, 14.0f);
        cache.set("music:artist:expanded", rootX + mainX + 50.0f, rootY + 38.0f, titleW, 14.0f);
        float progressFocus = Math.max(progressHover, progressPress);
        int currentDot = Math.max(0, Math.min(31, Math.round(progress * 31.0f)));
        for (int i = 0; i < 32; i++) {
            boolean current = i == currentDot;
            boolean played = i <= currentDot;
            float dotSize = current ? 3.2f + progressFocus * 0.8f : (played ? 2.05f : 1.45f);
            float cx = rootX + mainX + 13.0f + progressWidth * i / 31.0f;
            cache.set(PROGRESS_DOT_KEYS[i], cx - dotSize * 0.5f, rootY + 57.0f - dotSize * 0.5f, dotSize, dotSize);
        }
        float focusSize = 7.0f + progressFocus * 2.0f;
        float focusX = rootX + mainX + 13.0f + progressWidth * progress;
        cache.set("music:progress:focus", focusX - focusSize * 0.5f,
                rootY + 57.0f - focusSize * 0.5f, focusSize, focusSize);
        cache.set("music:elapsed:expanded", rootX + mainX + 13.0f, rootY + 63.0f, 44.0f, 12.0f);
        cache.set("music:total:expanded", rootX + mainX + mainWidth - 57.0f, rootY + 63.0f, 44.0f, 12.0f);

        if (showShuffle) {
            putControlBounds(cache, "music:shuffle", shuffleX, shuffleY, controlSize, shufflePress);
        }
        putControlBounds(cache, "music:prev", prevX, prevY, controlSize, prevPress);
        putControlBounds(cache, "music:play", playX, playY, controlSize, playPress);
        putControlBounds(cache, "music:next", nextX, nextY, controlSize, nextPress);
        if (showRepeat) {
            putSvgControlBounds(cache, "music:repeat", repeatX, repeatY, controlSize, repeatPress);
        }
    }

    private static final class BoundsCache {
        final UiRuntime runtime;
        final long revision;
        final UiNode root;
        private final java.util.HashMap<String, UiNode> byKey = new java.util.HashMap<>();

        BoundsCache(UiRuntime runtime) {
            this.runtime = runtime;
            this.revision = runtime.treeRevision();
            this.root = runtime.root();
            index(this.root);
        }

        private void index(UiNode node) {
            if (node == null) return;
            byKey.putIfAbsent(node.key(), node);
            for (UiNode child : node.children()) index(child);
        }

        void set(String key, float bx, float by, float bw, float bh) {
            UiNode node = byKey.get(key);
            if (node == null) return;
            UiBounds cur = node.bounds();
            float clampedW = Math.max(0.0f, bw);
            float clampedH = Math.max(0.0f, bh);
            if (Float.floatToIntBits(cur.x()) == Float.floatToIntBits(bx)
                    && Float.floatToIntBits(cur.y()) == Float.floatToIntBits(by)
                    && Float.floatToIntBits(cur.width()) == Float.floatToIntBits(clampedW)
                    && Float.floatToIntBits(cur.height()) == Float.floatToIntBits(clampedH)) {
                return;
            }
            node.setBounds(new UiBounds(bx, by, clampedW, clampedH));
        }
    }

    private UiScriptProps buildProps(int screenW,
                                     int screenH,
                                     float width,
                                     float height,
                                     float mainWidth,
                                     float mainX,
                                     float alpha,
                                     float compactAlpha,
                                     float expandedAlpha,
                                     float bezelCut,
                                     int accent,
                                     TextRenderer titleRenderer,
                                     TextRenderer metaRenderer) {
        UiScriptProps props = UiScriptProps.create(72);
        String title = currentSnapshot != null ? currentSnapshot.title() : "";
        String artist = currentSnapshot != null ? currentSnapshot.artist() : "";
        long duration = currentSnapshot != null ? currentSnapshot.durationSeconds() : 0L;
        props.put("screenW", screenW);
        props.put("screenH", screenH);
        props.put("width", width);
        props.put("height", height);
        props.put("mainWidth", mainWidth);
        props.put("mainX", mainX);
        boolean pvpActive = PvpState.isActive();
        props.put("pvpActive", pvpActive);
        props.put("mode", currentMode.name().toLowerCase());
        props.put("alpha", alpha);
        props.put("compactAlpha", compactAlpha);
        props.put("expandedAlpha", expandedAlpha);
        props.put("expand", expandAnim);
        props.put("expanded", expanded);
        props.put("blur", blur.get());
        props.put("blurAlpha", blurAlpha.get() / 255.0f);
        props.put("bezelCut", bezelCut);
        props.put("time", formatClock(LocalTime.now()));
        props.put("pvpTelemetry", pvpActive ? formatPvpTelemetry(predictedPvpSeconds()) : "");
        ClickGuiRenderer.ClickGuiIslandState clickGuiState = currentMode == IslandMode.CLICKGUI
                ? ClickGuiRenderer.islandState()
                : null;
        List<ClickGuiRenderer.ClickGuiIslandTab> islandTabs = clickGuiState != null ? clickGuiState.tabs() : List.of();
        ArrayList<LinkedHashMap<String, Object>> clickGuiTabs = new ArrayList<>(islandTabs.size());
        for (ClickGuiRenderer.ClickGuiIslandTab tab : islandTabs) {
            LinkedHashMap<String, Object> item = new LinkedHashMap<>();
            item.put("label", tab.label());
            item.put("x", tab.relativeX());
            item.put("width", tab.width());
            item.put("active", tab.active());
            item.put("hovered", tab.hovered());
            clickGuiTabs.add(item);
        }
        props.put("clickGuiTabs", clickGuiTabs);
        props.put("clickGuiActiveX", clickGuiState != null ? clickGuiState.activeX() - clickGuiState.tabBarX() : 0.0f);
        props.put("clickGuiActiveWidth", clickGuiState != null ? clickGuiState.activeW() : 0.0f);
        props.put("title", title);
        props.put("artist", artist);
        props.put("titleWidthCompact", measureWidth(titleRenderer, title, 0.82f));
        props.put("titleWidthExpanded", measureWidth(titleRenderer, title, 0.86f));
        props.put("artistWidthExpanded", measureWidth(metaRenderer, artist, 0.72f));
        props.put("titleScrollTime", titleScrollSeconds(title, artist, duration));
        props.put("elapsed", formatShortTime(currentSnapshot != null ? currentSnapshot.predictedPositionSeconds() : 0L));
        props.put("total", formatShortTime(currentSnapshot != null ? currentSnapshot.durationSeconds() : 0L));
        props.put("progress", currentSnapshot != null && currentSnapshot.durationSeconds() > 0
                ? ScalarInterpolation.clampUnitIeee((float) currentSnapshot.predictedPositionSeconds() / (float) currentSnapshot.durationSeconds())
                : 0f);
        boolean playing = currentSnapshot != null && currentSnapshot.isPlaying();
        props.put("playing", playing);
        float waveSeconds = Util.getMillis() / 1000.0f;
        props.put("wavePhase", waveSeconds * (playing ? 1.15f : 0.0f));
        props.put("bodyHover", bodyHover);
        props.put("bodyPress", bodyPress);
        props.put("progressHover", progressHover);
        props.put("progressPress", progressPress);
        props.put("supportsSeek", currentSnapshot != null && currentSnapshot.supportsSeek());
        Identifier artwork = currentSnapshot != null ? currentSnapshot.artworkTexture() : null;
        props.put("artworkTexture", artwork != null ? artwork.toString() : "");
        int modePhosphor = currentMode == IslandMode.PVP
                ? HudRenderUtil.mixColor(accent, 0xFFFFFFFF, 0.12f)
                : uiPhosphor;
        int modePhosphorDim = currentMode == IslandMode.PVP
                ? HudRenderUtil.mixColor(modePhosphor, uiDisplayBg, 0.48f)
                : uiPhosphorDim;
        int modeMatrixOff = currentMode == IslandMode.PVP
                ? HudRenderUtil.mixColor(modePhosphor, uiDisplayBg, 0.86f)
                : uiMatrixOff;
        props.put("displayBg", hex(uiDisplayBg));
        props.put("displayBgStart", hex(uiDisplayBgStart));
        props.put("displayBgEnd", hex(uiDisplayBgEnd));
        props.put("displayBgAngle", uiDisplayBgAngle);
        // Internal material defaults, not additional settings.
        props.put("displaySignal", ledSignalEnvelope);
        props.put("phosphor", hex(modePhosphor));
        props.put("phosphorDim", hex(modePhosphorDim));
        props.put("matrixOff", hex(modeMatrixOff));
        props.put("textPrimary", hex(uiTextPrimary));
        props.put("textSecondary", hex(uiTextSecondary));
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
        boolean shuffleActive = currentSnapshot != null && currentSnapshot.supportsShuffle() && currentSnapshot.isShuffleActive();
        RepeatMode repeatMode = currentSnapshot != null ? currentSnapshot.repeatMode() : RepeatMode.OFF;
        boolean repeatActive = currentSnapshot != null && currentSnapshot.supportsRepeat()
                && (repeatMode == RepeatMode.ALL || repeatMode == RepeatMode.ONE);
        props.put("shuffleActive", shuffleActive);
        props.put("repeatActive", repeatActive);
        props.put("shuffleColor", hex(shuffleActive ? modePhosphor : uiTextSecondary));
        props.put("repeatColor", hex(repeatActive ? modePhosphor : uiTextSecondary));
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
        boundsCache = null;
    }

    private IslandMode resolveMode(MediaSessionService.Snapshot snapshot) {
        if (snapshot != null && snapshot.hasSession()) return IslandMode.MUSIC;
        if (PvpState.isActive()) return IslandMode.PVP;
        return IslandMode.TIME;
    }

    private IslandMetrics measureMetrics(TextRenderer titleRenderer,
                                         TextRenderer valueRenderer) {
        cachedPvp(predictedPvpSeconds());
        float pvpTimerW = measureWidth(valueRenderer, cachedPvpTemplate, 0.94f);
        float pvpWidth = 20f + pvpTimerW;

        String title = currentSnapshot != null ? currentSnapshot.title() : "";
        float titleW = measureWidth(titleRenderer, title, 0.82f);
        float statusWidth = PvpState.isActive() ? COMPACT_STATUS_W : 24.0f;
        float musicWidth = 82.0f + titleW + statusWidth + 14.0f;
        return new IslandMetrics(pvpWidth, clamp(musicWidth, 226f, 308f));
    }

    private void updateMusicControls(float drawX, float drawY, float width, TextRenderer valueRenderer) {
        progressX = drawX + EXPANDED_PAD_X;
        progressW = Math.max(0f, width - EXPANDED_PAD_X * 2f);
        progressY = drawY + 52f;
        float timeH = measureHeight(valueRenderer, 0.80f);

        controlSize = CONTROL_SIZE;
        float controlGap = CONTROL_GAP;
        boolean showShuffle = currentSnapshot != null && currentSnapshot.supportsShuffle();
        boolean showRepeat = currentSnapshot != null && currentSnapshot.supportsRepeat();
        int activeControls = 3 + (showShuffle ? 1 : 0) + (showRepeat ? 1 : 0);
        float totalControlsW = controlSize * activeControls + controlGap * Math.max(0, activeControls - 1);
        float controlsX = drawX + (width - totalControlsW) * 0.5f;
        float controlsY = progressY + 5f + timeH + CONTROL_ROW_GAP_Y;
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
        return screen instanceof ChatScreen || isScreenOverlayAllowed(screen);
    }

    private boolean isScreenOverlayAllowed(Screen screen) {
        if (screen == null || screen instanceof ChatScreen) return false;
        if (screen instanceof ClickGuiScreen) return false;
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
        int y = 12;
        int rows = 0;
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
                              float chamfer,
                              float alpha) {
        if (blur.get()) {
            renderer.submit(UiBlurComponent.blurChamferedRect(drawX, drawY, drawWidth, drawHeight, chamfer, 8.0f, 1.0f,
                    (blurAlpha.get() / 255.0f) * alpha, 0xFFFFFF));
        }
        int start = HudRenderUtil.scaleAlpha(uiDisplayBgStart, alpha);
        int end = HudRenderUtil.scaleAlpha(uiDisplayBgEnd, alpha);
        if (start == end) {
            renderer.submit(UiBoxComponent.chamferedRect(drawX, drawY, drawWidth, drawHeight, chamfer, start));
        } else {
            renderer.submit(UiBoxComponent.chamferedRectGradient(drawX, drawY, drawWidth, drawHeight, chamfer,
                    start, end, uiDisplayBgAngle, 0.0f));
        }
        if (currentMode == IslandMode.CLICKGUI) {
            ClickGuiRenderer.ClickGuiIslandState state = ClickGuiRenderer.islandState();
            TextRenderer tabFont = BuiltinFontCatalog.ONEST_BOLD.renderer();
            float activePad = 4.0f;
            float activeX = drawX + (state.activeX() - state.tabBarX()) + activePad;
            float activeW = Math.max(1.0f, state.activeW() - activePad * 2.0f);
            float activeH = Math.max(1.0f, drawHeight - activePad * 2.0f);
            int activeStart = HudRenderUtil.scaleAlpha(uiPhosphorDim, alpha * 0.82f);
            int activeEnd = HudRenderUtil.scaleAlpha(uiPhosphor, alpha * 0.30f);
            renderer.submit(UiBoxComponent.roundedRectGradient(activeX, drawY + activePad, activeW, activeH, activeH * 0.5f, 1.0f,
                    activeStart, activeEnd, 0.0f));

            int index = 0;
            for (ClickGuiRenderer.ClickGuiIslandTab tab : state.tabs()) {
                float tabX = drawX + tab.relativeX();
                float tabW = tab.width();
                float textSize = 12.0f;
                float textWidth = LayoutRender2D.textWidth(tabFont, tab.label(), textSize);
                if (index > 0) {
                    float sepH = Math.max(1.0f, drawHeight - 13.6f);
                    CombatantRenderSystem.ui().drawContext().submit(UiRectComponent.fill(tabX, drawY + (drawHeight - sepH) * 0.5f, 0.75f, sepH,
                            HudRenderUtil.scaleAlpha(uiMatrixOff, alpha * 0.34f)));
                }
                float textAlpha = tab.active() ? 1.0f : (tab.hovered() ? 0.88f : 0.62f);
                int color = tab.active() || tab.hovered() ? uiTextPrimary : uiTextSecondary;
                LayoutRender2D.drawText(tabFont, tab.label(),
                        tabX + (tabW - textWidth) * 0.5f,
                        drawY + (drawHeight - textSize) * 0.5f,
                        textSize, HudRenderUtil.scaleAlpha(color, alpha * textAlpha), false);
                index++;
            }
        }
    }

    private void updateInteractionAnimation(boolean interactive, float dt) {
        float decaySpeed = 16.0f;
        bodyPress = ScalarInterpolation.stepByRateIeee(bodyPress, 0f, dt, decaySpeed);
        progressPress = ScalarInterpolation.stepByRateIeee(progressPress, 0f, dt, decaySpeed);
        shufflePress = ScalarInterpolation.stepByRateIeee(shufflePress, 0f, dt, decaySpeed);
        prevPress = ScalarInterpolation.stepByRateIeee(prevPress, 0f, dt, decaySpeed);
        playPress = ScalarInterpolation.stepByRateIeee(playPress, 0f, dt, decaySpeed);
        nextPress = ScalarInterpolation.stepByRateIeee(nextPress, 0f, dt, decaySpeed);
        repeatPress = ScalarInterpolation.stepByRateIeee(repeatPress, 0f, dt, decaySpeed);

        if (!interactive || mc == null || mc.getWindow() == null) {
            bodyHover = ScalarInterpolation.stepByRateIeee(bodyHover, 0f, dt, 12f);
            progressHover = ScalarInterpolation.stepByRateIeee(progressHover, 0f, dt, 14f);
            shuffleHover = ScalarInterpolation.stepByRateIeee(shuffleHover, 0f, dt, 14f);
            prevHover = ScalarInterpolation.stepByRateIeee(prevHover, 0f, dt, 14f);
            playHover = ScalarInterpolation.stepByRateIeee(playHover, 0f, dt, 14f);
            nextHover = ScalarInterpolation.stepByRateIeee(nextHover, 0f, dt, 14f);
            repeatHover = ScalarInterpolation.stepByRateIeee(repeatHover, 0f, dt, 14f);
            return;
        }

        int fbw = mc.getWindow().getWidth();
        int fbh = mc.getWindow().getHeight();
        float uiScale = HudScale.scale(fbw, fbh);
        float mx = HudScale.toVirtual((float) combatant.client.input.MousePosition.xpos(mc), uiScale);
        float my = HudScale.toVirtual((float) combatant.client.input.MousePosition.ypos(mc), uiScale);
        boolean music = currentMode == IslandMode.MUSIC;
        boolean expandedInteractive = music && expandAnim > 0.01f && controlSize > 0f;
        boolean showShuffle = currentSnapshot != null && currentSnapshot.supportsShuffle();
        boolean showRepeat = currentSnapshot != null && currentSnapshot.supportsRepeat();

        bodyHover = ScalarInterpolation.stepByRateIeee(bodyHover,
                music && hit(mx, my, mainBodyX, mainBodyY, mainBodyW, mainBodyH) ? 1f : 0f, dt, 12f);
        progressHover = ScalarInterpolation.stepByRateIeee(progressHover,
                expandedInteractive && progressW > 1f
                        && hit(mx, my, progressX - 2f, progressY - 5f, progressW + 4f, PROGRESS_H + 10f) ? 1f : 0f,
                dt, 16f);
        shuffleHover = ScalarInterpolation.stepByRateIeee(shuffleHover,
                expandedInteractive && showShuffle && hit(mx, my, shuffleX, shuffleY, controlSize, controlSize) ? 1f : 0f, dt, 16f);
        prevHover = ScalarInterpolation.stepByRateIeee(prevHover,
                expandedInteractive && hit(mx, my, prevX, prevY, controlSize, controlSize) ? 1f : 0f, dt, 16f);
        playHover = ScalarInterpolation.stepByRateIeee(playHover,
                expandedInteractive && hit(mx, my, playX, playY, controlSize, controlSize) ? 1f : 0f, dt, 16f);
        nextHover = ScalarInterpolation.stepByRateIeee(nextHover,
                expandedInteractive && hit(mx, my, nextX, nextY, controlSize, controlSize) ? 1f : 0f, dt, 16f);
        repeatHover = ScalarInterpolation.stepByRateIeee(repeatHover,
                expandedInteractive && showRepeat && hit(mx, my, repeatX, repeatY, controlSize, controlSize) ? 1f : 0f, dt, 16f);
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

    private int accentFor(IslandMode mode) {
        int syncedAccent = syncTheme.get() ? theme().accent() : (accentColor.getArgb() | 0xFF000000);
        return switch (mode) {
            case TIME -> syncedAccent;
            case MUSIC -> syncedAccent;
            case PVP -> STATUS_PVP;
            case CLICKGUI -> syncedAccent;
        };
    }

    private void updatePalette() {
        if (syncTheme.get()) {
            int alpha = themeAlpha.get();
            float mix = themeMix.get() / 100.0f;
            int accent = theme().accent();
            int baseSurface = HudRenderUtil.setAlpha(
                    HudRenderUtil.mixColor(theme().windowBg(), theme().surface(), 0.38f), alpha);

            uiDisplayBgAngle = 90.0f;
            if (HudRenderUtil.PANEL_STYLE_GRADIENT.equals(panelStyle.get())) {
                float strength = (themeGradientStrength.get() / 100.0f) * mix;
                HudRenderUtil.ThemeGradient gradient = HudRenderUtil.themePanelGradient(alpha);
                uiDisplayBgStart = HudRenderUtil.gradientSurface(baseSurface, gradient.start(), strength);
                uiDisplayBgEnd = HudRenderUtil.gradientSurface(baseSurface, gradient.end(), strength);
                uiDisplayBgAngle = gradient.angleDeg();
                uiDisplayBg = HudRenderUtil.mixColor(uiDisplayBgStart, uiDisplayBgEnd, 0.5f);
            } else if (HudRenderUtil.PANEL_STYLE_ACCENT.equals(panelStyle.get())) {
                uiDisplayBg = HudRenderUtil.accentSurface(baseSurface, 0.42f * mix);
                uiDisplayBgStart = uiDisplayBg;
                uiDisplayBgEnd = uiDisplayBg;
            } else {
                uiDisplayBg = baseSurface;
                uiDisplayBgStart = baseSurface;
                uiDisplayBgEnd = baseSurface;
            }

            uiPhosphor = HudRenderUtil.mixColor(accent, 0xFFFFFFFF, 0.22f);
            uiPhosphorDim = HudRenderUtil.setAlpha(HudRenderUtil.mixColor(uiPhosphor, uiDisplayBg, 0.48f), 255);
            uiMatrixOff = HudRenderUtil.setAlpha(HudRenderUtil.mixColor(uiPhosphor, uiDisplayBg, 0.86f), 255);
            uiTextPrimary = theme().textPrimary();
            uiTextSecondary = theme().textMuted();
            return;
        }

        int baseBg = bgColor.getArgb();
        int accent = accentColor.getArgb() | 0xFF000000;
        uiDisplayBg = HudRenderUtil.setAlpha(HudRenderUtil.mixRgb(baseBg, 0xFF000000, 0.60f), 132);
        uiDisplayBgStart = uiDisplayBg;
        uiDisplayBgEnd = uiDisplayBg;
        uiDisplayBgAngle = 90.0f;
        uiPhosphor = HudRenderUtil.mixColor(accent, 0xFFFFFFFF, 0.22f);
        uiPhosphorDim = HudRenderUtil.setAlpha(HudRenderUtil.mixColor(uiPhosphor, uiDisplayBg, 0.48f), 255);
        uiMatrixOff = HudRenderUtil.setAlpha(HudRenderUtil.mixColor(uiPhosphor, uiDisplayBg, 0.86f), 255);
        uiTextPrimary = textColor.getArgb() | 0xFF000000;
        uiTextSecondary = mutedColor.getArgb() | 0xFF000000;
    }

    private void updateLedSignal(float dt) {
        float signal = switch (currentMode) {
            // Circular seconds phase is continuous at the minute boundary. Unlike
            // an accumulating progress bar, it never jumps from 100% to 0%.
            case TIME -> {
                LocalTime now = LocalTime.now();
                double seconds = now.getSecond() + now.getNano() * 1.0e-9;
                yield 0.5f + 0.5f * (float) Math.cos(seconds * (Math.PI * 2.0 / 60.0));
            }
            case PVP -> {
                Float max = PvpState.getMaxSeconds();
                yield max != null && max > 0f
                        ? clamp(predictedPvpSeconds() / max, 0f, 1f) : 0f;
            }
            case MUSIC -> {
                long duration = currentSnapshot != null ? currentSnapshot.durationSeconds() : 0L;
                yield duration > 0L ? clamp((float) currentSnapshot.predictedPositionSeconds() / duration, 0f, 1f) : 0f;
            }
            case CLICKGUI -> 0.35f;
        };
        // Frame-rate independent phosphor attack/release; release is slower than attack.
        float seconds = clamp(dt, 0f, 0.25f);
        float rate = signal > ledSignalEnvelope ? 10f : 4f;
        float blend = 1f - (float) Math.exp(-seconds * rate);
        ledSignalEnvelope += (signal - ledSignalEnvelope) * blend;
    }

    private float predictedPvpSeconds() {
        Float secondsLeft = PvpState.getSecondsLeft();
        if (!PvpState.isActive() || secondsLeft == null) return 0f;
        long sinceUpdate = Math.max(0L, Util.getMillis() - PvpState.getLastUpdateMs());
        return Math.max(0f, secondsLeft - sinceUpdate / 1000f);
    }

    private record WidthKey(TextRenderer renderer, String text, int scaleBits) {
    }

    private record WidthValue(float width, long expiresMs) {
    }

    private static final long WIDTH_CACHE_TTL_MS = 500L;
    private final java.util.HashMap<WidthKey, WidthValue> widthCache = new java.util.HashMap<>();

    private float measureWidth(TextRenderer renderer, String text, float scale) {
        if (renderer == null || text == null || text.isEmpty()) return 0f;
        // The title is measured several times per frame at the same scales; glyph metrics may change
        // as fallback glyphs load, so entries expire quickly.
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
        int scaleBits = Float.floatToIntBits(scale);
        if (renderer == cachedHeightRenderer && scaleBits == cachedHeightScaleBits) {
            return cachedHeightValue;
        }
        renderer.begin(scale, true, false);
        try {
            float h = (float) renderer.getHeight(false);
            cachedHeightRenderer = renderer;
            cachedHeightScaleBits = scaleBits;
            cachedHeightValue = h;
            return h;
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
