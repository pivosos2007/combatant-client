/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.hud.draggable.impl;

import combatant.client.config.SettingDef;
import combatant.client.config.common.CommonSettingSchemas;
import combatant.client.config.values.*;
import combatant.client.events.impl.RenderPrewarmCollectEvent;
import combatant.client.features.gui.hud.HudElementRegister;
import combatant.client.features.gui.hud.HudGlobalConfig;
import combatant.client.features.gui.hud.HudRenderUtil;
import combatant.client.features.gui.hud.HudTextEffects;
import combatant.client.features.gui.hud.draggable.DraggableHudElement;
import combatant.client.features.gui.hud.draggable.DraggableHudElementRegistry;
import combatant.client.features.module.Modules;
import combatant.client.features.module.modules.combat.PvpCooldowns;
import combatant.client.mixins.accessors.ItemCooldownEntryAccessor;
import combatant.client.mixins.accessors.ItemCooldownManagerAccessor;
import combatant.client.render.engine.animation.AnimationUtility;
import combatant.client.render.engine.color.RenderColor;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.math.HudScale;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.primitive.UiItemComponent;
import combatant.client.render.engine.renderer.ui.primitive.UiRectComponent;
import combatant.client.render.engine.text.BuiltinFontCatalog;
import combatant.client.render.engine.text.TextRenderer;
import combatant.client.render.engine.text.TextSizing;
import combatant.client.util.pvp.CooldownRegistry;
import combatant.client.util.pvp.ItemCooldownSnapshot;
import combatant.client.util.pvp.PvpState;
import combatant.client.util.pvp.client.CooldownsState;
import combatant.client.util.screen.ClientScreen;
import combatant.client.util.text.FastFormat;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import static combatant.client.features.theme.Theme.theme;

@HudElementRegister(order = 30)
public final class Cooldowns extends DraggableHudElement {

    {
        defaultLayout(1160.4823f, 466.0f);
    }


    private static final float HEADER_HEIGHT = 15.5f;
    private static final float BODY_Y_OFFSET = 18.5f;
    private static final float CONTENT_START_Y = 25.0f;
    private static final float BODY_INSET_Y = 6.5f;
    private static final float ROW_STEP = 11.0f;
    private static final float MIN_WIDTH = 110.0f;
    private static final float PANEL_RADIUS = 4.0f;
    private static final float PANEL_SOFTNESS = 1.0f;
    private static final float PANEL_STROKE = 0.55f;
    private static final float HEADER_DIVIDER_X = 18.0f;
    private static final float HEADER_DIVIDER_Y = 5.0f;
    private static final float HEADER_DIVIDER_H = 6.0f;
    private static final float ROW_DIVIDER_X = 15.0f;
    private static final float ROW_DIVIDER_H = 6.0f;
    private static final float TITLE_ICON_X = 4.0f;
    private static final float TITLE_TEXT_X = 22.0f;
    private static final float COUNT_LABEL_OFFSET = 22.0f;
    private static final float COUNT_VALUE_OFFSET = 2.5f;
    private static final float ROW_ICON_X = 3.5f;
    private static final float ROW_ICON_VISUAL_SIZE = 8.0f;
    private static final float ROW_TEXT_X = 18.0f;
    private static final float ROW_TIME_RIGHT = 8.0f;
    private static final float ROW_CONTENT_CENTER_OFFSET = 1.9f;
    private static final int BLINK_THRESHOLD_TICKS = 100;
    private static final double BLINK_SPEED = 0.008;
    private static final String COLOR_THEME = "Theme";
    private static final String COLOR_CUSTOM = "Custom";
    private static final String EFFECT_NONE = "None";
    private static final String EFFECT_BLUR = "Blur";
    private static final String TIME_TEXT = "Text";
    private static final String TIME_PILL = "Pill";
    private static final int PVP_ACTIVE_COLOR = 0xFFFFA500;
    private static final int PVP_IDLE_COLOR = 0xFF00A0FF;
    private static final int PVP_BLOCKED_COLOR = 0xFFFF5656;
    private static final Item[] PREVIEW_ITEMS = new Item[]{
            Items.ENDER_EYE, Items.ENDER_PEARL, Items.SUGAR, Items.MACE,
            Items.ENCHANTED_GOLDEN_APPLE, Items.TRIDENT, Items.CROSSBOW,
            Items.DRIED_KELP, Items.NETHERITE_SCRAP
    };
    private static ItemStack[] previewStacks;

