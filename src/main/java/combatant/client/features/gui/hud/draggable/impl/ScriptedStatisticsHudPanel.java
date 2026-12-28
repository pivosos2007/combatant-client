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
import combatant.client.render.engine.renderer.ui.runtime.core.UiDynamicPatchBuffer;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.render.UiProjectionMode;
import combatant.client.render.engine.renderer.ui.runtime.render.UiRenderContext;
import combatant.client.render.engine.renderer.ui.runtime.script.CachedUiScriptRuntime;
import combatant.client.render.engine.renderer.ui.runtime.script.UiScriptColor;
import combatant.client.render.engine.renderer.ui.runtime.script.UiScriptModule;
import combatant.client.render.engine.renderer.ui.runtime.script.UiScriptModuleHandle;
import combatant.client.render.engine.text.TextRenderer;
import combatant.client.util.resources.asset.UiScriptAsset;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

@UiScriptAsset("combatant:modules/hud/draggable/statistics_panel")
final class ScriptedStatisticsHudPanel {
    private final UiScriptModuleHandle moduleHandle = HudScriptLayouts.handle(ScriptedStatisticsHudPanel.class);
    private final CachedUiScriptRuntime runtime = new CachedUiScriptRuntime(HudScriptLayouts.runtimeReporter());
    private final PatchCache patchCache = new PatchCache();
    private BoundsCache boundsCache;

    static BoundsCache boundsCacheFor(BoundsCache current, UiRuntime runtime) {
        if (current != null && current.runtime == runtime && current.revision == runtime.treeRevision()) {
            return current;
        }
        return new BoundsCache(runtime);
    }

    private static String hex(int argb) {
        return UiScriptColor.hex(argb);
    }

    private static float floatValue(Object value) {
        return value instanceof Number number ? number.floatValue() : 0.0f;
    }

