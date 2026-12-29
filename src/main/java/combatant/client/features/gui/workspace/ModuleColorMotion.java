/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.workspace;

import combatant.client.render.engine.color.ColorUtils;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.runtime.animation.easing.Easing;

import java.awt.Color;
import java.util.Map;

final class ModuleColorMotion {
    private static final String[] CHANNELS = {"red", "green", "blue", "opacity"};
    private final String key;
    private final Fold picker = new Fold();
    private final Fold channels = new Fold();
    private final Fold presets = new Fold();
    private long revision = -1;
    private float height, channelsHeight, presetsHeight, hueHeight, channelWidth;
    private int rainbowAlpha = -1;
    private boolean alphaAllowed;

    ModuleColorMotion(String key) {
        this.key = key;
    }

    boolean togglePicker(long now) {
        picker.toggle(now);
        return picker.open;
    }

    void toggleChannels(long now) { channels.toggle(now); }
    void togglePresets(long now) { presets.toggle(now); }

    boolean collapse(long now) {
        if (!picker.open) return false;
        picker.toggle(now);
        return true;
    }

    boolean needsRefresh(long now) {
        return picker.finishedClosing(now) || channels.finishedClosing(now) || presets.finishedClosing(now);
    }

    void describe(Map<String, Object> row, long now, boolean rainbow, int argb, boolean alphaAllowed) {
        rainbowAlpha = rainbow ? argb >>> 24 : -1;
        this.alphaAllowed = alphaAllowed;
        picker.finish(now);
        channels.finish(now);
        presets.finish(now);
        if (!picker.visible()) return;
        row.put("expanded", picker.open);
        row.put("progress", picker.open ? 1f : picker.start);
        row.put("rgb", channels.open);
        row.put("rgbClosing", !channels.open && channels.visible());
        row.put("presetsOpen", presets.open);
        row.put("presetsClosing", !presets.open && presets.visible());
        row.put("hexLabelWidth", ModuleHexField.labelWidth());
        row.put("presets", ColorPresetStore.presets().stream().map(value -> String.format("#%08X", value)).toList());
    }

    void patch(UiRuntime runtime, Map<String, Map<String, ?>> patches, String hovered, long now) {
        int argb = rainbowAlpha < 0 ? 0 : rainbowArgb(rainbowAlpha);
        if (rainbowAlpha >= 0) patches.put(key + ":swatch", Map.of("fill", argb));
        if (!picker.visible() || runtime == null || runtime.root() == null) return;
        if (revision != runtime.treeRevision()) {
            UiNode body = find(runtime.root(), key + ":body");
            if (body == null) return;
            revision = runtime.treeRevision();
            height = body.style().height();
            channelsHeight = sectionHeight(body, key + ":channels");
            presetsHeight = sectionHeight(body, key + ":presets-box");
            hueHeight = find(body, key + ":hue").style().height();
            UiNode red = find(body, key + ":red");
            channelWidth = red == null ? 0 : red.style().width();
        }
        if (picker.moving || channels.moving || presets.moving) {
            float hidden = channels.patch(patches, key + ":channels", channelsHeight, now)
                    + presets.patch(patches, key + ":presets-box", presetsHeight, now);
            picker.patch(patches, key + ":reveal", height - hidden, now);
        }
        if (rainbowAlpha >= 0 || (key + ":rnb").equals(hovered)) patchChip(patches, now);
        if (rainbowAlpha < 0) return;
        int opaque = argb | 0xFF000000;
        float hue = Color.RGBtoHSB(argb >> 16 & 255, argb >> 8 & 255, argb & 255, null)[0];
        patches.put(key + ":preview:ink", Map.of("fill", argb));
        patches.put(key + ":white", Map.of("endColor", opaque));
        patches.put(key + ":hue:knob", Map.of("paintTranslateY", hue * (hueHeight - 1)));
        if (alphaAllowed) patches.put(key + ":alpha-rail", Map.of("startColor", opaque, "endColor", argb & 0xFFFFFF));
        if (channelWidth > 0) patchChannels(patches, argb);
    }

    private void patchChannels(Map<String, Map<String, ?>> patches, int argb) {
        for (int i = 0; i < (alphaAllowed ? 4 : 3); i++) {
            String id = key + ":" + CHANNELS[i];
            int shift = i == 3 ? 24 : (2 - i) * 8;
            int mask = 255 << shift;
            patches.put(id + ":rail", Map.of("startColor", argb & ~mask, "endColor", argb | mask));
            if (i == 3) continue;
            int value = argb >>> shift & 255;
            patches.put(id + ":knob", Map.of("paintTranslateX", channelWidth * value / 255));
            patches.put(id + ":value", Map.of("text", Integer.toString(value)));
        }
    }

    private void patchChip(Map<String, Map<String, ?>> patches, long now) {
        float phase = Math.floorMod(now, 3_000_000_000L) / 3_000_000_000f;
        int first = Color.HSBtoRGB(phase, 0.82f, 1) & 0xFFFFFF;
        int middle = Color.HSBtoRGB(phase + 0.5f, 0.82f, 1) & 0xFFFFFF;
        int stroke = rainbowAlpha < 0 ? 0xB0000000 : 0xCD000000;
        int fillAlpha = rainbowAlpha < 0 ? 0x34000000 : 0xCD000000;
        float angle = 25 + phase * 360;
        patches.put(key + ":rnb-face", Map.of(
                "startColor", fillAlpha | first,
                "midColor", fillAlpha | middle,
                "endColor", fillAlpha | first,
                "strokeStartColor", stroke | first, "strokeEndColor", stroke | first,
                "angle", angle, "strokeAngle", angle));
    }

    static int rainbowArgb(int alpha) {
        return ColorUtils.rainbow(18, 0, 1, 1, alpha / 255f).getRGB();
    }

    private static float sectionHeight(UiNode body, String key) {
        UiNode section = find(body, key);
        return section == null ? 0 : section.children().getFirst().style().height();
    }

    private static UiNode find(UiNode node, String key) {
        if (key.equals(node.key())) return node;
        for (UiNode child : node.children()) {
            UiNode result = find(child, key);
            if (result != null) return result;
        }
        return null;
    }

    private static final class Fold {
        boolean open, moving;
        float start;
        long time;

        boolean visible() { return open || moving; }

        void toggle(long now) {
            start = value(now);
            time = now;
            open = !open;
            moving = true;
        }

        boolean finishedClosing(long now) {
            return !open && moving && value(now) == 0;
        }

        void finish(long now) {
            if (finishedClosing(now)) moving = false;
        }

        float value(long now) {
            if (!moving) return open ? 1 : 0;
            float t = Easing.IN_OUT_CUBIC.applyClampedIeee((now - time) / 180_000_000f);
            return open ? start + (1 - start) * t : start * (1 - t);
        }

        float patch(Map<String, Map<String, ?>> patches, String key, float height, long now) {
            if (height <= 0) return 0;
            float progress = value(now);
            patches.put(key, Map.of("intrinsicHeight", height * progress, "runtimeOpacity", progress));
            if (open && progress == 1) moving = false;
            return height * (1 - progress);
        }
    }
}