    private final ModeValue surfaceMaterial = HudMaterialChoice.setting("cooldowns");
    private final Minecraft mc = Minecraft.getInstance();
    private final HudGlobalConfig hud = HudGlobalConfig.get();
    private final ScriptedListHudPanel scriptedPanel = new ScriptedListHudPanel();
    private final NumberValue<Double> scaleValue =
            new NumberValue<>("cooldowns_scale", 1.0, HudPanelLayoutModes.SCALE_MIN, HudPanelLayoutModes.SCALE_MAX);
    private final ModeValue layoutMode =
            new ModeValue("cooldowns_layout", "Split Header", HudPanelLayoutModes.SPLIT_HEADER, HudPanelLayoutModes.UNIFIED_DIVIDER);
    private final ModeValue colorMode =
            new ModeValue("cooldowns_color_mode", "Theme", COLOR_THEME, COLOR_CUSTOM);
    private final ModeValue panelStyle =
            new ModeValue("cooldowns_panel_style", HudRenderUtil.PANEL_STYLE_DEFAULT,
                    HudRenderUtil.PANEL_STYLE_DEFAULT, HudRenderUtil.PANEL_STYLE_ACCENT,
                    HudRenderUtil.PANEL_STYLE_GRADIENT);
    private final NumberValue<Integer> themeGradientStrength =
            new NumberValue<>("cooldowns_theme_gradient_strength", 72, 0, 100);
    private final ModeValue bgEffect =
            new ModeValue("cooldowns_bg_effect", "Blur", EFFECT_NONE, EFFECT_BLUR);
    private final ModeValue timeDisplay =
            new ModeValue("cooldowns_time_display", TIME_PILL, TIME_TEXT, TIME_PILL);
    private final NumberValue<Integer> timePillAlpha =
            new NumberValue<>("cooldowns_time_pill_alpha", 188, 0, 255);
    private final BooleanValue blink =
            new BooleanValue("cooldowns_blink", true);
    private final RGBAColorValue bg =
            new RGBAColorValue("cooldowns_bg", "#EB111318");
    private final RGBAColorValue bg2 =
            new RGBAColorValue("cooldowns_bg_secondary", "#F7161616");
    private final NumberValue<Integer> bgAlpha =
            new NumberValue<>("cooldowns_bg_alpha", 185, 0, 255);
    private final BooleanValue strokeEnabled =
            new BooleanValue("cooldowns_stroke_enabled", false);
    private final NumberValue<Integer> strokeAlpha =
            new NumberValue<>("cooldowns_stroke_alpha", 160, 0, 255);
    private final BooleanValue strokeGradient =
            new BooleanValue("cooldowns_stroke_gradient", true);
    private final BooleanValue shadowEnabled =
            new BooleanValue("cooldowns_shadow_enabled", true);
    private final ModeValue shadowMode =
            new ModeValue("cooldowns_shadow_mode", HudRenderUtil.SHADOW_MODE_BLACK,
                    HudRenderUtil.SHADOW_MODE_BLACK, HudRenderUtil.SHADOW_MODE_THEME);
    private final NumberValue<Integer> themeShadowStrength =
            new NumberValue<>("cooldowns_theme_shadow_strength", 100, 0, 100);
    private final NumberValue<Integer> shadowAlpha =
            new NumberValue<>("cooldowns_shadow_alpha", 38, 0, 255);
    private final RGBColorValue stroke =
            new RGBColorValue("cooldowns_stroke", "#5A5A5A");
    private final RGBColorValue text =
            new RGBColorValue("cooldowns_text", "#FFFFFF");
    private final RGBColorValue muted =
            new RGBColorValue("cooldowns_muted", "#A5A5A5");
    private final NumberValue<Integer> blurAlpha =
            new NumberValue<>("cooldowns_blur_alpha", 255, 0, 255);
    private final BooleanValue headerIconPulse =
            new BooleanValue("cooldowns_header_icon_pulse", true);
    private final NumberValue<Integer> headerIconPulseSpeed =
            new NumberValue<>("cooldowns_header_icon_pulse_speed", 18, 1, 60);
    private final NumberValue<Integer> headerIconPulseIntensity =
            new NumberValue<>("cooldowns_header_icon_pulse_intensity", 100, 0, 100);

    private final Map<String, Float> entryAnim = new LinkedHashMap<>();
    private final Map<String, Row> lastEntries = new LinkedHashMap<>();
    private final Map<String, Float> rightTextWidthReserve = new LinkedHashMap<>();
    private final List<QueuedItemIcon> pendingItemTasks = new ArrayList<>(9);
    private float displayWidth = -1.0f;
    private float displayHeight = -1.0f;
    private float visibilityAnim = 0.0f;
    private boolean foregroundReady;
    private int uiHeaderLeft;
    private int uiHeaderRight;
    private int uiBodyLeft;
    private int uiBodyRight;
    private int uiOutline;
    private int uiText;
    private int uiMuted;
    private int uiCounter;
    private int uiTitleText;
    private int uiDivider;
    private int uiBlurTint;

    public Cooldowns() {
        super("cooldowns", "Cooldowns", "hud.draggable.cooldowns.description", true);
    }

    private static int clamp255(int value) {
        return Math.max(0, Math.min(255, value));
    }


    private static final ItemStack[] EMPTY_PREVIEW_STACKS = createEmptyPreviewStacks();
    private static boolean previewRegistryUnbound;

    private static ItemStack[] createEmptyPreviewStacks() {
        ItemStack[] empty = new ItemStack[PREVIEW_ITEMS.length];
        java.util.Arrays.fill(empty, ItemStack.EMPTY);
        return empty;
    }

    private static ItemStack[] previewStacks() {
        if (previewStacks != null) return previewStacks;
        // A failed ItemStack construction means registry component binding has not
        // finished. Do not retry the same exception every render frame in the menu.
        Minecraft mc = Minecraft.getInstance();
        if (previewRegistryUnbound && (mc == null || mc.level == null))
            return EMPTY_PREVIEW_STACKS;
        ItemStack[] samples = buildPreviewStacks();
        if (samples != null) {
            previewRegistryUnbound = false;
            previewStacks = samples;
            return samples;
        }
        previewRegistryUnbound = true;
        return EMPTY_PREVIEW_STACKS;
    }

    private static ItemStack[] buildPreviewStacks() {
        ItemStack[] stacks = new ItemStack[PREVIEW_ITEMS.length];
        for (int i = 0; i < PREVIEW_ITEMS.length; i++) {
            try {
                stacks[i] = new ItemStack(PREVIEW_ITEMS[i]);
            } catch (NullPointerException | IllegalStateException unboundComponents) {
                return null;
            }
        }
        return stacks;
    }

    private record ItemInfo(ItemStack stack, String hoverName) {
    }

    private static final Map<Item, ItemInfo> ITEM_INFO = new java.util.HashMap<>();
    private static net.minecraft.locale.Language itemInfoLanguage;

    /**
     * Row stacks are only read (copied before being queued for drawing), so one stack per item is
     * shared. The hover name is language dependent, so the cache is dropped when the language changes.
     */
    private static ItemInfo itemInfo(Item item) {
        net.minecraft.locale.Language language = net.minecraft.locale.Language.getInstance();
        if (language != itemInfoLanguage) {
            ITEM_INFO.clear();
            itemInfoLanguage = language;
        }
        ItemInfo info = ITEM_INFO.get(item);
        if (info == null) {
            ItemStack stack = new ItemStack(item);
            info = new ItemInfo(stack, stack.getHoverName().getString());
            ITEM_INFO.put(item, info);
        }
        return info;
    }