    private static String string(Object value) {
        return value instanceof String text ? text : "";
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
        patchCache.bind(panel);
        UiRuntime baked = runtime.bakeDynamic(
                moduleHandle,
                module,
                "statistics",
                panel.treeSignature(),
                panel.width,
                panel.height,
                fallback,
                0.0f,
                0.0f,
                panel.width,
                panel.height,
                panel::toProps,
                patchCache
        );
        if (baked == null) return false;
        BoundsCache bounds = boundsCacheFor(boundsCache, baked);
        boundsCache = bounds;
        baked.render(new UiRenderContext(renderer, fallback, ctx, tickDelta, UiProjectionMode.CURRENT)
                .at(panel.x, panel.y, panel.renderScale), () -> panel.patchAnimatedBounds(baked.root(), bounds));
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

    record Panel(float x,
                 float y,
                 float width,
                 float height,
                 float mainHeight,
                 float graphHeight,
                 float graphGap,
                 float renderScale,
                 float fontSize,
                 float headerTextHeight,
                 float rowTextHeight,
                 String playTime,
                 String averageSpeed,
                 float arcEndAngle,
                 float arcHashTime,
                 boolean showPlayTime,
                 boolean showGraph,
                 boolean separateGraph,
                 boolean blur,
                 float blurAlpha,
                 String layout,
                 boolean strokeEnabled,
                 float strokeAlpha,
                 boolean strokeGradient,
                 int strokeStartColor,
                 int strokeEndColor,
                 int accentStartColor,
                 int accentEndColor,
                 int headerIconColor,
                 boolean headerIconGradient,
                 int headerIconGradientStart,
                 int headerIconGradientEnd,
                 float headerIconGradientAngle,
                 boolean shadowControlled,
                 ScriptedListHudPanel.Palette palette,
                 List<LinkedHashMap<String, Object>> rows,
                 float graphDomainMax,
                 List<Float> graphValues, String materialMode) {

        Panel {
            playTime = playTime != null ? playTime : "00:00";
            averageSpeed = averageSpeed != null ? averageSpeed : "0.00 BPS";
            layout = layout != null ? layout : HudPanelLayoutModes.SPLIT_HEADER;
            strokeAlpha = Math.max(0.0f, Math.min(1.0f, strokeAlpha));
            rows = rows != null ? rows : List.of();
            graphDomainMax = Float.isFinite(graphDomainMax) && graphDomainMax > 0.0f ? graphDomainMax : 1.0f;
            graphValues = graphValues != null ? graphValues : List.of();
            materialMode = materialMode != null ? materialMode : "";
        }

        LinkedHashMap<String, Object> toProps() {
            LinkedHashMap<String, Object> out = new LinkedHashMap<>();
            out.put("id", "statistics");
            out.put("title", "Statistics");
            out.put("headerIconAsset", "chart-spline");
            out.put("width", width);
            out.put("height", height);
            out.put("mainHeight", mainHeight);
            out.put("graphHeight", graphHeight);
            out.put("graphGap", graphGap);
            out.put("fontSize", fontSize);
            out.put("headerTextHeight", headerTextHeight);
            out.put("rowTextHeight", rowTextHeight);
            out.put("playTime", playTime);
            out.put("averageSpeed", averageSpeed);
            out.put("arcEndAngle", arcEndAngle);
            out.put("arcHashTime", arcHashTime);
            out.put("showPlayTime", showPlayTime);
            out.put("showGraph", showGraph);
            out.put("separateGraph", separateGraph);
            out.put("materialMode", materialMode);
            out.put("blur", blur);
            out.put("blurAlpha", blurAlpha);
            out.put("layout", layout);
            out.put("strokeEnabled", strokeEnabled);
            out.put("strokeAlpha", strokeAlpha);
            out.put("strokeGradient", strokeGradient);
            out.put("strokeStartColor", hex(strokeStartColor));
            out.put("strokeEndColor", hex(strokeEndColor));
            out.put("accentStartColor", hex(accentStartColor));
            out.put("accentEndColor", hex(accentEndColor));
            out.put("headerIconColor", hex(headerIconColor));
            out.put("headerIconGradient", headerIconGradient);
            out.put("headerIconGradientStart", hex(headerIconGradientStart));
            out.put("headerIconGradientEnd", hex(headerIconGradientEnd));
            out.put("headerIconGradientAngle", headerIconGradientAngle);
            out.put("shadowControlled", shadowControlled);
            out.put("palette", palette.toProps());
            out.put("rows", rows.toArray());
            out.put("graphDomainMax", graphDomainMax);
            out.put("graphValues", graphValues.toArray());

            LinkedHashMap<String, Object> variant = new LinkedHashMap<>();
            variant.put("headerDividerX", 18.0f);
            variant.put("titleIconX", 5.0f);
            variant.put("titleTextX", 22.0f);
            out.put("variant", variant);
            return out;
        }

        long treeSignature() {
            long h = 0xcbf29ce484222325L;
            h = CachedUiScriptRuntime.mix(h, materialMode);
            h = CachedUiScriptRuntime.mix(h, width);
            h = CachedUiScriptRuntime.mix(h, height);
            h = CachedUiScriptRuntime.mix(h, mainHeight);
            h = CachedUiScriptRuntime.mix(h, graphHeight);
            h = CachedUiScriptRuntime.mix(h, graphGap);
            h = CachedUiScriptRuntime.mix(h, fontSize);
            h = CachedUiScriptRuntime.mix(h, headerTextHeight);
            h = CachedUiScriptRuntime.mix(h, rowTextHeight);
            h = CachedUiScriptRuntime.mix(h, showPlayTime);
            h = CachedUiScriptRuntime.mix(h, showGraph);
            h = CachedUiScriptRuntime.mix(h, separateGraph);
            h = CachedUiScriptRuntime.mix(h, blur);
            h = CachedUiScriptRuntime.mix(h, blurAlpha);
            h = CachedUiScriptRuntime.mix(h, layout);
            h = CachedUiScriptRuntime.mix(h, strokeEnabled);
            h = CachedUiScriptRuntime.mix(h, strokeAlpha);
            h = CachedUiScriptRuntime.mix(h, strokeGradient);
            h = CachedUiScriptRuntime.mix(h, strokeStartColor);
            h = CachedUiScriptRuntime.mix(h, strokeEndColor);
            h = CachedUiScriptRuntime.mix(h, accentStartColor);
            h = CachedUiScriptRuntime.mix(h, accentEndColor);
            h = CachedUiScriptRuntime.mix(h, headerIconGradient);
            h = CachedUiScriptRuntime.mix(h, headerIconGradientAngle);
            h = CachedUiScriptRuntime.mix(h, shadowControlled);
            h = CachedUiScriptRuntime.mix(h, graphDomainMax);
            h = CachedUiScriptRuntime.mix(h, rows.size());
            for (Map<String, Object> row : rows) {
                h = CachedUiScriptRuntime.mix(h, string(row.get("key")));
                h = CachedUiScriptRuntime.mix(h, string(row.get("label")));
            }
            h = mixPalette(h);
            return h;
        }

        void patchAnimatedBounds(UiNode root, BoundsCache cache) {
            if (root == null) return;
            BoundsCache nodes = cache != null && cache.root == root ? cache : BoundsCache.forRoot(root);
            float rowLeft = 7.0f;
            float contentRight = showPlayTime ? width - 62.0f : width - 6.0f;
            float rowWidth = Math.max(0.0f, contentRight - rowLeft);
            float fullRowHeight = rowTextHeight + 4.0f;
            float cursorY = 23.0f;
            for (Map<String, Object> row : rows) {
                String key = string(row.get("key"));
                Object animRaw = row.get("animation");
                float progress = Math.max(0.0f, Math.min(1.0f, animRaw instanceof Number ? floatValue(animRaw) : 1.0f));
                UiNode rowNode = nodes.row(key);
                if (rowNode != null) {
                    rowNode.patchFloatProp("runtimeOpacity", progress);
                    float slideX = (1.0f - progress) * 5.0f;
                    float clipHeight = fullRowHeight * progress;
                    UiBounds before = rowNode.bounds();
                    float nextX = rowLeft + slideX;
                    float nextW = Math.max(0.0f, rowWidth - slideX);
                    if (Float.floatToIntBits(before.x()) != Float.floatToIntBits(nextX)
                            || Float.floatToIntBits(before.y()) != Float.floatToIntBits(cursorY)
                            || Float.floatToIntBits(before.width()) != Float.floatToIntBits(nextW)
                            || Float.floatToIntBits(before.height()) != Float.floatToIntBits(clipHeight)) {
                        float dy = cursorY - before.y();
                        float dx = nextX - before.x();
                        rowNode.setBounds(new UiBounds(nextX, cursorY, nextW, clipHeight));
                        if (dx != 0.0f || dy != 0.0f) {
                            translateChildren(rowNode, dx, dy);
                        }
                    }
                }
                cursorY += 12.0f * progress;
            }
        }

        private static void translateChildren(UiNode node, float dx, float dy) {
            for (UiNode child : node.children()) {
                UiBounds b = child.bounds();
                child.setBounds(new UiBounds(b.x() + dx, b.y() + dy, b.width(), b.height()));
                if (!child.children().isEmpty()) translateChildren(child, dx, dy);
            }
        }

        /** Direct typed instructions; never allocate per-frame patch maps. */
        void writeDynamicPatches(UiDynamicPatchBuffer patches) {
            writeDynamicPatches(patches, new PatchCache());
        }

        void writeDynamicPatches(UiDynamicPatchBuffer patches, PatchCache cache) {
            if (patches == null) return;
            for (Map<String, Object> row : rows) {
                String key = string(row.get("key"));
                patches.put(cache.statValueKey(key), "text", string(row.get("value")));
            }
            if (showPlayTime) {
                patches.put("playtime:value", "text", playTime);
                patches.putFloat("playtime:arc", "endAngle", arcEndAngle);
                patches.putFloat("playtime:arc", "hashTime", arcHashTime);
            }
            patches.put("header:icon", "tint", cache.iconColorHex(headerIconColor));
            patches.put("header:icon", "gradientStartColor", cache.gradientStartHex(headerIconGradientStart));
            patches.put("header:icon", "gradientEndColor", cache.gradientEndHex(headerIconGradientEnd));
            if (showGraph) {
                patches.put("graph:average", "text", cache.averageText(averageSpeed));
                patches.put("graph:series", "values", graphValues);
            }
        }

        private long mixPalette(long h) {
            h = CachedUiScriptRuntime.mix(h, palette.headerLeft());
            h = CachedUiScriptRuntime.mix(h, palette.headerRight());
            h = CachedUiScriptRuntime.mix(h, palette.bodyLeft());
            h = CachedUiScriptRuntime.mix(h, palette.bodyRight());
            h = CachedUiScriptRuntime.mix(h, palette.outline());
            h = CachedUiScriptRuntime.mix(h, palette.text());
            h = CachedUiScriptRuntime.mix(h, palette.muted());
            h = CachedUiScriptRuntime.mix(h, palette.counter());
            h = CachedUiScriptRuntime.mix(h, palette.titleText());
            h = CachedUiScriptRuntime.mix(h, palette.divider());
            h = CachedUiScriptRuntime.mix(h, palette.blurTint());
            return h;
        }
    }

    static final class PatchCache implements CachedUiScriptRuntime.DynamicPatchFactory {
        private static final int MAX_CACHED_ROW_KEYS = 1024;
        private final HashMap<String, String> statValueKeys = new HashMap<>();
        private Panel panel;
        private String lastAverageSpeed;
        private String lastAverageText;
        private boolean hasIconColor;
        private int lastIconColor;
        private String iconColorHex;
        private boolean hasGradientStart;
        private int lastGradientStart;
        private String gradientStartHex;
        private boolean hasGradientEnd;
        private int lastGradientEnd;
        private String gradientEndHex;

        void bind(Panel panel) {
            this.panel = panel;
        }

        @Override
        public void write(UiDynamicPatchBuffer patches) {
            Panel current = panel;
            if (current != null) current.writeDynamicPatches(patches, this);
        }

        String statValueKey(String rowKey) {
            String key = statValueKeys.get(rowKey);
            if (key != null) return key;
            if (statValueKeys.size() >= MAX_CACHED_ROW_KEYS) statValueKeys.clear();
            key = "stat:" + rowKey + ":value";
            statValueKeys.put(rowKey, key);
            return key;
        }

        String averageText(String averageSpeed) {
            if (lastAverageText == null || !averageSpeed.equals(lastAverageSpeed)) {
                lastAverageSpeed = averageSpeed;
                lastAverageText = "Average: " + averageSpeed;
            }
            return lastAverageText;
        }

        String iconColorHex(int argb) {
            if (!hasIconColor || lastIconColor != argb) {
                hasIconColor = true;
                lastIconColor = argb;
                iconColorHex = hex(argb);
            }
            return iconColorHex;
        }

        String gradientStartHex(int argb) {
            if (!hasGradientStart || lastGradientStart != argb) {
                hasGradientStart = true;
                lastGradientStart = argb;
                gradientStartHex = hex(argb);
            }
            return gradientStartHex;
        }

        String gradientEndHex(int argb) {
            if (!hasGradientEnd || lastGradientEnd != argb) {
                hasGradientEnd = true;
                lastGradientEnd = argb;
                gradientEndHex = hex(argb);
            }
            return gradientEndHex;
        }
    }

    static final class BoundsCache {
        final UiRuntime runtime;
        final long revision;
        final UiNode root;
        private final HashMap<String, UiNode> rowsByKey = new HashMap<>();

        BoundsCache(UiRuntime runtime) {
            this(runtime, runtime.treeRevision(), runtime.root());
        }

        private BoundsCache(UiRuntime runtime, long revision, UiNode root) {
            this.runtime = runtime;
            this.revision = revision;
            this.root = root;
        }

        static BoundsCache forRoot(UiNode root) {
            return new BoundsCache(null, Long.MIN_VALUE, root);
        }

        UiNode row(String rowKey) {
            UiNode cached = rowsByKey.get(rowKey);
            if (cached != null) return cached;
            UiNode found = findNode(root, "stat:" + rowKey);
            if (found != null) rowsByKey.put(rowKey, found);
            return found;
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
}
