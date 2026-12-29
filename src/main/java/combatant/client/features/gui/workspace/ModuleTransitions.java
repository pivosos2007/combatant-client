/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.workspace;

import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

final class ModuleTransitions {
    private static final long CONIC_ROTATION_NANOS = 420_000_000L;
    private final Map<String, Slide> slides = new HashMap<>();
    private final Map<String, Indicator> indicators = new HashMap<>();
    private final Map<String, Long> conicRotations = new HashMap<>();

    private static final long INDICATOR_NANOS = 330_000_000L;
    private static final long OPTION_GRADIENT_NANOS = 220_000_000L;

    private record OptionGradient(String settingKey, String fromId, String toId, long started) { }

    private final Map<String, OptionGradient> optionGradients = new HashMap<>();

    private record Indicator(float startCenter, float startWidth, float endCenter, float endWidth,
                             float height, long started) {
        float progress(long now) {
            return Math.clamp((now - started) / (float) INDICATOR_NANOS, 0f, 1f);
        }

    }

    private static final class Slide {
        private Map<String, Object> last;
        private Map<String, Object> outgoing;
        private long until;
        private int direction = 1;
    }

    void reset() {
        indicators.clear();
        slides.clear();
        conicRotations.clear();
        optionGradients.clear();
    }

    private static boolean selected(UiNode node) {
        if (node == null) return false;
        return node.props().get("stateValues") instanceof Map<?, ?> state && Boolean.TRUE.equals(state.get("selected"));
    }

    void selectGroup(UiNode target) {
        selectGroup(target, System.nanoTime());
    }

    void selectGroup(UiNode target, long now) {
        if (target == null || target.parent() == null || !target.key().startsWith("groups:")) return;
        var strip = target.parent();
        String key = strip.parent().key();
        var box = target.bounds();
        float stripX = strip.bounds().x();
        float endCenter = box.x() - stripX + box.width() * 0.5f;
        float endWidth = box.width();
        if (!selected(target)) conicRotations.put(target.key(), now);
        Indicator moving = indicators.get(key);
        if (moving != null && moving.progress(now) < 1f) {
            long moment = now;
            float left = indicatorLeft(moving, moment);
            float right = indicatorRight(moving, moment);
            float center = (left + right) * 0.5f;
            float width = right - left;
            indicators.put(key, new Indicator(center, width, endCenter, endWidth, box.height(), now));
            return;
        }
        for (UiNode previous : strip.children()) {
            if (previous == target || !(previous.props().get("stateValues") instanceof Map<?, ?> state)
                    || !Boolean.TRUE.equals(state.get("selected"))) continue;
            var previousBox = previous.bounds();
            float startCenter = previousBox.x() - stripX + previousBox.width() * 0.5f;
            indicators.put(key, new Indicator(startCenter, previousBox.width(), endCenter, endWidth,
                    box.height(), now));
            return;
        }
    }

    private static float indicatorLeft(Indicator indicator, long now) {
        float t = indicator.progress(now);
        boolean rightward = indicator.endCenter >= indicator.startCenter;
        float oldLeft = indicator.startCenter - indicator.startWidth * 0.5f;
        float newLeft = indicator.endCenter - indicator.endWidth * 0.5f;
        float oldRight = indicator.startCenter + indicator.startWidth * 0.5f;
        float newRight = indicator.endCenter + indicator.endWidth * 0.5f;
        float trail = trailProgress(t);
        float lead = leadProgress(t);
        return rightward
                ? oldLeft + (newLeft - oldLeft) * trail
                : oldLeft + (newLeft - oldLeft) * lead;
    }

    private static float indicatorRight(Indicator indicator, long now) {
        float t = indicator.progress(now);
        boolean rightward = indicator.endCenter >= indicator.startCenter;
        float oldRight = indicator.startCenter + indicator.startWidth * 0.5f;
        float newRight = indicator.endCenter + indicator.endWidth * 0.5f;
        float trail = trailProgress(t);
        float lead = leadProgress(t);
        return rightward
                ? oldRight + (newRight - oldRight) * lead
                : oldRight + (newRight - oldRight) * trail;
    }