    @Override
    protected void defineSettings(List<SettingDef> defs) {
        defs.add(SettingDef.mode(surfaceMaterial).common(CommonSettingSchemas.HUD_SURFACE_MATERIAL));
        defs.add(SettingDef.number(scaleValue));
        defs.add(SettingDef.mode(layoutMode));
        defs.add(SettingDef.mode(colorMode));
        defs.add(SettingDef.mode(panelStyle).visibleWhen(this::isThemeMode));
        defs.add(SettingDef.number(themeGradientStrength).visibleWhen(this::isGradientPanelStyle));
        defs.add(SettingDef.color(bg).visibleWhen(this::isCustomMode));
        defs.add(SettingDef.color(bg2).visibleWhen(this::isCustomMode));
        defs.add(SettingDef.bool(strokeEnabled));
        defs.add(SettingDef.colorNoAlpha(stroke).visibleWhen(() -> strokeEnabled.get() && isCustomMode()));
        defs.add(SettingDef.number(strokeAlpha).visibleWhen(strokeEnabled::get));
        defs.add(SettingDef.bool(strokeGradient).visibleWhen(() -> strokeEnabled.get() && isThemeMode()));
        defs.add(SettingDef.bool(shadowEnabled));
        defs.add(SettingDef.mode(shadowMode).visibleWhen(() -> shadowEnabled.get() && isThemeMode()));
        defs.add(SettingDef.number(themeShadowStrength).visibleWhen(this::isThemeShadow));
        defs.add(SettingDef.number(shadowAlpha).visibleWhen(shadowEnabled::get));
        defs.add(SettingDef.number(bgAlpha).visibleWhen(this::isThemeMode));
        defs.add(SettingDef.colorNoAlpha(text).visibleWhen(this::isCustomMode));
        defs.add(SettingDef.colorNoAlpha(muted).visibleWhen(this::isCustomMode));
        defs.add(SettingDef.mode(bgEffect));
        defs.add(SettingDef.number(blurAlpha).visibleWhen(this::hasEffect));
        defs.add(SettingDef.mode(timeDisplay));
        defs.add(SettingDef.number(timePillAlpha).visibleWhen(this::isTimePill));
        defs.add(SettingDef.bool(blink));
        defs.add(SettingDef.bool(headerIconPulse));
        defs.add(SettingDef.number(headerIconPulseSpeed).visibleWhen(headerIconPulse::get));
        defs.add(SettingDef.number(headerIconPulseIntensity).visibleWhen(headerIconPulse::get));
    }

    @Override
    public void collectRenderPrewarm(RenderPrewarmCollectEvent event) {
        super.collectRenderPrewarm(event);
        HudMaterialChoice.collectPrewarm(event, surfaceMaterial.get());
    }

    @Override
    public void applyDefaultPosition(int screenW, int screenH) {
        this.x = screenW - 132.0f;
        this.y = 20.0f;
    }

    @Override
    public boolean usesEngineRenderer() {
        return true;
    }

