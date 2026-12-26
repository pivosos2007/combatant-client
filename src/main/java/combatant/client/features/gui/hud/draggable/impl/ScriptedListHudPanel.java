/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.hud.draggable.impl;

import combatant.client.features.gui.hud.script.HudScriptLayouts;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.render.UiProjectionMode;
import combatant.client.render.engine.renderer.ui.runtime.render.UiRenderContext;
import combatant.client.render.engine.renderer.ui.runtime.script.CachedUiScriptRuntime;
import combatant.client.render.engine.renderer.ui.runtime.script.UiScriptColor;
import combatant.client.render.engine.renderer.ui.runtime.script.UiScriptModule;
import combatant.client.render.engine.renderer.ui.runtime.script.UiScriptModuleHandle;
import combatant.client.render.engine.text.TextRenderer;
import combatant.client.render.engine.text.TextSizing;
import combatant.client.util.resources.asset.UiScriptAsset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

@UiScriptAsset("combatant:modules/hud/draggable/list_panel")
final class ScriptedListHudPanel {
    static final Variant POTIONS = new Variant(
            "potions", "Potions", String.valueOf((char) 0x42),
            95.0f, 22.0f, 3.0f,
            8.0f, 7.0f, 8.0f, 2.1f
    );
    static final Variant COOLDOWNS = new Variant(
            "cooldowns", "Cooldowns", "C",
            110.0f, 22.0f, 2.5f,
            8.0f, 6.0f, 8.0f, 1.9f
    );
    static final Variant GAUGES = new Variant(
            "gauges", "Gauges", "", 115.0f, 22.0f, 3.0f,
            8.0f, 6.0f, 8.0f, 2.1f, "IconsNur", 1.0f, "chart-spline"
    );
    static final Variant ADMINS = new Variant(
            "admins", "Admins", String.valueOf((char) 0x45),
            96.0f, 22.0f, 3.0f,
            8.0f, 6.0f, 8.0f, 1.95f
    );
    static final Variant KEYBINDS = new Variant(
            "keybinds", "Keybinds", "M",
            102.0f, 22.0f, 3.0f,
            8.0f, 6.0f, 8.0f, 1.95f,
            "Icons", 1.18f
    );
    static final float HEADER_HEIGHT = 15.5f;
    static final float BODY_Y_OFFSET = 18.5f;
    static final float CONTENT_START_Y = 25.0f;
    static final float BODY_INSET_Y = 6.5f;
    static final float ROW_STEP = 11.0f;
    static final float PANEL_RADIUS = 4.0f;
    static final float PANEL_STROKE = 0.55f;

    // Shared timed-list geometry. Text width itself is never guessed from character count:
    // callers pass a TextRenderer-measured stable glyph reservation into the row props.
    static final float ROW_TEXT_START_X = 18.0f;
    static final float ROW_TEXT_RIGHT_GAP = 4.0f;
    static final float TIME_PILL_HEIGHT = 8.4f;
    static final float TIME_PILL_LEFT_PAD = 2.0f;
    static final float TIME_PILL_RING_BOX = 6.5f;
    static final float TIME_PILL_RING_TEXT_GAP = 1.35f;
    static final float TIME_PILL_RIGHT_PAD = 2.3f;
    private static final Object[] EMPTY_OBJECTS = new Object[0];
    private final UiScriptModuleHandle moduleHandle = HudScriptLayouts.handle(ScriptedListHudPanel.class);
    private final CachedUiScriptRuntime runtime = new CachedUiScriptRuntime(HudScriptLayouts.runtimeReporter());
    private final PatchCache patchCache = new PatchCache();
    private BoundsCache boundsCache;

    static String hex(int argb) {
        return UiScriptColor.hex(argb);
    }

    static LinkedHashMap<String, Object> textPart(String text, int color, float x) {
        LinkedHashMap<String, Object> part = new LinkedHashMap<>();
        part.put("text", text != null ? text : "");
        part.put("color", hex(color));
        part.put("x", x);
        return part;
    }

    static LinkedHashMap<String, Object> row(String key,
                                                        String iconKind,
                                                        String icon,
                                                        List<LinkedHashMap<String, Object>> nameParts,
                                                        String rightText,
                                                        int rightColor,
                                                        int dividerColor,
                                                        float alpha) {
        LinkedHashMap<String, Object> row = new LinkedHashMap<>();
        row.put("key", key != null ? key : "");
        row.put("iconKind", iconKind != null ? iconKind : "");
        row.put("icon", icon != null ? icon : "");
        row.put("nameParts", nameParts != null ? nameParts.toArray() : new Object[0]);
        row.put("rightText", rightText != null ? rightText : "");
        row.put("rightColor", hex(rightColor));
        row.put("dividerColor", hex(dividerColor));
        row.put("alpha", alpha);
        return row;
    }


    static void timePill(LinkedHashMap<String, Object> row,
                         float arcStart,
                         float arcEnd,
                         int fillStart,
                         int fillEnd,
                         int strokeStart,
                         int strokeEnd,
                         int arcBase,
                         int arcStartColor,
                         int arcEndColor) {
        if (row == null) return;
        row.put("rightMode", "time-pill");
        row.put("timeArcStart", arcStart);
        row.put("timeArcEnd", arcEnd);
        row.put("timeFillStart", hex(fillStart));
        row.put("timeFillEnd", hex(fillEnd));
        row.put("timeStrokeStart", hex(strokeStart));
        row.put("timeStrokeEnd", hex(strokeEnd));
        row.put("timeArcBase", hex(arcBase));
        row.put("timeArcStartColor", hex(arcStartColor));
        row.put("timeArcEndColor", hex(arcEndColor));
    }

    static void rowLayoutProgress(LinkedHashMap<String, Object> row, float layoutProgress) {
        if (row == null) return;
        row.put("layoutProgress", Math.max(0.0f, Math.min(1.0f, layoutProgress)));
    }