    private static float leadProgress(float t) {
        float x = Math.clamp(Math.min(1f, t / 0.78f), 0f, 1f);
        float inverse = 1f - x;
        return 1f - inverse * inverse * inverse;
    }

    private static float trailProgress(float t) {
        float x = Math.clamp((t - 0.30f) / 0.70f, 0f, 1f);
        return x * x * (3f - 2f * x);
    }

    void selectOption(String settingKey, String fromId, String toId) {
        selectOption(settingKey, fromId, toId, System.nanoTime());
    }

    void selectOption(String settingKey, String fromId, String toId, long now) {
        if (settingKey == null || fromId == null || toId == null || fromId.isEmpty() || toId.isEmpty()
                || fromId.equals(toId)) return;
        optionGradients.put(settingKey, new OptionGradient(settingKey, fromId, toId, now));
    }

    void patchOptions(UiNode root, Map<String, Map<String, ?>> patches, long now) {
        if (optionGradients.isEmpty() || root == null) return;
        var iterator = optionGradients.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            OptionGradient gradient = entry.getValue();
            String fromKey = gradient.settingKey() + ":option:" + gradient.fromId() + ":label";
            String toKey = gradient.settingKey() + ":option:" + gradient.toId() + ":label";
            UiNode from = find(root, fromKey);
            UiNode to = find(root, toKey);
            float t = Math.clamp((now - gradient.started()) / (float) OPTION_GRADIENT_NANOS, 0f, 1f);
            if (from == null || to == null) {
                iterator.remove();
                continue;
            }
            if (t >= 1f) {
                patchOptionLabel(from, patches, false);
                patchOptionLabel(to, patches, true);
                iterator.remove();
                continue;
            }
            float lead = smooth(0f, 0.72f, t);
            float tail = smooth(0.28f, 1f, t);
            patchOptionSweep(from, patches, false, lead, tail);
            patchOptionSweep(to, patches, true, lead, tail);
        }
    }

    private static void patchOptionSweep(UiNode label, Map<String, Map<String, ?>> patches,
                                         boolean selectedTarget, float lead, float tail) {
        String accent = stringProp(label, "optionAccent");
        String muted = stringProp(label, "optionMuted");
        if (accent == null || muted == null) return;
        int accentArgb = parseColor(accent), mutedArgb = parseColor(muted);
        int initial = selectedTarget ? mutedArgb : accentArgb;
        int target = selectedTarget ? accentArgb : mutedArgb;
        String startColor = colorHex(mixArgb(initial, target, lead));
        String endColor = colorHex(mixArgb(initial, target, tail));
        patches.put(label.key(), Map.of(
                "color", endColor,
                "gradientStartColor", startColor,
                "gradientEndColor", endColor,
                "gradientAngle", 0f));
    }

    private static void patchOptionLabel(UiNode label, Map<String, Map<String, ?>> patches,
                                         boolean selectedTarget) {
        String accent = stringProp(label, "optionAccent");
        String muted = stringProp(label, "optionMuted");
        if (accent == null || muted == null) return;
        String color = selectedTarget ? accent : muted;
        patches.put(label.key(), Map.of(
                "color", color,
                "gradientStartColor", color,
                "gradientEndColor", color,
                "gradientAngle", 0f));
    }

    private static float smooth(float edge0, float edge1, float value) {
        float t = Math.clamp((value - edge0) / Math.max(0.0001f, edge1 - edge0), 0f, 1f);
        return t * t * (3f - 2f * t);
    }

    private static String stringProp(UiNode node, String name) {
        Object value = node.props().get(name);
        return value instanceof String string && !string.isEmpty() ? string : null;
    }

    private static int parseColor(String value) {
        try {
            return Integer.parseUnsignedInt(value.startsWith("#") ? value.substring(1) : value, 16);
        } catch (RuntimeException failure) {
            return 0xFFFFFFFF;
        }
    }

    private static String colorHex(int argb) {
        return String.format(Locale.ROOT, "#%08X", argb);
    }

    private static int mixArgb(int from, int to, float amount) {
        float t = Math.clamp(amount, 0f, 1f);
        int a = Math.round(((from >>> 24) & 255) + (((to >>> 24) & 255) - ((from >>> 24) & 255)) * t);
        int r = Math.round(((from >>> 16) & 255) + (((to >>> 16) & 255) - ((from >>> 16) & 255)) * t);
        int g = Math.round(((from >>> 8) & 255) + (((to >>> 8) & 255) - ((from >>> 8) & 255)) * t);
        int b = Math.round((from & 255) + ((to & 255) - (from & 255)) * t);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private static UiNode find(UiNode node, String key) {
        if (node == null) return null;
        if (key.equals(node.key())) return node;
        for (UiNode child : node.children()) {
            UiNode found = find(child, key);
            if (found != null) return found;
        }
        return null;
    }

    void patchIndicators(Map<String, Map<String, ?>> patches) {
        patchIndicators(patches, System.nanoTime());
    }

    void patchIndicators(Map<String, Map<String, ?>> patches, long now) {
        var iterator = indicators.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            var indicator = entry.getValue();
            float t = indicator.progress(now);
            float scale = indicator.height / 9.4f;
            float motion = (float) Math.sin(Math.PI * t);
            float lead = leadProgress(t);
            float trail = trailProgress(t);
            float oldLeft = indicator.startCenter - indicator.startWidth * 0.5f;
            float newLeft = indicator.endCenter - indicator.endWidth * 0.5f;
            float trailLeft = oldLeft + (newLeft - oldLeft) * trail;
            float trailWidth = indicator.startWidth + (indicator.endWidth - indicator.startWidth) * trail;
            float leadLeft = oldLeft + (newLeft - oldLeft) * lead;
            float leadWidth = indicator.startWidth + (indicator.endWidth - indicator.startWidth) * lead;
            float height = indicator.height;
            if (t <= 0.001f || t >= 0.999f) {
                float left = oldLeft + (newLeft - oldLeft) * (t >= 0.999f ? 1f : 0f);
                float width = indicator.startWidth + (indicator.endWidth - indicator.startWidth) * (t >= 0.999f ? 1f : 0f);
                trailLeft = left;
                trailWidth = width;
                leadLeft = left;
                leadWidth = width;
            }
            Map<String, Float> trailBox = Map.of("x", trailLeft, "y", 0f, "width", trailWidth, "height", height);
            Map<String, Float> leadBox = Map.of("x", leadLeft, "y", 0f, "width", leadWidth, "height", height);
            float smoothing = (2.15f + 0.80f * motion) * scale;
            var geometry = Map.<String, Object>of("first", trailBox, "second", leadBox, "smoothing", smoothing);
            patches.put(entry.getKey() + ":indicator", geometry);
            patches.put(entry.getKey() + ":tint", geometry);
            if (t >= 1f) iterator.remove();
        }
        var rotations = conicRotations.entrySet().iterator();
        while (rotations.hasNext()) {
            var entry = rotations.next();
            float t = Math.clamp((now - entry.getValue()) / (float) CONIC_ROTATION_NANOS, 0f, 1f);
            float eased = 1f - (1f - t) * (1f - t) * (1f - t);
            patches.put(entry.getKey() + ":conic", Map.of("phase", eased));
            if (t >= 1f) rotations.remove();
        }
    }

    void present(String category, Map<String, Object> panel) {
        var state = slides.computeIfAbsent(category, ignored -> new Slide());
        long now = System.nanoTime();
        var selection = indicators.get("groups:" + category);
        if (selection != null) state.direction = selection.endCenter < selection.startCenter ? -1 : 1;
        panel.put("direction", state.direction);
        boolean wasDetail = state.last != null && state.last.containsKey("moduleId");
        boolean isDetail = panel.containsKey("moduleId");
        if (state.last != null && wasDetail != isDetail) {
            state.outgoing = state.last;
            state.until = now + 280_000_000L;
        }
        if (now >= state.until) state.outgoing = null;
        state.last = panel;
        if (state.outgoing != null) {
            // Keep the outgoing page out of the next transition's snapshot.
            state.last = Map.copyOf(panel);
            panel.put("outgoing", state.outgoing);
        }
    }
}