    @Override
    public void renderEngine(UiDrawContext renderer,
                             TextRenderer textRenderer,
                             GuiGraphicsExtractor ctx,
                             float tickDelta,
                             int screenW,
                             int screenH) {
        foregroundReady = false;
        pendingItemTasks.clear();
        boolean forceVisible = DraggableHudElementRegistry.isForceVisible();
        if (mc == null || (mc.player == null && !forceVisible)) {
            width = 0.0f;
            height = 0.0f;
            return;
        }

        boolean chatPreview = ClientScreen.current() instanceof ChatScreen;
        List<Row> rows = collectRows(tickDelta);
        List<AnimatedRow> animatedRows = animateRows(rows);
        boolean showExampleRow = rows.isEmpty() && (forceVisible || chatPreview);
        boolean showWidget = !rows.isEmpty() || showExampleRow;
        visibilityAnim = HudRenderUtil.animateVisibility(visibilityAnim, showWidget);
        float widgetScale = HudRenderUtil.visibilityScale(visibilityAnim);
        if (animatedRows.isEmpty() && !showExampleRow && visibilityAnim <= 0.0f) {
            width = 0.0f;
            height = 0.0f;
            return;
        }

        updatePalette();

        TextRenderer headerIconRenderer = BuiltinFontCatalog.ICONS_NUR.renderer(TextRenderer.get());
        TextRenderer headerTextRenderer = BuiltinFontCatalog.INTER_BOLD.renderer(TextRenderer.get());
        TextRenderer rowTextRenderer = BuiltinFontCatalog.ONEST_MEDIUM.renderer(TextRenderer.get());
        if (headerTextRenderer == null) headerTextRenderer = textRenderer;
        if (rowTextRenderer == null) rowTextRenderer = textRenderer;
        if (headerIconRenderer == null) headerIconRenderer = textRenderer;

        float baseScale = HudScale.scale(screenW, screenH) * 1.1f * HudPanelLayoutModes.effectiveScale(scaleValue);
        float rowStep = ROW_STEP * baseScale;
        float fontScale = 0.98f * TextSizing.scaleForSize(hud.getFontSize());

        headerIconRenderer.begin(fontScale, true, false);
        float headerIconH = (float) headerIconRenderer.getHeight(false);
        headerIconRenderer.end();

        headerTextRenderer.begin(fontScale, true, false);
        float headerTextH = (float) headerTextRenderer.getHeight(false);
        float titleWidth = (float) headerTextRenderer.getWidth("Cooldowns", false);
        headerTextRenderer.end();

        rowTextRenderer.begin(fontScale, true, false);
        float rowTextH = (float) rowTextRenderer.getHeight(false);
        float maxWidth = MIN_WIDTH * baseScale;
        if (!isTimePill()) {
            // Width reservations for the timed-pill layout must not change text-mode sizing.
            rightTextWidthReserve.clear();
            if (showExampleRow) {
                float previewWidth = (float) rowTextRenderer.getWidth("Example Cooldowns**:**", false) + (30.0f * baseScale);
                maxWidth = Math.max(maxWidth, previewWidth);
            } else {
                for (AnimatedRow animatedRow : animatedRows) {
                    Row row = animatedRow.row();
                    float widthCandidate = (float) rowTextRenderer.getWidth(row.name() + row.duration(), false) + (30.0f * baseScale);
                    maxWidth = Math.max(maxWidth, widthCandidate);
                }
            }
        } else {
            float widestDigitWidth = ScriptedListHudPanel.widestDigitWidth(rowTextRenderer);
            // Cooldowns switch to a decimal format below ten seconds. Reserve that measured
            // formatter shape only for the pill, where stable geometry is required.
            float subTenEnvelope = ScriptedListHudPanel.stableNumericTextWidth(
                    rowTextRenderer, formatSeconds(9.9f), widestDigitWidth
            );
            if (showExampleRow) {
                float labelWidth = (float) rowTextRenderer.getWidth("Example Cooldowns", false);
                float timeWidth = Math.max(
                        ScriptedListHudPanel.stableNumericTextWidth(rowTextRenderer, "**:**", widestDigitWidth),
                        subTenEnvelope
                );
                maxWidth = Math.max(maxWidth, ScriptedListHudPanel.rowRequiredWidth(
                        ScriptedListHudPanel.COOLDOWNS, baseScale, labelWidth,
                        ScriptedListHudPanel.timePillWidth(timeWidth, baseScale)
                ));
            } else {
                for (AnimatedRow animatedRow : animatedRows) {
                    Row row = animatedRow.row();
                    float labelWidth = (float) rowTextRenderer.getWidth(row.name(), false);
                    float measuredTimeWidth = Math.max(
                            ScriptedListHudPanel.stableNumericTextWidth(rowTextRenderer, row.duration(), widestDigitWidth),
                            subTenEnvelope
                    );
                    float timeWidth = ScriptedListHudPanel.reserveMeasuredWidth(
                            rightTextWidthReserve, row.key(), measuredTimeWidth
                    );
                    maxWidth = Math.max(maxWidth, ScriptedListHudPanel.rowRequiredWidth(
                            ScriptedListHudPanel.COOLDOWNS, baseScale, labelWidth,
                            ScriptedListHudPanel.timePillWidth(timeWidth, baseScale)
                    ));
                }
            }
        }
        rowTextRenderer.end();

        rowTextRenderer.begin(fontScale * 0.92f, false, false);
        String activeCountText = Integer.toString(rows.size());
        float activeLabelWidth = (float) rowTextRenderer.getWidth("Active:", false);
        float activeCountWidth = (float) rowTextRenderer.getWidth(activeCountText, false);
        rowTextRenderer.end();

        float headerWidth = (TITLE_TEXT_X * baseScale) + titleWidth
                + activeLabelWidth + activeCountWidth
                + ((COUNT_LABEL_OFFSET + 12.0f) * baseScale);
        maxWidth = Math.max(maxWidth, headerWidth);

        float contentHeight = showExampleRow ? rowStep : totalAnimatedHeight(animatedRows, rowStep);
        float targetHeight = (showExampleRow || !animatedRows.isEmpty())
                ? (CONTENT_START_Y * baseScale + contentHeight)
                : (HEADER_HEIGHT * baseScale);

        displayWidth = HudRenderUtil.animateDimension(displayWidth, maxWidth);
        displayHeight = HudRenderUtil.animateDimension(displayHeight, targetHeight);
        width = displayWidth;
        height = displayHeight;

        if (!showWidget && widgetScale <= 0.001f && animatedRows.isEmpty()) {
            width = 0.0f;
            height = 0.0f;
            return;
        }

        float drawScale = Math.max(0.0f, widgetScale);
        float drawWidth = displayWidth * drawScale;
        float drawHeight = displayHeight * drawScale;
        if (drawWidth <= 0.0f || drawHeight <= 0.0f) {
            width = 0.0f;
            height = 0.0f;
            return;
        }

        float drawX = x + ((displayWidth - drawWidth) * 0.5f);
        float drawY = y + ((displayHeight - drawHeight) * 0.5f);
        float drawBaseScale = baseScale * drawScale;
        float drawFontScale = fontScale * drawScale;
        float drawHeaderIconH = headerIconH * drawScale;
        float drawHeaderTextH = headerTextH * drawScale;
        float drawRowTextH = rowTextH * drawScale;
        int resolvedHeaderIconColor = uiCounter;
        if (headerIconPulse.get()) {
            int pulsedHeaderIconColor = HudTextEffects.animatedColor(
                    uiCounter,
                    HudTextEffects.Effect.PULSE,
                    headerIconPulseSpeed.get(),
                    (float) (Util.getMillis() / 1000.0),
                    0.0f
            );
            resolvedHeaderIconColor = HudRenderUtil.mixColor(
                    uiCounter,
                    pulsedHeaderIconColor,
                    headerIconPulseIntensity.get() / 100.0f
            );
        }

        HudRenderUtil.ThemeGradient headerIconGradient = isThemeMode()
                ? HudRenderUtil.themeForegroundGradient(255)
                : new HudRenderUtil.ThemeGradient(resolvedHeaderIconColor, resolvedHeaderIconColor, 45.0f);
        if (isThemeMode() && headerIconPulse.get()) {
            headerIconGradient = HudTextEffects.animatedGradient(
                    headerIconGradient,
                    HudTextEffects.Effect.PULSE,
                    headerIconPulseSpeed.get(),
                    (float) (Util.getMillis() / 1000.0),
                    0.0f,
                    headerIconPulseIntensity.get() / 100.0f
            );
        }

        List<LinkedHashMap<String, Object>> panelRows = ScriptedListHudPanel.rows();
        rowTextRenderer.begin(drawFontScale, false, false);
        if (showExampleRow) {
            ItemStack stack = previewStacks()[(int) ((System.currentTimeMillis() / 1000L) % previewStacks().length)];
            LinkedHashMap<String, Object> row = ScriptedListHudPanel.row(
                    "preview",
                    "item",
                    BuiltInRegistries.ITEM.getKey(stack.isEmpty() ? PREVIEW_ITEMS[0] : stack.getItem()).toString(),
                    List.of(ScriptedListHudPanel.textPart("Example Cooldowns", withAlpha(uiText & 0x00FFFFFF, 255), 0.0f)),
                    "**:**",
                    withAlpha(uiCounter & 0x00FFFFFF, 255),
                    withAlpha(uiMuted & 0x00FFFFFF, 130),
                    1.0f
            );
            ScriptedListHudPanel.rowLayoutProgress(row, 1.0f);
            if (isTimePill()) {
                float previewTimeWidth = Math.max(
                        ScriptedListHudPanel.stableNumericTextWidth(
                                rowTextRenderer, "**:**", ScriptedListHudPanel.widestDigitWidth(rowTextRenderer)
                        ),
                        ScriptedListHudPanel.stableNumericTextWidth(
                                rowTextRenderer, formatSeconds(9.9f), ScriptedListHudPanel.widestDigitWidth(rowTextRenderer)
                        )
                );
                ScriptedListHudPanel.timePillTextWidth(row, previewTimeWidth);
                applyTimePill(row, "preview", 0.62f, uiCounter, false, 1.0f);
            }
            panelRows.add(row);
        } else {
            for (AnimatedRow animatedRow : animatedRows) {
                float anim = animatedRow.anim();
                if (anim <= 0.01f) continue;
                float visualAlpha = animatedRow.visualAlpha();
                float layoutProgress = animatedRow.layoutProgress();
                Row rowData = animatedRow.row();
                int rowBaseAlpha = clamp255(Math.round(255.0f * visualAlpha));
                int iconAlpha = getBlinkAlpha(rowData, rowBaseAlpha, 110);
                int textAlpha = getBlinkAlpha(rowData, rowBaseAlpha, 95);
                int timeAlpha = getBlinkAlpha(rowData, rowBaseAlpha, 60);
                LinkedHashMap<String, Object> row = ScriptedListHudPanel.row(
                        rowData.key(),
                        "item",
                        BuiltInRegistries.ITEM.getKey(rowData.stack().getItem()).toString(),
                        List.of(ScriptedListHudPanel.textPart(rowData.name(), withAlpha(uiText & 0x00FFFFFF, textAlpha), 0.0f)),
                        rowData.duration(),
                        withAlpha(rowData.timeColor() & 0x00FFFFFF, timeAlpha),
                        withAlpha(uiMuted & 0x00FFFFFF, Math.max(26, iconAlpha - 120)),
                        visualAlpha
                );
                ScriptedListHudPanel.rowLayoutProgress(row, layoutProgress);
                if (isTimePill()) {
                    float reservedTimeWidth = rightTextWidthReserve.getOrDefault(
                            rowData.key(), (float) rowTextRenderer.getWidth(rowData.duration(), false) / Math.max(0.0001f, drawScale)
                    ) * drawScale;
                    ScriptedListHudPanel.timePillTextWidth(row, reservedTimeWidth);
                    applyTimePill(row, rowData.key(), rowData.timeProgress(), rowData.timeAccentColor(), rowData.danger(), visualAlpha);
                }
                panelRows.add(row);
            }
        }
        rowTextRenderer.end();

        if (shadowEnabled.get()) {
            HudRenderUtil.drawHudShadow(
                    renderer, drawX, drawY, drawWidth, drawHeight,
                    ScriptedListHudPanel.PANEL_RADIUS * drawBaseScale, drawBaseScale,
                    isThemeShadow(), shadowAlpha.get(), 1.0f,
                    themeShadowStrength.get() / 100.0f
            );
        }

        scriptedPanel.render(
                renderer,
                textRenderer,
                ctx,
                tickDelta,
                new ScriptedListHudPanel.Panel(
                        ScriptedListHudPanel.COOLDOWNS,
                        new ScriptedListHudPanel.Palette(uiHeaderLeft, uiHeaderRight, uiBodyLeft, uiBodyRight,
                                uiOutline, uiText, uiMuted, uiCounter, uiTitleText, uiDivider, uiBlurTint),
                        drawX,
                        drawY,
                        drawWidth,
                        drawHeight,
                        drawBaseScale,
                        drawFontScale,
                        drawHeaderIconH,
                        drawHeaderTextH,
                        drawRowTextH,
                        activeLabelWidth * drawScale,
                        activeCountWidth * drawScale,
                        rows.size(),
                        hasEffect(),
                        Math.min(1.0f, (blurAlpha.get() / 255.0f) * (isThemeMode() ? 1.15f : 1.0f)),
                        resolvedHeaderIconColor,
                        isThemeMode(),
                        headerIconGradient.start(),
                        headerIconGradient.end(),
                        headerIconGradient.angleDeg(),
                        HudPanelLayoutModes.current(layoutMode),
                        strokeEnabled.get(),
                        strokeAlpha.get() / 255.0f,
                        isThemeMode() && strokeGradient.get(),
                        resolveStrokeGradientStart(),
                        resolveStrokeGradientEnd(),
                        true,
                        panelRows
                ,
                        HudMaterialChoice.shaderMode(surfaceMaterial.get())
                )
        );
        foregroundReady = false;
    }