    static void timePillTextWidth(LinkedHashMap<String, Object> row, float rightTextWidth) {
        if (row == null) return;
        row.put("rightTextWidth", Math.max(0.0f, rightTextWidth));
    }

    static float widestDigitWidth(TextRenderer renderer) {
        if (renderer == null) return 0.0f;
        float widest = 0.0f;
        for (char c = '0'; c <= '9'; c++) {
            widest = Math.max(widest, (float) renderer.getWidth(String.valueOf(c), false));
        }
        return widest;
    }

    static float stableNumericTextWidth(TextRenderer renderer, String text, float widestDigitWidth) {
        if (renderer == null) return 0.0f;
        String value = text != null ? text : "";
        float width = 0.0f;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c >= '0' && c <= '9') {
                width += widestDigitWidth;
            } else {
                width += (float) renderer.getWidth(String.valueOf(c), false);
            }
        }
        return Math.max(width, (float) renderer.getWidth(value, false));
    }

    static float reserveMeasuredWidth(Map<String, Float> reserve,
                                      String key,
                                      float measuredWidth) {
        if (reserve == null) return Math.max(0.0f, measuredWidth);
        String safeKey = key != null ? key : "";
        float next = Math.max(Math.max(0.0f, measuredWidth), reserve.getOrDefault(safeKey, 0.0f));
        reserve.put(safeKey, next);
        return next;
    }

    static float timePillWidth(float measuredTextWidth, float baseScale) {
        float chrome = TIME_PILL_LEFT_PAD + TIME_PILL_RING_BOX
                + TIME_PILL_RING_TEXT_GAP + TIME_PILL_RIGHT_PAD;
        return Math.max(0.0f, measuredTextWidth) + chrome * Math.max(0.0f, baseScale);
    }

    static float rowRequiredWidth(Variant variant,
                                  float baseScale,
                                  float labelWidth,
                                  float rightVisualWidth) {
        float scale = Math.max(0.0f, baseScale);
        float rightPad = (variant != null ? variant.rowRightPad : 8.0f) * scale;
        return ROW_TEXT_START_X * scale
                + Math.max(0.0f, labelWidth)
                + ROW_TEXT_RIGHT_GAP * scale
                + Math.max(0.0f, rightVisualWidth)
                + rightPad;
    }

    static String idString(Identifier id) {
        return id != null ? id.toString() : "";
    }

    private static String string(Object value) {
        return value instanceof String s ? s : "";
    }

    private static int intValue(Object value) {
        return value instanceof Number n ? n.intValue() : 0;
    }

    private static int digitCount(int value) {
        if (value < 10) return 1;
        if (value < 100) return 2;
        if (value < 1000) return 3;
        if (value < 10000) return 4;
        if (value < 100000) return 5;
        if (value < 1000000) return 6;
        if (value < 10000000) return 7;
        if (value < 100000000) return 8;
        if (value < 1000000000) return 9;
        return 10;
    }

    static BoundsCache boundsCacheFor(BoundsCache current, UiRuntime runtime, String variantId) {
        if (current != null && current.runtime == runtime && current.revision == runtime.treeRevision()
                && (variantId == null ? current.variantId == null : variantId.equals(current.variantId))) {
            return current;
        }
        return new BoundsCache(runtime, variantId);
    }

    private static float floatValue(Object value) {
        return value instanceof Number n ? n.floatValue() : 0.0f;
    }

    private static void putPatch(LinkedHashMap<String, LinkedHashMap<String, Object>> patches,
                                 String key,
                                 String prop,
                                 Object value) {
        LinkedHashMap<String, Object> patch = patches.get(key);
        if (patch == null) {
            patch = new LinkedHashMap<>();
            patches.put(key, patch);
        }
        patch.put(prop, value);
    }

    static List<LinkedHashMap<String, Object>> rows() {
        return new ArrayList<>();
    }

    boolean render(UiDrawContext renderer,
                   TextRenderer textRenderer,
                   GuiGraphicsExtractor ctx,
                   float tickDelta,
                   Panel panel) {
        if (renderer == null || panel == null || panel.width <= 0.0f || panel.height <= 0.0f) return false;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getResourceManager() == null) return false;

        HudScriptLayouts.pollReloadCombo(mc);
        if (moduleHandle.consumeChanged()) {
            runtime.reset();
            boundsCache = null;
        }

        UiScriptModule module = ensureModule(mc);
        if (module == null) return false;

        TextRenderer fallback = textRenderer != null ? textRenderer : TextRenderer.get();
        // Props are only materialised when the cached tree has to be (re)built.
        float logicalWidth = panel.templateWidth();
        float logicalHeight = panel.templateHeight();
        patchCache.bind(panel);
        UiRuntime baked = runtime.bake(
                moduleHandle,
                module,
                panel.variant.id,
                panel.treeSignature(),
                logicalWidth,
                logicalHeight,
                fallback,
                0.0f,
                0.0f,
                logicalWidth,
                logicalHeight,
                panel::toProps,
                patchCache
        );
        if (baked == null) return false;
        BoundsCache bounds = boundsCacheFor(boundsCache, baked, panel.variant.id);
        boundsCache = bounds;
        baked.render(new UiRenderContext(renderer, fallback, ctx, tickDelta, UiProjectionMode.CURRENT)
                .at(panel.x, panel.y, panel.renderScale()), () -> panel.patchAnimatedBounds(baked.root(), bounds));
        return true;
    }

    private UiScriptModule ensureModule(Minecraft mc) {
        if (!moduleHandle.ensureLoaded(mc.getResourceManager())) {
            HudScriptLayouts.reportLoadError(moduleHandle);
            return null;
        }
        moduleHandle.consumeChanged();
        return moduleHandle.module();
    }

    record Variant(String id,
                   String title,
                   String headerIcon,
                   float minWidth,
                   float countLabelOffset,
                   float countValueOffset,
                   float rowIconSize,
                   float rowDividerH,
                   float rowRightPad,
                   float rowCenterOffset,
                   String headerIconFont,
                   float headerIconScale,
                   String headerIconAsset) {
        Variant(String id, String title, String headerIcon, float minWidth,
                float countLabelOffset, float countValueOffset, float rowIconSize,
                float rowDividerH, float rowRightPad, float rowCenterOffset,
                String headerIconFont, float headerIconScale) {
            this(id, title, headerIcon, minWidth, countLabelOffset, countValueOffset,
                    rowIconSize, rowDividerH, rowRightPad, rowCenterOffset,
                    headerIconFont, headerIconScale, "");
        }
        Variant(String id,
                String title,
                String headerIcon,
                float minWidth,
                float countLabelOffset,
                float countValueOffset,
                float rowIconSize,
                float rowDividerH,
                float rowRightPad,
                float rowCenterOffset) {
            this(id, title, headerIcon, minWidth, countLabelOffset, countValueOffset,
                    rowIconSize, rowDividerH, rowRightPad, rowCenterOffset, "IconsNur", 1.0f, "");
        }
    }

    record Palette(int headerLeft,
                   int headerRight,
                   int bodyLeft,
                   int bodyRight,
                   int outline,
                   int text,
                   int muted,
                   int counter,
                   int titleText,
                   int divider,
                   int blurTint) {
        LinkedHashMap<String, Object> toProps() {
            LinkedHashMap<String, Object> out = new LinkedHashMap<>();
            out.put("headerLeft", hex(headerLeft));
            out.put("headerRight", hex(headerRight));
            out.put("bodyLeft", hex(bodyLeft));
            out.put("bodyRight", hex(bodyRight));
            out.put("outline", hex(outline));
            out.put("text", hex(text));
            out.put("muted", hex(muted));
            out.put("counter", hex(counter));
            out.put("titleText", hex(titleText));
            out.put("divider", hex(divider));
            out.put("blurTint", hex(blurTint));
            return out;
        }
    }

    record Panel(Variant variant, Palette palette, float x, float y, float width, float height, float renderScale,
                 float fontScale, float headerIconHeight, float headerTextHeight, float rowTextHeight,
                 float countLabelWidth, float countValueWidth,
                 int activeCount, boolean blur, float blurAlpha, int headerIconColor,
                 boolean headerIconGradient, int headerIconGradientStart, int headerIconGradientEnd, float headerIconGradientAngle,
                 String layout, boolean strokeEnabled, float strokeAlpha, boolean strokeGradient,
                 int strokeStartColor, int strokeEndColor, boolean shadowControlled,
                 List<LinkedHashMap<String, Object>> rows, String materialMode) {
        Panel(Variant variant,
              Palette palette,
              float x,
              float y,
              float width,
              float height,
              float renderScale,
              float fontScale,
              float headerIconHeight,
              float headerTextHeight,
              float rowTextHeight,
              float countLabelWidth,
              float countValueWidth,
              int activeCount,
              boolean blur,
              float blurAlpha,
              int headerIconColor,
              boolean headerIconGradient,
              int headerIconGradientStart,
              int headerIconGradientEnd,
              float headerIconGradientAngle,
              String layout,
              boolean strokeEnabled,
              float strokeAlpha,
              boolean strokeGradient,
              int strokeStartColor,
              int strokeEndColor,
              boolean shadowControlled,
              List<LinkedHashMap<String, Object>> rows, String materialMode) {
            this.variant = variant;
            this.palette = palette;
            this.x = x;
            this.y = y;
            this.width = width;
            this.height = height;
            this.renderScale = Math.max(0.0001f, renderScale);
            this.fontScale = fontScale;
            this.headerIconHeight = headerIconHeight;
            this.headerTextHeight = headerTextHeight;
            this.rowTextHeight = rowTextHeight;
            this.countLabelWidth = countLabelWidth;
            this.countValueWidth = countValueWidth;
            this.activeCount = activeCount;
            this.blur = blur;
            this.blurAlpha = blurAlpha;
            this.headerIconColor = headerIconColor;
            this.headerIconGradient = headerIconGradient;
            this.headerIconGradientStart = headerIconGradientStart;
            this.headerIconGradientEnd = headerIconGradientEnd;
            this.headerIconGradientAngle = headerIconGradientAngle;
            this.layout = layout != null ? layout : HudPanelLayoutModes.SPLIT_HEADER;
            this.strokeEnabled = strokeEnabled;
            this.strokeAlpha = Math.max(0.0f, Math.min(1.0f, strokeAlpha));
            this.strokeGradient = strokeGradient;
            this.strokeStartColor = strokeStartColor;
            this.strokeEndColor = strokeEndColor;
            this.shadowControlled = shadowControlled;
            this.rows = rows != null ? rows : List.of();
            this.materialMode = materialMode != null ? materialMode : "";
        }

        float logical(float renderValue) {
            return Math.round(renderValue / renderScale * 1024.0f) / 1024.0f;
        }

        private List<LinkedHashMap<String, Object>> logicalRows() {
            if (rows.isEmpty()) return List.of();
            List<LinkedHashMap<String, Object>> normalized = new ArrayList<>(rows.size());
            for (LinkedHashMap<String, Object> row : rows) {
                LinkedHashMap<String, Object> copy = new LinkedHashMap<>(row);
                copy.put("layoutProgress", 1.0f);
                Object rightTextWidth = copy.get("rightTextWidth");
                if (rightTextWidth instanceof Number number) {
                    copy.put("rightTextWidth", logical(number.floatValue()));
                }
                Object partsValue = copy.get("nameParts");
                if (partsValue instanceof Object[] parts) {
                    Object[] normalizedParts = new Object[parts.length];
                    for (int i = 0; i < parts.length; i++) {
                        Object partValue = parts[i];
                        if (partValue instanceof Map<?, ?> part) {
                            LinkedHashMap<String, Object> partCopy = new LinkedHashMap<>();
                            for (Map.Entry<?, ?> entry : part.entrySet()) {
                                if (entry.getKey() != null) partCopy.put(String.valueOf(entry.getKey()), entry.getValue());
                            }
                            Object x = partCopy.get("x");
                            if (x instanceof Number number) partCopy.put("x", logical(number.floatValue()));
                            normalizedParts[i] = partCopy;
                        } else {
                            normalizedParts[i] = partValue;
                        }
                    }
                    copy.put("nameParts", normalizedParts);
                }
                normalized.add(copy);
            }
            return normalized;
        }

        LinkedHashMap<String, Object> toProps() {
            LinkedHashMap<String, Object> out = new LinkedHashMap<>();
            out.put("id", variant.id);
            out.put("title", variant.title);
            out.put("headerIcon", variant.headerIcon);
            out.put("width", templateWidth());
            out.put("height", templateHeight());
            out.put("fontSize", TextSizing.sizeForScale(logical(fontScale)));
            out.put("headerIconHeight", logical(headerIconHeight));
            out.put("headerTextHeight", logical(headerTextHeight));
            out.put("rowTextHeight", logical(rowTextHeight));
            out.put("countLabelWidth", logical(countLabelWidth));
            out.put("countValueWidth", logical(countValueWidth));
            out.put("activeCount", activeCount);
            out.put("materialMode", materialMode);
            out.put("blur", blur);
            out.put("blurAlpha", blurAlpha);
            out.put("headerIconColor", hex(headerIconColor));
            out.put("headerIconGradient", headerIconGradient);
            out.put("headerIconGradientStart", hex(headerIconGradientStart));
            out.put("headerIconGradientEnd", hex(headerIconGradientEnd));
            out.put("headerIconGradientAngle", headerIconGradientAngle);
            out.put("layout", layout);
            out.put("strokeEnabled", strokeEnabled);
            out.put("strokeAlpha", strokeAlpha);
            out.put("strokeGradient", strokeGradient);
            out.put("strokeStartColor", hex(strokeStartColor));
            out.put("strokeEndColor", hex(strokeEndColor));
            out.put("shadowControlled", shadowControlled);
            out.put("palette", palette.toProps());
            out.put("rows", logicalRows().toArray());
            out.put("variant", variantProps());
            return out;
        }

        private Map<String, Object> variantProps() {
            LinkedHashMap<String, Object> out = new LinkedHashMap<>();
            out.put("minWidth", variant.minWidth);
            out.put("countLabelOffset", variant.countLabelOffset);
            out.put("countValueOffset", variant.countValueOffset);
            out.put("rowIconSize", variant.rowIconSize);
            out.put("rowDividerH", variant.rowDividerH);
            out.put("rowRightPad", variant.rowRightPad);
            out.put("rowCenterOffset", variant.rowCenterOffset);
            out.put("headerIconFont", variant.headerIconFont);
            out.put("headerIconScale", variant.headerIconScale);
            out.put("headerIconAsset", variant.headerIconAsset);
            out.put("timePillHeight", TIME_PILL_HEIGHT);
            out.put("timePillLeftPad", TIME_PILL_LEFT_PAD);
            out.put("timePillRingBox", TIME_PILL_RING_BOX);
            out.put("timePillRingTextGap", TIME_PILL_RING_TEXT_GAP);
            out.put("timePillRightPad", TIME_PILL_RIGHT_PAD);
            return out;
        }

        long treeSignature() {
            long h = 0xcbf29ce484222325L;
            h = CachedUiScriptRuntime.mix(h, materialMode);
            h = CachedUiScriptRuntime.mix(h, variant.id);
            h = mixVariant(h);
            h = mixPalette(h);
            h = CachedUiScriptRuntime.mix(h, TextSizing.sizeForScale(logical(fontScale)));
            h = CachedUiScriptRuntime.mix(h, logical(headerIconHeight));
            h = CachedUiScriptRuntime.mix(h, logical(headerTextHeight));
            h = CachedUiScriptRuntime.mix(h, logical(rowTextHeight));
            h = CachedUiScriptRuntime.mix(h, logical(countLabelWidth));
            h = CachedUiScriptRuntime.mix(h, logical(countValueWidth));
            h = CachedUiScriptRuntime.mix(h, blur);
            h = CachedUiScriptRuntime.mix(h, blurAlpha);
            h = CachedUiScriptRuntime.mix(h, headerIconGradient);
            h = CachedUiScriptRuntime.mix(h, headerIconGradientAngle);
            h = CachedUiScriptRuntime.mix(h, layout);
            h = CachedUiScriptRuntime.mix(h, strokeEnabled);
            h = CachedUiScriptRuntime.mix(h, strokeAlpha);
            h = CachedUiScriptRuntime.mix(h, strokeGradient);
            h = CachedUiScriptRuntime.mix(h, strokeStartColor);
            h = CachedUiScriptRuntime.mix(h, strokeEndColor);
            h = CachedUiScriptRuntime.mix(h, shadowControlled);
            h = CachedUiScriptRuntime.mix(h, digitCount(Math.max(0, activeCount)));
            h = CachedUiScriptRuntime.mix(h, rows.size());
            for (LinkedHashMap<String, Object> row : rows) {
                String key = string(row.get("key"));
                h = CachedUiScriptRuntime.mix(h, key);
                h = CachedUiScriptRuntime.mix(h, string(row.get("iconKind")));
                h = CachedUiScriptRuntime.mix(h, string(row.get("rightMode")));
                if ("gauge".equals(string(row.get("rightMode")))) {
                    h = CachedUiScriptRuntime.mix(h, string(row.get("meterStyle")));
                    h = CachedUiScriptRuntime.mix(h, Boolean.TRUE.equals(row.get("meterThresholdVisible")));
                }
                h = CachedUiScriptRuntime.mix(h, string(row.get("rightText")).length());
                h = CachedUiScriptRuntime.mix(h, Math.round(logical(floatValue(row.get("rightTextWidth"))) * 100.0f));
                Object partsValue = row.get("nameParts");
                Object[] parts = partsValue instanceof Object[] arr ? arr : EMPTY_OBJECTS;
                h = CachedUiScriptRuntime.mix(h, parts.length);
                for (Object partValue : parts) {
                    if (!(partValue instanceof Map<?, ?> part)) continue;
                    h = CachedUiScriptRuntime.mix(h, string(part.get("text")).length());
                    h = CachedUiScriptRuntime.mix(h, logical(floatValue(part.get("x"))));
                }
            }
            return h;
        }

        LinkedHashMap<String, LinkedHashMap<String, Object>> patches() {
            LinkedHashMap<String, LinkedHashMap<String, Object>> patches = new LinkedHashMap<>();
            emitPatches(new MapSink(patches), new RowKeyTable());
            return patches;
        }

        private void emitPatches(PatchSink sink, RowKeyTable keyTable) {
            sink.put("header:count-value", "text", String.valueOf(Math.max(0, activeCount)));
            if (variant.headerIconAsset.isEmpty()) {
                sink.put("header:icon", "color", hex(headerIconColor));
                sink.put("header:icon", "gradientStartColor", hex(headerIconGradientStart));
                sink.put("header:icon", "gradientEndColor", hex(headerIconGradientEnd));
            } else {
                sink.put("header:icon", "tint", hex(headerIconColor));
            }
            for (LinkedHashMap<String, Object> row : rows) {
                RowKeys keys = keyTable.keys(string(row.get("key")));
                String iconKind = string(row.get("iconKind"));
                String icon = string(row.get("icon"));
                String iconTint = string(row.get("iconTint"));
                if ("item".equals(iconKind)) {
                    sink.put(keys.item, "item", icon);
                    sink.putFloat(keys.item, "alpha", floatValue(row.getOrDefault("alpha", 1.0f)));
                } else if ("head".equals(iconKind) && !icon.isEmpty()) {
                    sink.put(keys.head, "asset", icon);
                    sink.put(keys.head, "tint", iconTint);
                } else if ("texture".equals(iconKind) && !icon.isEmpty()) {
                    sink.put(keys.texture, "asset", icon);
                    sink.put(keys.texture, "tint", iconTint);
                } else if ("svg".equals(iconKind) && !icon.isEmpty()) {
                    sink.put(keys.svg, "asset", icon);
                    sink.put(keys.svg, "tint", iconTint);
                }
                sink.put(keys.divider, "fill", string(row.get("dividerColor")));
                String rightMode = string(row.get("rightMode"));
                if ("gauge".equals(rightMode)) {
                    sink.put(keys.meterFill, "fill", string(row.get("meterColor")));
                    if (Boolean.TRUE.equals(row.get("meterThresholdVisible"))) {
                        sink.put(keys.meterThreshold, "fill", string(row.get("rightColor")));
                    }
                    float value = floatValue(row.get("meterFill"));
                    String meterColor = string(row.get("meterColor"));
                    String meterTrack = string(row.get("meterTrack"));
                    for (int segment = 0; segment < 10; segment++) {
                        sink.put(keys.meterSegments[segment], "fill",
                                value * 10f >= segment + 1f ? meterColor : meterTrack);
                    }
                }
                if ("time-pill".equals(rightMode)) {
                    sink.put(keys.timePill, "startColor", string(row.get("timeFillStart")));
                    sink.put(keys.timePill, "endColor", string(row.get("timeFillEnd")));
                    sink.put(keys.timePill, "stroke", string(row.get("timeStrokeStart")));
                    sink.put(keys.timePill, "strokeStartColor", string(row.get("timeStrokeStart")));
                    sink.put(keys.timePill, "strokeEndColor", string(row.get("timeStrokeEnd")));
                    sink.put(keys.timeArcBase, "stroke", string(row.get("timeArcBase")));
                    sink.putFloat(keys.timeArc, "startAngle", floatValue(row.get("timeArcStart")));
                    sink.putFloat(keys.timeArc, "endAngle", floatValue(row.get("timeArcEnd")));
                    sink.put(keys.timeArc, "stroke", string(row.get("timeArcStartColor")));
                    sink.put(keys.timeArc, "startColor", string(row.get("timeArcStartColor")));
                    sink.put(keys.timeArc, "endColor", string(row.get("timeArcEndColor")));
                    sink.put(keys.timeText, "text", string(row.get("rightText")));
                    sink.put(keys.timeText, "color", string(row.get("rightColor")));
                } else {
                    sink.put(keys.right, "text", string(row.get("rightText")));
                    sink.put(keys.right, "color", string(row.get("rightColor")));
                }
                Object partsValue = row.get("nameParts");
                Object[] parts = partsValue instanceof Object[] arr ? arr : EMPTY_OBJECTS;
                for (int i = 0; i < parts.length; i++) {
                    if (!(parts[i] instanceof Map<?, ?> part)) continue;
                    String partKey = keys.nameKey(i);
                    sink.put(partKey, "text", string(part.get("text")));
                    sink.put(partKey, "color", string(part.get("color")));
                }
            }
        }

        float templateWidth() {
            return variant.minWidth;
        }

        float templateHeight() {
            return 18.5f + 6.5f + rows.size() * 11.0f + 8.0f;
        }

        void patchAnimatedBounds(UiNode root) {
            if (root == null) return;
            patchAnimatedBounds(root, BoundsCache.forRoot(root, variant.id));
        }

        void patchAnimatedBounds(UiNode root, BoundsCache cache) {
            if (root == null) return;
            BoundsCache nodes = cache != null && cache.root == root ? cache : BoundsCache.forRoot(root, variant.id);
            float w = logical(width);
            float h = logical(height);
            float widthDelta = w - root.bounds().width();
            float cursor = 18.5f + 6.5f;
            for (LinkedHashMap<String, Object> row : rows) {
                float progress = Math.max(0, Math.min(1,
                        floatValue(row.getOrDefault("layoutProgress", row.getOrDefault("alpha", 1.0f)))));
                float clipHeight = 11.0f * progress;
                String rowKey = string(row.get("key"));
                UiNode clip = nodes.row(rowKey).clip;
                if (clip != null) {
                    clip.patchFloatProp("runtimeOpacity",
                            Math.max(0f, Math.min(1f, floatValue(row.getOrDefault("alpha", 1f)))));
                    UiBounds before = clip.bounds();
                    float clipY = cursor + variant.rowCenterOffset - clipHeight * 0.5f;
                    float dy = clipY + clipHeight * 0.5f - before.y() - before.height() * 0.5f;
                    setBounds(clip, 0, clipY, w, clipHeight);
                    if (dy != 0f || widthDelta != 0f) {
                        for (UiNode child : clip.children()) translateRow(child, dy, widthDelta);
                    }
                }
                cursor += clipHeight;
            }
            patchStaticBounds(nodes, w, h, widthDelta);
            for (LinkedHashMap<String, Object> row : rows) {
                if (!"gauge".equals(string(row.get("rightMode")))) continue;
                String rowKey = string(row.get("key"));
                nodes.resolveMeter(rowKey);
                RowNodes meter = nodes.row(rowKey);
                UiNode track = meter.meterTrack;
                UiNode fill = meter.meterFill;
                float level = Math.max(0f, Math.min(1f, floatValue(row.get("meterFill"))));
                if (track != null && fill != null) {
                    UiBounds t = track.bounds();
                    setBounds(fill, t.x(), t.y(), Math.max(0.01f, t.width() * level), t.height());
                }
                if (track != null && "Segments".equals(string(row.get("meterStyle")))) {
                    UiBounds t = track.bounds();
                    for (int segment = 0; segment < 10; segment++) {
                        UiNode part = meter.meterSegments[segment];
                        if (part == null) continue;
                        float gap = .65f;
                        float segmentW = Math.max(.4f, (t.width() - 9f * gap) / 10f);
                        setBounds(part, t.x() + segment * (segmentW + gap), t.y(), segmentW, t.height());
                    }
                }
                UiNode target = meter.meterThreshold;
                if (track != null && target != null) {
                    UiBounds t = track.bounds();
                    UiBounds b = target.bounds();
                    float threshold = Math.max(0f, Math.min(1f, floatValue(row.get("meterThreshold"))));
                    float offset = Math.max(b.width() * .5f,
                            Math.min(t.width() - b.width() * .5f, t.width() * threshold));
                    setBounds(target, t.x() + offset - b.width() * .5f, b.y(), b.width(), b.height());
                }
            }
        }

        private void patchStaticBounds(BoundsCache cache, float w, float h, float widthDelta) {
            float bodyHeight = Math.max(0, h - 18.5f);
            if (cache.header != null) setBounds(cache.header, 0, 0, w, 15.5f);
            if (cache.blurHeader != null) setBounds(cache.blurHeader, 0, 0, w, 15.5f);
            if (cache.headerTopGlint != null) {
                setBounds(cache.headerTopGlint, 1, 1, Math.max(0, w - 2), 15.5f * 0.42f);
            }
            if (cache.headerCountLabel != null) {
                UiBounds b = cache.headerCountLabel.bounds();
                setBounds(cache.headerCountLabel, b.x() + widthDelta, b.y(), b.width(), b.height());
            }
            if (cache.headerCountValue != null) {
                UiBounds b = cache.headerCountValue.bounds();
                setBounds(cache.headerCountValue, b.x() + widthDelta, b.y(), b.width(), b.height());
            }
            if (cache.headerTitle != null) {
                UiNode node = cache.headerTitle;
                UiBounds b = node.bounds();
                float titleWidth = b.width() + widthDelta;
                UiNode countLabel = cache.headerCountLabel;
                if (countLabel != null && countLabel.parent() == node.parent()) {
                    titleWidth = countLabel.bounds().x() - b.x() - 4;
                } else if (node.parent() != null) {
                    for (UiNode sibling : node.parent().children()) {
                        if (sibling.key().equals("header:count-label")) {
                            titleWidth = sibling.bounds().x() - b.x() - 4;
                            break;
                        }
                    }
                }
                setBounds(node, b.x(), b.y(), Math.max(0, titleWidth), b.height());
            }
            if (cache.headerSeparator != null) {
                setBounds(cache.headerSeparator, 6, 16.9f, Math.max(1, w - 12), 1);
                // Mutate the retained prop in-place: replacing UiProps here
                // invalidates prebound dynamic slots without a tree revision.
                cache.headerSeparator.patchFloatProp("x2", Math.max(1, w - 12));
            }
            if (cache.plate != null) setBounds(cache.plate, 0, 0, w, h);
            if (cache.blurPlate != null) setBounds(cache.blurPlate, 0, 0, w, h);
            if (cache.body != null) setBounds(cache.body, 0, 18.5f, w, bodyHeight);
            if (cache.blurBody != null) setBounds(cache.blurBody, 0, 18.5f, w, bodyHeight);
            if (cache.rowsClip != null) setBounds(cache.rowsClip, 0, 18.5f, w, bodyHeight);
            if (cache.bodyTopGlint != null) {
                setBounds(cache.bodyTopGlint, 1, 19.5f, Math.max(0, w - 2),
                        bodyHeight > 0 ? Math.max(1, bodyHeight * 0.18f) : 0);
            }
            if (cache.plateTopGlint != null) {
                setBounds(cache.plateTopGlint, 1, 1, Math.max(0, w - 2),
                        Math.max(1, Math.min(h * 0.34f, 15.5f * 0.52f)));
            }
            if (cache.panel != null) setBounds(cache.panel, 0, 0, w, h);
        }

        private static void translateRow(UiNode node, float dy, float widthDelta) {
            UiBounds b = node.bounds();
            String key = node.key();
            boolean rightAligned = key.endsWith(":right") || key.contains(":time-")
                    || key.contains(":meter:");
            setBounds(node, b.x() + (rightAligned ? widthDelta : 0), b.y() + dy,
                    b.width(), b.height());
            for (UiNode child : node.children()) translateRow(child, dy, widthDelta);
        }

        private static void setBounds(UiNode node, float x, float y, float width, float height) {
            UiBounds b = node.bounds();
            if (Float.floatToIntBits(b.x()) == Float.floatToIntBits(x)
                    && Float.floatToIntBits(b.y()) == Float.floatToIntBits(y)
                    && Float.floatToIntBits(b.width()) == Float.floatToIntBits(width)
                    && Float.floatToIntBits(b.height()) == Float.floatToIntBits(height)) {
                return;
            }
            node.setBounds(new UiBounds(x, y, width, height));
        }

        private long mixVariant(long h) {
            h = CachedUiScriptRuntime.mix(h, variant.title);
            h = CachedUiScriptRuntime.mix(h, variant.headerIcon);
            h = CachedUiScriptRuntime.mix(h, variant.minWidth);
            h = CachedUiScriptRuntime.mix(h, variant.countLabelOffset);
            h = CachedUiScriptRuntime.mix(h, variant.countValueOffset);
            h = CachedUiScriptRuntime.mix(h, variant.rowIconSize);
            h = CachedUiScriptRuntime.mix(h, variant.rowDividerH);
            h = CachedUiScriptRuntime.mix(h, variant.rowRightPad);
            h = CachedUiScriptRuntime.mix(h, variant.rowCenterOffset);
            h = CachedUiScriptRuntime.mix(h, variant.headerIconFont);
            h = CachedUiScriptRuntime.mix(h, variant.headerIconScale);
            h = CachedUiScriptRuntime.mix(h, variant.headerIconAsset);
            return h;
        }

        private long mixPalette(long h) {
            h = CachedUiScriptRuntime.mix(h, palette.headerLeft);
            h = CachedUiScriptRuntime.mix(h, palette.headerRight);
            h = CachedUiScriptRuntime.mix(h, palette.bodyLeft);
            h = CachedUiScriptRuntime.mix(h, palette.bodyRight);
            h = CachedUiScriptRuntime.mix(h, palette.outline);
            h = CachedUiScriptRuntime.mix(h, palette.text);
            h = CachedUiScriptRuntime.mix(h, palette.muted);
            h = CachedUiScriptRuntime.mix(h, palette.counter);
            h = CachedUiScriptRuntime.mix(h, palette.titleText);
            h = CachedUiScriptRuntime.mix(h, palette.divider);
            h = CachedUiScriptRuntime.mix(h, palette.blurTint);
            return h;
        }
    }

    private interface PatchSink {
        void put(String key, String prop, Object value);
        void putFloat(String key, String prop, float value);
    }

    private static final class MapSink implements PatchSink {
        private final LinkedHashMap<String, LinkedHashMap<String, Object>> patches;

        MapSink(LinkedHashMap<String, LinkedHashMap<String, Object>> patches) {
            this.patches = patches;
        }

        @Override
        public void put(String key, String prop, Object value) {
            putPatch(patches, key, prop, value);
        }

        @Override
        public void putFloat(String key, String prop, float value) {
            putPatch(patches, key, prop, value);
        }
    }

    static final class PatchCache implements CachedUiScriptRuntime.RuntimePatchFactory, PatchSink {
        private final LinkedHashMap<String, PatchEntry> entries = new LinkedHashMap<>();
        private final RowKeyTable keyTable = new RowKeyTable();
        private Panel panel;
        private int frame;
        private int touched;
        private boolean hasHeaderIconVariant;
        private boolean lastHeaderIconAssetEmpty;

        void bind(Panel panel) {
            this.panel = panel;
        }

        @Override
        public Map<String, ? extends Map<String, ?>> create() {
            return fill(panel);
        }

        Map<String, ? extends Map<String, ?>> fill(Panel panel) {
            if (panel == null) return Map.of();
            frame++;
            touched = 0;
            boolean assetEmpty = panel.variant.headerIconAsset.isEmpty();
            if (!hasHeaderIconVariant || assetEmpty != lastHeaderIconAssetEmpty) {
                entries.remove("header:icon");
                hasHeaderIconVariant = true;
                lastHeaderIconAssetEmpty = assetEmpty;
            }
            panel.emitPatches(this, keyTable);
            if (touched < entries.size()) {
                Iterator<Map.Entry<String, PatchEntry>> iterator = entries.entrySet().iterator();
                while (iterator.hasNext()) {
                    if (iterator.next().getValue().lastFrame != frame) iterator.remove();
                }
            }
            return entries;
        }

        @Override
        public void put(String key, String prop, Object value) {
            PatchEntry entry = entry(key);
            Object previous = entry.get(prop);
            if (previous == null ? value == null : previous.equals(value)) return;
            entry.put(prop, value);
        }

        @Override
        public void putFloat(String key, String prop, float value) {
            PatchEntry entry = entry(key);
            Object previous = entry.get(prop);
            if (previous instanceof Float f && Float.floatToIntBits(f) == Float.floatToIntBits(value)) return;
            entry.put(prop, value);
        }

        private PatchEntry entry(String key) {
            PatchEntry entry = entries.get(key);
            if (entry == null) {
                entry = new PatchEntry();
                entries.put(key, entry);
            }
            if (entry.lastFrame != frame) {
                entry.lastFrame = frame;
                touched++;
            }
            return entry;
        }

        private static final class PatchEntry extends LinkedHashMap<String, Object> {
            int lastFrame;
        }
    }

    private static final class RowKeys {
        final String item;
        final String head;
        final String texture;
        final String svg;
        final String divider;
        final String meterFill;
        final String meterThreshold;
        final String[] meterSegments = new String[10];
        final String timePill;
        final String timeArcBase;
        final String timeArc;
        final String timeText;
        final String right;
        private final String prefix;
        private final ArrayList<String> nameKeys = new ArrayList<>(4);

        RowKeys(String rowKey) {
            prefix = "row:" + rowKey;
            item = prefix + ":item";
            head = prefix + ":head";
            texture = prefix + ":texture";
            svg = prefix + ":svg";
            divider = prefix + ":divider";
            meterFill = prefix + ":meter:fill";
            meterThreshold = prefix + ":meter:threshold";
            for (int i = 0; i < meterSegments.length; i++) {
                meterSegments[i] = prefix + ":meter:segment:" + i;
            }
            timePill = prefix + ":time-pill";
            timeArcBase = prefix + ":time-arc-base";
            timeArc = prefix + ":time-arc";
            timeText = prefix + ":time-text";
            right = prefix + ":right";
        }

        String nameKey(int index) {
            while (nameKeys.size() <= index) nameKeys.add(prefix + ":name:" + nameKeys.size());
            return nameKeys.get(index);
        }
    }

    private static final class RowKeyTable {
        private static final int MAX_ROWS = 1024;
        private final HashMap<String, RowKeys> rows = new HashMap<>();

        RowKeys keys(String rowKey) {
            RowKeys keys = rows.get(rowKey);
            if (keys == null) {
                if (rows.size() >= MAX_ROWS) rows.clear();
                keys = new RowKeys(rowKey);
                rows.put(rowKey, keys);
            }
            return keys;
        }
    }

    static final class BoundsCache {
        final UiRuntime runtime;
        final long revision;
        final String variantId;
        final UiNode root;
        private final HashMap<String, RowNodes> rowsByKey = new HashMap<>();
        private UiNode header;
        private UiNode blurHeader;
        private UiNode headerTopGlint;
        private UiNode headerCountLabel;
        private UiNode headerCountValue;
        private UiNode headerTitle;
        private UiNode headerSeparator;
        private UiNode plate;
        private UiNode blurPlate;
        private UiNode body;
        private UiNode blurBody;
        private UiNode rowsClip;
        private UiNode bodyTopGlint;
        private UiNode plateTopGlint;
        private UiNode panel;

        BoundsCache(UiRuntime runtime, String variantId) {
            this(runtime, runtime.treeRevision(), variantId, runtime.root());
        }

        private BoundsCache(UiRuntime runtime, long revision, String variantId, UiNode root) {
            this.runtime = runtime;
            this.revision = revision;
            this.variantId = variantId;
            this.root = root;
            index(root, variantId != null ? "panel:" + variantId : "panel:null");
        }

        static BoundsCache forRoot(UiNode root, String variantId) {
            return new BoundsCache(null, Long.MIN_VALUE, variantId, root);
        }

        private void index(UiNode node, String panelKey) {
            if (node == null) return;
            String key = node.key();
            switch (key) {
                case "header" -> header = first(header, node);
                case "blur:header" -> blurHeader = first(blurHeader, node);
                case "header:top-glint" -> headerTopGlint = first(headerTopGlint, node);
                case "header:count-label" -> headerCountLabel = first(headerCountLabel, node);
                case "header:count-value" -> headerCountValue = first(headerCountValue, node);
                case "header:title" -> headerTitle = first(headerTitle, node);
                case "header:separator" -> headerSeparator = first(headerSeparator, node);
                case "plate" -> plate = first(plate, node);
                case "blur:plate" -> blurPlate = first(blurPlate, node);
                case "body" -> body = first(body, node);
                case "blur:body" -> blurBody = first(blurBody, node);
                case "rows:clip" -> rowsClip = first(rowsClip, node);
                case "body:top-glint" -> bodyTopGlint = first(bodyTopGlint, node);
                case "plate:top-glint" -> plateTopGlint = first(plateTopGlint, node);
                default -> {
                    if (key.equals(panelKey)) panel = first(panel, node);
                }
            }
            for (UiNode child : node.children()) index(child, panelKey);
        }

        private static UiNode first(UiNode current, UiNode candidate) {
            return current != null ? current : candidate;
        }

        RowNodes row(String rowKey) {
            RowNodes nodes = rowsByKey.get(rowKey);
            if (nodes != null) return nodes;
            nodes = new RowNodes(findNode(root, "row:" + rowKey + ":clip"));
            rowsByKey.put(rowKey, nodes);
            return nodes;
        }

        void resolveMeter(String rowKey) {
            RowNodes nodes = row(rowKey);
            if (nodes.meterResolved) return;
            nodes.meterResolved = true;
            String prefix = "row:" + rowKey + ":meter:";
            nodes.meterTrack = findNode(root, prefix + "track");
            nodes.meterFill = findNode(root, prefix + "fill");
            nodes.meterThreshold = findNode(root, prefix + "threshold");
            for (int segment = 0; segment < 10; segment++) {
                nodes.meterSegments[segment] = findNode(root, prefix + "segment:" + segment);
            }
        }

        private static UiNode findNode(UiNode node, String key) {
            if (node == null) return null;
            if (node.key().equals(key)) return node;
            for (UiNode child : node.children()) {
                UiNode match = findNode(child, key);
                if (match != null) return match;
            }
            return null;
        }
    }

    private static final class RowNodes {
        final UiNode clip;
        final UiNode[] meterSegments = new UiNode[10];
        UiNode meterTrack;
        UiNode meterFill;
        UiNode meterThreshold;
        boolean meterResolved;

        RowNodes(UiNode clip) {
            this.clip = clip;
        }
    }
}