    @Override
    public void renderEngineForeground(UiDrawContext renderer,
                                       TextRenderer textRenderer,
                                       GuiGraphicsExtractor ctx,
                                       float tickDelta,
                                       int screenW,
                                       int screenH) {
        if (!foregroundReady || ctx == null || pendingItemTasks.isEmpty()) {
            pendingItemTasks.clear();
            return;
        }
        for (QueuedItemIcon task : pendingItemTasks) {
            // Cooldowns icons live in the same logical HUD space as the panel geometry/text.
            CombatantRenderSystem.ui().drawContext().submit(UiItemComponent.at(task.stack(), task.x(), task.y(), task.scale(), task.seed(), UiItemComponent.ITEM_OVERLAY_NONE, null));
        }
        pendingItemTasks.clear();
    }

    @Override
    public boolean isDraggable() {
        return super.isDraggable();
    }

    private void renderExampleRow(UiDrawContext renderer,
                                  TextRenderer rowTextRenderer,
                                  float fontScale,
                                  float rowTextH,
                                  float baseScale,
                                  float renderWidth,
                                  float centerY,
                                  float renderX) {
        ItemStack stack = previewStacks()[(int) ((System.currentTimeMillis() / 1000L) % previewStacks().length)];
        int textColor = withAlpha(uiText & 0x00FFFFFF, 255);
        int timeColor = withAlpha(uiCounter & 0x00FFFFFF, 255);
        int dividerColor = withAlpha(uiMuted & 0x00FFFFFF, 130);
        float rowContentCenterY = centerY + (ROW_CONTENT_CENTER_OFFSET * baseScale);

        queueItemIcon(pendingItemTasks, stack, renderX + (ROW_ICON_X * baseScale), rowContentCenterY, baseScale, 0);

        CombatantRenderSystem.ui().drawContext().submit(UiRectComponent.fill(
                renderX + (ROW_DIVIDER_X * baseScale),
                rowContentCenterY - ((ROW_DIVIDER_H * baseScale) * 0.5f),
                Math.max(0.5f, 0.5f * baseScale),
                ROW_DIVIDER_H * baseScale,
                dividerColor
        ));

        rowTextRenderer.begin(fontScale, false, false);
        float textY = rowContentCenterY - (rowTextH * 0.5f);
        rowTextRenderer.render("Example Cooldowns",
                renderX + (ROW_TEXT_X * baseScale), textY, new RenderColor(textColor), false);
        float durationWidth = (float) rowTextRenderer.getWidth("**:**", false);
        rowTextRenderer.render("**:**",
                renderX + renderWidth - durationWidth - (ROW_TIME_RIGHT * baseScale),
                textY,
                new RenderColor(timeColor),
                false
        );
        rowTextRenderer.end();
    }

    private void queueItemIcon(List<QueuedItemIcon> itemTasks,
                               ItemStack stack,
                               float iconX,
                               float centerY,
                               float baseScale,
                               int seed) {
        if (itemTasks == null) {
            return;
        }
        if (stack.isEmpty()) {
            return;
        }
        float iconSize = ROW_ICON_VISUAL_SIZE * baseScale;
        float itemScale = iconSize / 16.0f;
        float itemDrawX = iconX;
        float itemDrawY = centerY - (16.0f * itemScale * 0.5f);
        itemTasks.add(new QueuedItemIcon(stack.copy(), itemDrawX, itemDrawY, itemScale, seed));
    }

    private List<Row> collectRows(float tickDelta) {
        List<Row> rows = new ArrayList<>();
        if (mc != null && mc.player != null) {
            var manager = mc.player.getCooldowns();
            int nowTick = ((ItemCooldownManagerAccessor) manager).getTick();

            ((ItemCooldownManagerAccessor) manager).getEntries().forEach((Identifier id, Object entry) -> {
                int remainingTicks = ((ItemCooldownEntryAccessor) entry).getEndTick() - nowTick;
                if (remainingTicks <= 0) return;
                Item item = id != null ? BuiltInRegistries.ITEM.getValue(id) : Items.AIR;
                ItemInfo info = itemInfo(item);
                ItemStack stack = info.stack();
                String name = stack.isEmpty() ? (id != null ? id.getPath() : "Unknown") : info.hoverName();
                String key = "vanilla:" + (id != null ? id.toString() : name);
                float progress = clamp01(manager.getCooldownPercent(stack, tickDelta));
                rows.add(new Row(key, stack, name, formatSeconds(remainingTicks / 20.0f), remainingTicks,
                        uiMuted != 0 ? uiMuted : theme().textMuted(),
                        uiCounter, progress, false));
            });

            PvpCooldowns pvpCooldowns = Modules.get(PvpCooldowns.class);
            boolean pvpEnabled = pvpCooldowns != null && pvpCooldowns.isSystemEnabled();
            if (pvpEnabled && pvpCooldowns.shouldRenderWidget()) {
                boolean inPvp = CooldownsState.MANAGER.isInPvp();
                int stateColor = inPvp ? PVP_ACTIVE_COLOR : PVP_IDLE_COLOR;
                for (Item item : CooldownRegistry.trackedItems()) {
                    ItemCooldownSnapshot snapshot = CooldownsState.MANAGER.snapshot(item);
                    if (!snapshot.visible()) continue;

                    float seconds = snapshot.cooling()
                            ? snapshot.cooldownRemainingMs() / 1000.0f
                            : snapshot.useWindowRemainingMs() / 1000.0f;
                    String text = snapshot.cooling() || isTimePill()
                            ? formatSeconds(seconds)
                            : snapshot.compactText();
                    int remainingTicks = snapshot.cooling()
                            ? Math.max(1, Math.round(seconds * 20.0f))
                            : Math.max(1, Math.round(Math.max(1.0f, seconds) * 20.0f));
                    ItemInfo info = itemInfo(item);
                    ItemStack stack = info.stack();
                    rows.add(new Row(
                            "pvp:" + BuiltInRegistries.ITEM.getKey(item),
                            stack,
                            info.hoverName(),
                            text,
                            remainingTicks,
                            snapshot.cooling() ? stateColor : (uiMuted != 0 ? uiMuted : theme().textMuted()),
                            stateColor,
                            snapshot.cooling()
                                    ? snapshot.cooldownProgress()
                                    : remainingFraction(snapshot.useWindowRemainingMs(), snapshot.useWindowTotalMs()),
                            false
                    ));
                }
            }

            if (pvpEnabled && PvpState.isActive()) {
                Float secondsLeft = PvpState.getSecondsLeft();
                if (secondsLeft != null && secondsLeft > 0.0f) {
                    int remainingTicks = Math.max(1, Math.round(secondsLeft * 20.0f));
                    ItemInfo pearlInfo = itemInfo(Items.ENDER_PEARL);
                    ItemStack pearlStack = pearlInfo.stack();
                    rows.add(new Row(
                            "pvpban:" + BuiltInRegistries.ITEM.getKey(Items.ENDER_PEARL),
                            pearlStack,
                            pearlInfo.hoverName(),
                            formatSeconds(secondsLeft),
                            remainingTicks,
                            PVP_BLOCKED_COLOR,
                            PVP_BLOCKED_COLOR,
                            pvpTagProgress(secondsLeft),
                            true
                    ));
                    ItemInfo chorusInfo = itemInfo(Items.CHORUS_FRUIT);
                    ItemStack chorusStack = chorusInfo.stack();
                    rows.add(new Row(
                            "pvpban:" + BuiltInRegistries.ITEM.getKey(Items.CHORUS_FRUIT),
                            chorusStack,
                            chorusInfo.hoverName(),
                            formatSeconds(secondsLeft),
                            remainingTicks,
                            PVP_BLOCKED_COLOR,
                            PVP_BLOCKED_COLOR,
                            pvpTagProgress(secondsLeft),
                            true
                    ));
                }
            }
        }

        rows.sort((a, b) -> String.CASE_INSENSITIVE_ORDER.compare(a.name(), b.name()));
        return rows;
    }

    private List<AnimatedRow> animateRows(List<Row> rows) {
        Map<String, Row> current = new LinkedHashMap<>();
        for (Row row : rows) {
            current.put(row.key(), row);
        }

        Map<String, Row> merged = new LinkedHashMap<>();
        merged.putAll(current);
        for (Map.Entry<String, Row> entry : lastEntries.entrySet()) {
            merged.putIfAbsent(entry.getKey(), entry.getValue());
        }
        lastEntries.clear();
        lastEntries.putAll(merged);

        List<String> toRemove = new ArrayList<>();
        for (Map.Entry<String, Row> entry : lastEntries.entrySet()) {
            String key = entry.getKey();
            float target = current.containsKey(key) ? 1.0f : 0.0f;
            float anim = entryAnim.getOrDefault(key, 0.0f);
            anim = AnimationUtility.approach(anim, target, AnimationUtility.deltaTime(), 12.0f);
            anim = AnimationUtility.snap(anim, target, 0.02f);
            if (anim <= 0.0f && target <= 0.0f) {
                toRemove.add(key);
            } else {
                entryAnim.put(key, anim);
            }
        }
        for (String key : toRemove) {
            entryAnim.remove(key);
            lastEntries.remove(key);
            rightTextWidthReserve.remove(key);
        }

        List<AnimatedRow> out = new ArrayList<>();
        for (Map.Entry<String, Row> entry : lastEntries.entrySet()) {
            float anim = entryAnim.getOrDefault(entry.getKey(), 0.0f);
            if (anim > 0.01f) {
                out.add(new AnimatedRow(entry.getValue(), anim, !current.containsKey(entry.getKey())));
            }
        }
        return out;
    }

    private float totalAnimatedHeight(List<AnimatedRow> rows, float rowStep) {
        float out = 0.0f;
        for (AnimatedRow row : rows) {
            out += rowStep * row.layoutProgress();
        }
        return out;
    }

    private int getBlinkAlpha(Row row, int baseAlpha, int minAlphaFloor) {
        if (!blink.get()) {
            return baseAlpha;
        }
        if (row.remainingTicks() <= 0 || row.remainingTicks() > BLINK_THRESHOLD_TICKS) {
            return baseAlpha;
        }

        double wave = Math.sin(System.currentTimeMillis() * BLINK_SPEED);
        float factor = (float) ((wave + 1.0) * 0.5);
        int minAlpha = Math.max(0, Math.min(baseAlpha, minAlphaFloor));
        return clamp255(Math.round(minAlpha + (baseAlpha - minAlpha) * (1.0f - factor)));
    }

    private void applyTimePill(LinkedHashMap<String, Object> row,
                               String key,
                               float progress,
                               int semanticAccent,
                               boolean danger,
                               float rowAlpha) {
        float clampedProgress = clamp01(progress);
        float pulse = timePulse(key, danger, clampedProgress);
        float panelAlpha = Math.max((uiBodyLeft >>> 24) & 0xFF, (uiBodyRight >>> 24) & 0xFF) / 255.0f;
        int localAlpha = clamp255(Math.round(timePillAlpha.get()
                * Math.max(0.0f, Math.min(1.0f, rowAlpha))
                * panelAlpha));

        HudRenderUtil.ThemeGradient themeGradient = isThemeMode()
                ? HudRenderUtil.themeAccentGradient(255)
                : new HudRenderUtil.ThemeGradient(uiCounter, uiCounter, 0.0f);
        int accentStart = HudRenderUtil.mixColor(themeGradient.start(), semanticAccent, danger ? 0.78f : 0.32f);
        int accentEnd = HudRenderUtil.mixColor(themeGradient.end(), semanticAccent, danger ? 0.70f : 0.26f);

        int fillStartRgb = HudRenderUtil.mixColor(uiBodyLeft, accentStart, 0.17f + pulse * 0.06f);
        int fillEndRgb = HudRenderUtil.mixColor(uiBodyRight, accentEnd, 0.13f + pulse * 0.05f);
        int strokeStartRgb = HudRenderUtil.mixColor(uiOutline, accentStart, 0.46f + pulse * 0.24f);
        int strokeEndRgb = HudRenderUtil.mixColor(uiOutline, accentEnd, 0.40f + pulse * 0.20f);

        int fillAlpha = clamp255(Math.round(localAlpha * (0.42f + pulse * 0.09f)));
        int strokeAlpha = clamp255(Math.round(localAlpha * (0.56f + pulse * 0.26f)));
        int baseArcAlpha = clamp255(Math.round(localAlpha * 0.34f));
        int arcAlpha = clamp255(Math.round(localAlpha * (0.84f + pulse * 0.16f)));

        // Shared arc convention: 0 degrees is 12 o'clock. Full progress closes at 360.
        float arcStart = 0.0f;
        float arcEnd = 360.0f * clampedProgress;
        ScriptedListHudPanel.timePill(
                row,
                arcStart,
                arcEnd,
                withAlpha(fillStartRgb & 0x00FFFFFF, fillAlpha),
                withAlpha(fillEndRgb & 0x00FFFFFF, fillAlpha),
                withAlpha(strokeStartRgb & 0x00FFFFFF, strokeAlpha),
                withAlpha(strokeEndRgb & 0x00FFFFFF, strokeAlpha),
                withAlpha(uiMuted & 0x00FFFFFF, baseArcAlpha),
                withAlpha(accentStart & 0x00FFFFFF, arcAlpha),
                withAlpha(accentEnd & 0x00FFFFFF, arcAlpha)
        );
    }

    private float timePulse(String key, boolean danger, float progress) {
        double speed = danger ? 0.0084 : 0.0050;
        double phase = Util.getMillis() * speed + Math.floorMod(key.hashCode(), 991) * 0.029;
        float wave = (float) ((Math.sin(phase) + 1.0) * 0.5);
        float urgency = 1.0f - clamp01(progress);
        float weight = danger
                ? 0.26f + 0.74f * urgency * urgency
                : 0.10f + 0.36f * urgency;
        return clamp01(wave * weight);
    }

    private static float remainingFraction(long remainingMs, long totalMs) {
        if (totalMs <= 0L) return 1.0f;
        return clamp01((float) remainingMs / (float) totalMs);
    }

    private static float clamp01(float value) {
        return Math.max(0.0f, Math.min(1.0f, value));
    }

    private static float pvpTagProgress(float secondsLeft) {
        Float maxSeconds = PvpState.getMaxSeconds();
        if (maxSeconds == null || maxSeconds <= 0.0f) return 1.0f;
        return clamp01(secondsLeft / maxSeconds);
    }

    private void updatePalette() {
        if (isThemeMode()) {
            int alpha = bgAlpha.get();
            int window = HudRenderUtil.setAlpha(theme().windowBg(), alpha);
            int header = HudRenderUtil.setAlpha(
                    HudRenderUtil.mixColor(theme().windowHeader(), theme().surface(), 0.18f),
                    Math.min(255, alpha + 14)
            );
            int surface = HudRenderUtil.setAlpha(
                    HudRenderUtil.mixColor(theme().surface(), theme().windowBg(), 0.22f),
                    Math.min(255, alpha + 6)
            );
            int deep = HudRenderUtil.setAlpha(
                    HudRenderUtil.mixColor(theme().surface(), theme().windowHeader(), 0.42f),
                    Math.min(255, alpha + 18)
            );

            uiHeaderLeft = HudRenderUtil.mixColor(header, window, 0.22f);
            uiHeaderRight = HudRenderUtil.mixColor(surface, header, 0.52f);
            uiBodyLeft = HudRenderUtil.mixColor(window, surface, 0.24f);
            uiBodyRight = HudRenderUtil.mixColor(deep, surface, 0.18f);
            if (isAccentPanelStyle()) {
                uiHeaderLeft = HudRenderUtil.accentSurface(uiHeaderLeft, 0.18f);
                uiHeaderRight = HudRenderUtil.accentSurface(uiHeaderRight, 0.26f);
                uiBodyLeft = HudRenderUtil.accentSurface(uiBodyLeft, 0.20f);
                uiBodyRight = HudRenderUtil.accentSurface(uiBodyRight, 0.30f);
            } else if (isGradientPanelStyle()) {
                float strength = themeGradientStrength.get() / 100.0f;
                HudRenderUtil.ThemeGradient gradient = HudRenderUtil.themePanelGradient(255);
                uiHeaderLeft = HudRenderUtil.gradientSurface(uiHeaderLeft, gradient.start(), strength);
                uiHeaderRight = HudRenderUtil.gradientSurface(uiHeaderRight, gradient.end(), strength);
                uiBodyLeft = HudRenderUtil.gradientSurface(uiBodyLeft, gradient.start(), strength * 0.92f);
                uiBodyRight = HudRenderUtil.gradientSurface(uiBodyRight, gradient.end(), strength);
            }
            uiOutline = HudRenderUtil.setAlpha(
                    HudRenderUtil.mixColor(theme().windowStroke(), theme().strokeSoft(), 0.18f),
                    Math.min(255, Math.max(182, alpha + 36))
            );
            uiText = theme().textPrimary();
            uiTitleText = HudRenderUtil.mixColor(theme().textPrimary(), theme().accent(), 0.14f);
            uiMuted = HudRenderUtil.mixColor(theme().textMuted(), theme().textPrimary(), 0.16f);
            uiCounter = HudRenderUtil.mixColor(theme().accent(), theme().textPrimary(), 0.38f);
            uiDivider = HudRenderUtil.scaleAlpha(uiMuted, 0.68f);
            uiBlurTint = HudRenderUtil.mixColor(
                    HudRenderUtil.mixColor(uiHeaderRight, uiBodyRight, 0.5f),
                    theme().accent(),
                    0.14f
            );
            return;
        }

        uiHeaderLeft = bg.getArgb();
        uiHeaderRight = bg2.getArgb();
        uiBodyLeft = HudRenderUtil.mixColor(bg.getArgb(), bg2.getArgb(), 0.15f);
        uiBodyRight = bg2.getArgb();
        uiOutline = stroke.getArgb();
        uiText = text.getArgb();
        uiTitleText = uiText;
        uiMuted = muted.getArgb();
        uiCounter = HudRenderUtil.mixColor(text.getArgb(), 0xFFE1E1FF, 0.20f);
        uiDivider = HudRenderUtil.scaleAlpha(uiMuted, 0.55f);
        uiBlurTint = HudRenderUtil.mixColor(uiHeaderLeft, uiBodyRight, 0.5f);
    }

    private String formatSeconds(float seconds) {
        if (seconds >= 10.0f) {
            return FastFormat.noDecimals(seconds) + "s";
        }
        return FastFormat.oneDecimal(Math.round(seconds * 10.0f) / 10.0f) + "s";
    }

    private int withAlpha(int rgb, int alpha) {
        return (clamp255(alpha) << 24) | (rgb & 0x00FFFFFF);
    }

    private boolean isThemeMode() {
        return COLOR_THEME.equals(colorMode.get());
    }

    private boolean isAccentPanelStyle() {
        return isThemeMode() && HudRenderUtil.PANEL_STYLE_ACCENT.equals(panelStyle.get());
    }

    private boolean isGradientPanelStyle() {
        return isThemeMode() && HudRenderUtil.PANEL_STYLE_GRADIENT.equals(panelStyle.get());
    }

    private boolean isThemeShadow() {
        return shadowEnabled.get() && isThemeMode()
                && HudRenderUtil.SHADOW_MODE_THEME.equals(shadowMode.get());
    }

    private int resolveStrokeGradientStart() {
        if (!isThemeMode()) return stroke.getArgb();
        return HudRenderUtil.themeAccentGradient(255).start();
    }

    private int resolveStrokeGradientEnd() {
        if (!isThemeMode()) return stroke.getArgb();
        return HudRenderUtil.themeAccentGradient(255).end();
    }

    private boolean isCustomMode() {
        return COLOR_CUSTOM.equals(colorMode.get());
    }

    private boolean isTimePill() {
        return TIME_PILL.equals(timeDisplay.get());
    }

    private boolean hasEffect() {
        return !EFFECT_NONE.equals(bgEffect.get());
    }

    private record Row(String key, ItemStack stack, String name, String duration, int remainingTicks, int timeColor,
                       int timeAccentColor, float timeProgress, boolean danger) {
    }

    private record AnimatedRow(Row row, float anim, boolean exiting) {
        float layoutProgress() {
            float a = clamp01(anim);
            return exiting ? (float) Math.sqrt(a) : a;
        }

        float visualAlpha() {
            float a = clamp01(anim);
            if (!exiting) return a;
            float t = clamp01((a - 0.18f) / 0.64f);
            return t * t * (3.0f - 2.0f * t);
        }
    }

    private record QueuedItemIcon(ItemStack stack, float x, float y, float scale, int seed) {
    }
}
