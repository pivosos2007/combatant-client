/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.workspace;

import combatant.client.features.gui.application.GuiApplication;
import combatant.client.features.gui.domain.GuiOwner;
import combatant.client.features.gui.domain.SettingKey;
import combatant.client.features.gui.domain.setting.BindSetting;
import combatant.client.features.gui.domain.setting.ColorSetting;
import combatant.client.features.gui.domain.setting.NumberSetting;
import combatant.client.features.gui.domain.setting.Setting;
import combatant.client.features.gui.domain.setting.TextSetting;
import combatant.client.features.gui.presentation.GuiSound;
import combatant.client.features.gui.presentation.GuiWorkspaceController;
import combatant.client.input.InputKey;
import combatant.client.input.InputKeyCatalog;
import combatant.client.input.InputKeys;
import combatant.client.input.InputModifierMask;
import combatant.client.render.engine.renderer.ui.draw.LayoutRender2D;
import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.input.UiControlCoordinates;
import combatant.client.render.engine.text.BuiltinFontCatalog;
import combatant.client.render.engine.text.TextRenderer;
import combatant.client.util.text.ClipboardUtil;
import combatant.client.util.text.SingleLineTextInput;

import java.awt.Color;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

final class ModuleControls {
    private static final Set<String> ACTIONS = Set.of("bind", "text", "hex", "fold", "rainbow",
            "rgb", "save", "preset", "remove", "numeric", "delete", "presets");
    private static final float DETAIL_LIST_BASE = 96f;
    private static final float NUMBER_FONT_SIZE = 6.8f;
    private static final float TEXT_FONT_SIZE = 6.1f;
    private static final float FIELD_PADDING = 4f;
    private static final long SHAKE_NANOS = 340_000_000L;
    private static final long REJECT_NANOS = 700_000_000L;
    private static final long SLIDER_DRAG_NANOS = 140_000_000L;
    private static final long SLIDER_SETTLE_NANOS = 260_000_000L;
    private final GuiApplication app;
    private final GuiWorkspaceController controller;
    private final Map<String, ModuleColorMotion> colors = new HashMap<>();
    private final Set<String> visible = new HashSet<>();
    private final Map<String, Float> hues = new HashMap<>();
    private final Set<InputKey> chord = new LinkedHashSet<>();
    private final SingleLineTextInput editor = new SingleLineTextInput(1024);
    private final ModuleHexField hexField = new ModuleHexField();
    private final Map<String, Integer> activity = new HashMap<>();
    private final Map<String, Integer> rejectCounts = new HashMap<>();
    private final Map<String, String> rejectChars = new HashMap<>();
    private final Map<String, Long> rejectTimes = new HashMap<>();
    private final Map<String, Long> shakes = new HashMap<>();
    private final Map<String, Double> numberLast = new HashMap<>();
    private final Map<String, SliderSlide> sliderSlides = new HashMap<>();
    private boolean hexFocused;
    private SettingKey binding;
    private SettingKey editing;
    private String lastNumberAction;
    private Drag drag;
    private boolean dragPending;
    private float dragX, dragY;
    private float editorFieldX;
    private float editorTextX;
    private float editorScale = 1f;
    private boolean selectingText;

    private record Drag(UiNode node, String channel, SettingKey key, UiBounds bounds) { }

    private record SliderSlide(float fromT, float toT, long started, long duration) { }

    ModuleControls(GuiApplication app, GuiWorkspaceController controller) {
        this.app = app;
        this.controller = controller;
    }

    boolean bindingModule(String id) {
        return binding != null && binding.owner().id().equals(id) && binding.localId().equals("bind");
    }

    String bindingLabel() {
        return chord.isEmpty() ? "Binding..." : InputKeyCatalog.serializeChord(chord);
    }

    String bindingSignature() {
        return binding == null ? "" : binding.canonical() + "|" + bindingLabel();
    }

    boolean capturing() { return binding != null; }
    boolean editing() { return editing != null; }
    boolean dragging() { return drag != null; }
    boolean selectingText() { return selectingText; }

    void reset() {
        cancel();
        colors.clear();
        hues.clear();
        activity.clear();
        rejectCounts.clear();
        rejectChars.clear();
        rejectTimes.clear();
        shakes.clear();
        numberLast.clear();
        sliderSlides.clear();
        release();
    }

    boolean cancel() {
        boolean active = capturing() || editing();
        if (editing != null) {
            String id = editing.canonical();
            activity.put(id, 0);
            rejectCounts.remove(id);
            rejectChars.remove(id);
            rejectTimes.remove(id);
        }
        if (binding != null) activity.put(binding.canonical(), 0);
        binding = editing = null;
        lastNumberAction = null;
        selectingText = false;
        chord.clear();
        editor.unfocus();
        hexField.unfocus();
        hexFocused = false;
        return active;
    }

    void finishLayout() {
        colors.keySet().retainAll(visible);
        hues.keySet().retainAll(visible);
        if (editing != null && !visible.contains(editing.canonical())) cancel();
        if (binding != null && !binding.localId().equals("bind") && !visible.contains(binding.canonical())) cancel();
        visible.clear();
    }

    boolean collapse() {
        long now = System.nanoTime();
        boolean collapsed = false;
        for (var color : colors.values()) collapsed |= color.collapse(now);
        return collapsed;
    }

    boolean needsRefresh(long now) {
        for (var color : colors.values()) if (color.needsRefresh(now)) return true;
        return false;
    }

    void patchColors(UiRuntime runtime, Map<String, Map<String, ?>> patches, String hovered, long now) {
        for (var color : colors.values()) color.patch(runtime, patches, hovered, now);
    }

    int activity(String key) {
        return activity.getOrDefault(key, 0);
    }

    void touch(String key) {
        activity.merge(key, 1, Integer::sum);
    }

    void resetActivity(String key) {
        activity.put(key, 0);
    }

    void describe(GuiWorkspaceController.SettingView setting, Map<String, Object> row, long now) {
        String id = setting.key();
        if (setting.editable()) visible.add(id);
        row.put("activityId", activity(id));
        boolean dragging = drag != null && drag.key.canonical().equals(id);
        row.put("dragging", dragging);
        if ("number".equals(setting.kind())) {
            double span = setting.max() - setting.min();
            double value = setting.numericValue();
            Double previous = numberLast.put(id, value);
            if (previous != null && Double.compare(previous, value) != 0 && Math.abs(span) > 1e-9) {
                float oldT = (float) Math.clamp((previous - setting.min()) / span, 0.0, 1.0);
                float newT = (float) Math.clamp((value - setting.min()) / span, 0.0, 1.0);
                float fromT = oldT;
                SliderSlide active = sliderSlides.get(id);
                if (active != null) {
                    float elapsed = Math.clamp((now - active.started()) / (float) active.duration(), 0f, 1f);
                    float inv = 1f - elapsed;
                    float eased = 1f - inv * inv * inv;
                    fromT = active.fromT() + (active.toT() - active.fromT()) * eased;
                }
                long duration = dragging ? SLIDER_DRAG_NANOS : SLIDER_SETTLE_NANOS;
                sliderSlides.put(id, new SliderSlide(fromT, newT, now, duration));
            }
        }
        if (setting.kind().equals("color")) {
            int argb = Integer.parseUnsignedInt(setting.value().substring(1), 16);
            float[] hsv = hsv(id, argb);
            row.put("hue", hsv[0]);
            row.put("saturation", hsv[1]);
            row.put("brightness", hsv[2]);
            row.put("hueColor", hex(Color.HSBtoRGB(hsv[0], 1, 1)));
            row.put("alphaAllowed", setting.alphaAllowed());
            row.put("alpha", (argb >>> 24) / 255f);
            row.put("rainbow", setting.rainbow());
            if (setting.editable()) colors.computeIfAbsent(id, ModuleColorMotion::new)
                    .describe(row, now, setting.rainbow(), argb, setting.alphaAllowed());
        }
        if (binding != null && id.equals(binding.canonical())) {
            row.put("binding", true);
            row.put("value", chord.isEmpty() ? ":" : InputKeyCatalog.serializeChord(chord));
        }
        if (editing != null && id.equals(editing.canonical())) {
            row.put("editing", true);
            if (hexFocused) {
                hexField.describe(row);
                putReject(row, id, hexField.caretBase());
            } else {
                Setting settingModel = app.catalog.setting(editing).orElse(null);
                if (settingModel != null) {
                    layoutEditor(settingModel);
                    float align = editorAlign(settingModel);
                    row.put("inputValue", editor.text());
                    row.put("inputAlign", align);
                    row.put("selectionStart", align + editor.characterOffset(editor.selectionStart()));
                    row.put("selectionEnd", align + editor.characterOffset(editor.selectionEnd()));
                    row.put("caret", align + editor.caretOffset());
                    row.put("scrollOffset", editor.viewportOffset());
                    putReject(row, id, align + editor.characterOffset(editor.cursor()));
                }
            }
        }
    }

    private void putReject(Map<String, Object> row, String id, float caretBase) {
        long at = rejectTimes.getOrDefault(id, 0L);
        if (at == 0L || System.nanoTime() - at >= REJECT_NANOS) {
            if (at != 0L) {
                rejectCounts.remove(id);
                rejectChars.remove(id);
                rejectTimes.remove(id);
            }
            return;
        }
        int count = rejectCounts.getOrDefault(id, 0);
        if (count <= 0) return;
        row.put("rejectId", count);
        row.put("rejectChar", rejectChars.getOrDefault(id, ""));
        row.put("rejectX", caretBase);
        row.put("rejectDir", caretBase > 24f ? -1 : 1);
    }

    private float[] hsv(String id, int argb) {
        float[] hsv = Color.RGBtoHSB(argb >> 16 & 255, argb >> 8 & 255, argb & 255, null);
        if (hsv[1] == 0 || hsv[2] == 0) hsv[0] = hues.getOrDefault(id, 0f);
        else if (hsv[0] == 0 && hues.getOrDefault(id, 0f) == 1) hsv[0] = 1;
        return hsv;
    }

    private static String hex(int argb) {
        return "#" + Integer.toHexString(argb);
    }

    boolean action(String argument) {
        int split = argument.indexOf(':');
        if (split < 0) return false;
        String operation = argument.substring(0, split);
        String payload = argument.substring(split + 1);
        if (operation.equals("track")) return true;
        if (operation.equals("hex") && hexFocused && editing != null && editing.canonical().equals(payload)) return true;
        if (!ACTIONS.contains(operation)) return false;
        int preset = 0;
        if (operation.equals("preset") || operation.equals("remove")) {
            int separator = payload.indexOf(':');
            if (separator != 8) return false;
            preset = Integer.parseUnsignedInt(payload.substring(0, separator), 16);
            payload = payload.substring(separator + 1);
            if (!ColorPresetStore.presets().contains(preset)) return false;
        }
        SettingKey key = SettingKey.parse(payload);
        if (key.owner().kind() != GuiOwner.Kind.MODULE) return false;
        var setting = app.catalog.setting(key).orElse(null);
        if (setting == null || !setting.availability().visible() || setting.availability().blockingProblem() != null) {
            return false;
        }
        if (editing != null && editing.equals(key)) {
            if ((operation.equals("numeric") || operation.equals("text")) && !hexFocused) return true;
            if (operation.equals("hex") && hexFocused) return true;
        }
        controller.focusSearch(false);
        cancel();
        switch (operation) {
            case "bind" -> {
                if (!(setting instanceof BindSetting)) return false;
                binding = key;
                touch(key.canonical());
                GuiSound.BINDING_START.feedback();
            }
            case "hex" -> {
                if (!(setting instanceof ColorSetting color)) return false;
                editing = key;
                hexField.begin(color);
                hexFocused = true;
                activity.put(key.canonical(), 0);
            }
            case "text", "numeric" -> {
                if (setting instanceof TextSetting text) editor.setText(text.value());
                else if (setting instanceof NumberSetting number) editor.setText(numberText(number));
                else return false;
                editor.selectAll();
                editing = key;
                activity.put(key.canonical(), 0);
            }
            case "fold", "rgb", "presets" -> {
                if (!(setting instanceof ColorSetting)) return false;
                var motion = colors.computeIfAbsent(payload, ModuleColorMotion::new);
                long now = System.nanoTime();
                if (operation.equals("rgb")) motion.toggleChannels(now);
                else if (operation.equals("presets")) motion.togglePresets(now);
                else if (motion.togglePicker(now)) GuiSound.COLOR_OPEN.feedback();
            }
            case "save", "preset", "remove", "delete" -> {
                if (!(setting instanceof ColorSetting color)) return false;
                int argb = color.rainbow() ? ModuleColorMotion.rainbowArgb(color.argb() >>> 24) : color.argb();
                if (operation.equals("save")) ColorPresetStore.add(argb);
                else if (operation.equals("delete")) ColorPresetStore.removeClosest(argb);
                else if (operation.equals("remove")) ColorPresetStore.removeExact(preset);
                else return controller.change(new ColorSetting.SetArgb(key, preset));
            }
            case "rainbow" -> {
                if (!(setting instanceof ColorSetting color)) return false;
                return controller.change(new ColorSetting.SetArgb(key, color.argb(), !color.rainbow()));
            }
            default -> { return false; }
        }
        return true;
    }

    boolean capture(InputKey key, boolean release) {
        if (!capturing()) return false;
        if (key.canonicalName().equals("UNKNOWN")) return true;
        if (!release) {
            if (key.canonicalName().equals("ESCAPE")) { cancel(); return true; }
            chord.add(key);
            touch(binding.canonical());
            return true;
        }
        if (!chord.contains(key)) return true;
        boolean clear = chord.size() == 1 && key.canonicalName().equals("BACKSPACE");
        if (controller.change(new BindSetting.SetChord(binding, clear ? "NONE" : InputKeyCatalog.serializeChord(chord)))) {
            (clear ? GuiSound.BIND_RESET : GuiSound.BINDING).feedback();
        }
        cancel();
        return true;
    }

    boolean type(String text) {
        if (!editing()) return false;
        String id = editing.canonical();
        if (hexFocused) {
            String before = hexField.text();
            hexField.insert(text);
            String rejected = hexField.takeRejected();
            if (!hexField.text().equals(before)) touch(id);
            if (!rejected.isEmpty()) reject(id, rejected, id + ":hex");
            return true;
        }
        Setting setting = app.catalog.setting(editing).orElse(null);
        if (setting instanceof NumberSetting number) {
            String rejected = insertNumber(text, number);
            if (!rejected.isEmpty()) reject(id, rejected, id + ":field");
            return true;
        }
        if (setting instanceof TextSetting) {
            String before = editor.text();
            editor.insert(text);
            if (!editor.text().equals(before)) touch(id);
            return true;
        }
        return false;
    }

    boolean key(int key, int shortcutKey, int modifiers) {
        if (!editing()) return false;
        if (key == InputKeys.ESCAPE) {
            cancel();
            return true;
        }
        if (key == InputKeys.ENTER || key == InputKeys.KP_ENTER) {
            commit();
            return true;
        }
        String id = editing.canonical();
        if (hexFocused) {
            String before = hexField.text();
            hexField.key(key, shortcutKey, modifiers);
            String rejected = hexField.takeRejected();
            if (!hexField.text().equals(before)) touch(id);
            if (!rejected.isEmpty()) reject(id, rejected, id + ":hex");
            return true;
        }
        Setting setting = app.catalog.setting(editing).orElse(null);
        String before = editor.text();
        boolean number = setting instanceof NumberSetting;
        if (number && (key == InputKeys.UP || key == InputKeys.DOWN)) {
            stepNumber(key == InputKeys.UP ? "+" : "-");
            return true;
        }
        if (number && InputModifierMask.has(modifiers, InputModifierMask.SHORTCUT) && shortcutKey == 'v') {
            String rejected = insertNumber(ClipboardUtil.get(), (NumberSetting) setting);
            if (!rejected.isEmpty()) reject(id, rejected, id + ":field");
        } else {
            editor.keyPressed(key, shortcutKey, modifiers);
            if (!editor.text().equals(before)) touch(id);
        }
        return true;
    }

    private String insertNumber(String text, NumberSetting number) {
        if (text == null || text.isEmpty()) return "";
        StringBuilder rejected = new StringBuilder();
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            i += Character.charCount(cp);
            if (cp == '\r' || cp == '\n') continue;
            String ch = new String(Character.toChars(cp));
            String current = editor.text();
            String candidate = current.substring(0, editor.selectionStart()) + ch + current.substring(editor.selectionEnd());
            if (validNumberDraft(candidate, number.integer())) {
                String before = editor.text();
                editor.insert(ch);
                if (!editor.text().equals(before)) touch(editing.canonical());
            } else if (rejected.length() == 0) {
                rejected.appendCodePoint(cp);
            }
        }
        return rejected.toString();
    }

    private static boolean validNumberDraft(String value, boolean integer) {
        if (value.isEmpty()) return true;
        int index = 0;
        if (value.charAt(0) == '-') index++;
        int separators = 0;
        for (; index < value.length(); index++) {
            char c = value.charAt(index);
            if (Character.isDigit(c)) continue;
            if (!integer && (c == '.' || c == ',') && separators == 0) {
                separators++;
                continue;
            }
            return false;
        }
        return true;
    }

    private void reject(String id, String rejected, String targetKey) {
        if (rejected == null || rejected.isEmpty()) return;
        int cp = rejected.codePointAt(0);
        String display = cp == ' ' || Character.isWhitespace(cp) ? "␣" : new String(Character.toChars(cp));
        int count = rejectCounts.getOrDefault(id, 0) + 1;
        long now = System.nanoTime();
        rejectCounts.put(id, count);
        rejectChars.put(id, display);
        rejectTimes.put(id, now);
        shakes.put(targetKey, now);
    }

    void patch(UiRuntime runtime, Map<String, Map<String, ?>> patches, long now) {
        if (!shakes.isEmpty()) {
            Iterator<Map.Entry<String, Long>> iterator = shakes.entrySet().iterator();
            while (iterator.hasNext()) {
                Map.Entry<String, Long> entry = iterator.next();
                long elapsed = now - entry.getValue();
                if (elapsed >= SHAKE_NANOS) {
                    patches.put(entry.getKey(), Map.of("paintTranslateX", 0f));
                    iterator.remove();
                    continue;
                }
                float t = Math.max(0f, elapsed / (float) SHAKE_NANOS);
                UiNode node = find(runtime == null ? null : runtime.root(), entry.getKey());
                float height = node == null ? 0f : node.bounds().height();
                float amplitude = height > 1f ? Math.max(1.5f, height * 0.12f) : 2.2f;
                float envelope = (1f - t) * (1f - t);
                float offset = (float) Math.sin(t * Math.PI * 5.0) * amplitude * envelope;
                patches.put(entry.getKey(), Map.of("paintTranslateX", offset));
            }
        }
        if (!sliderSlides.isEmpty()) {
            Iterator<Map.Entry<String, SliderSlide>> iterator = sliderSlides.entrySet().iterator();
            while (iterator.hasNext()) {
                Map.Entry<String, SliderSlide> entry = iterator.next();
                String key = entry.getKey();
                UiNode progress = find(runtime == null ? null : runtime.root(), key + ":progress");
                UiNode knob = find(runtime == null ? null : runtime.root(), key + ":knob");
                if (progress == null || knob == null || knob.parent() == null) {
                    iterator.remove();
                    continue;
                }
                UiNode track = knob.parent();
                Float trackWidth = track.style().width();
                float width = trackWidth != null && trackWidth > 0f ? trackWidth : track.bounds().width();
                if (!(width > 0f)) {
                    iterator.remove();
                    continue;
                }
                Float knobLeft = knob.style().offsetX();
                Float knobWidthStyle = knob.style().width();
                float knobWidth = knobWidthStyle != null && knobWidthStyle > 0f
                        ? knobWidthStyle : knob.bounds().width();
                float baseLeft = knobLeft != null ? knobLeft
                        : knob.bounds().x() - track.bounds().x();
                SliderSlide slide = entry.getValue();
                long elapsed = now - slide.started();
                float t = Math.clamp(elapsed / (float) slide.duration(), 0f, 1f);
                float inverse = 1f - t;
                float eased = 1f - inverse * inverse * inverse;
                float currentT = slide.fromT() + (slide.toT() - slide.fromT()) * eased;
                float desiredLeft = width * currentT - knobWidth * 0.5f;
                float offset = desiredLeft - baseLeft;
                if (elapsed >= slide.duration() && Math.abs(offset) <= 0.05f) {
                    patches.put(key + ":progress", Map.of("renderWidth", width * slide.toT()));
                    patches.put(key + ":knob", Map.of("paintTranslateX", 0f));
                    iterator.remove();
                    continue;
                }
                patches.put(key + ":progress", Map.of("renderWidth", width * currentT));
                patches.put(key + ":knob", Map.of("paintTranslateX", offset));
            }
        }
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

    void commit() {
        if (!editing()) return;
        var setting = app.catalog.setting(editing).orElse(null);
        if (setting instanceof TextSetting) {
            controller.change(new TextSetting.SetText(editing, editor.text()));
        } else if (setting instanceof NumberSetting number) {
            try {
                double value = Double.parseDouble(editor.text().strip().replace(',', '.'));
                if (Double.isFinite(value)) {
                    double normalized = number.integer() ? Math.rint(value) : roundFourDecimals(value);
                    controller.change(new NumberSetting.Set(editing, number.range().clamp(normalized)));
                }
            } catch (NumberFormatException ignored) {
                // Incomplete numeric input leaves the committed value intact.
            }
        } else if (setting instanceof ColorSetting color && hexFocused) {
            Integer bits = hexField.parse(color.alphaAllowed());
            if (bits == null) return;
            if (bits != color.argb() || color.rainbow()) controller.change(new ColorSetting.SetArgb(editing, bits));
        }
        cancel();
    }

    private void stepNumber(String direction) {
        if (editing == null) return;
        String id = editing.canonical();
        if (!controller.handleAction("workspace:setting:step:" + id + ":" + direction)) return;
        Setting updated = app.catalog.setting(editing).orElse(null);
        if (updated instanceof NumberSetting number) {
            layoutEditor(number);
            editor.setText(numberText(number));
            editor.moveToEnd();
            touch(id);
        }
    }

    boolean adjustSticky(int key) {
        return lastNumberAction != null && adjust(lastNumberAction, key);
    }

    boolean adjust(String action, int key) {
        String prefix = "workspace:track:number:";
        if (action == null) return false;
        if (action.startsWith("workspace:numeric:")) {
            action = prefix + action.substring("workspace:numeric:".length());
        }
        if (!action.startsWith(prefix)) return false;
        String id = action.substring(prefix.length());
        return switch (key) {
            case InputKeys.LEFT, InputKeys.DOWN -> controller.handleAction("workspace:setting:step:" + id + ":-");
            case InputKeys.RIGHT, InputKeys.UP -> controller.handleAction("workspace:setting:step:" + id + ":+");
            case InputKeys.HOME, InputKeys.END -> {
                SettingKey target = SettingKey.parse(id);
                if (!(app.catalog.setting(target).orElse(null) instanceof NumberSetting number)) yield false;
                yield controller.change(new NumberSetting.Set(target,
                        key == InputKeys.HOME ? number.range().min() : number.range().max()));
            }
            default -> false;
        };
    }

    void commitOutside(UiNode hit) {
        if (!editing()) return;
        String id = editing.canonical();
        if (hit != null) {
            if (hexFocused && (id + ":hex").equals(hit.key())) return;
            if (!hexFocused && (id + ":field").equals(hit.key())) return;
        }
        commit();
        if (editing()) cancel();
    }

    void press(UiNode node, float x, float y, float localX, float localY) {
        String ref = node == null ? null : node.events().get("click");
        if (ref == null) return;
        if (ref.startsWith("workspace:track:") || ref.startsWith("workspace:numeric:")) {
            lastNumberAction = ref;
        } else if (!ref.startsWith("workspace:hex:") && !ref.startsWith("workspace:text:")) {
            lastNumberAction = null;
        }
        if (ref.startsWith("workspace:hex:")) {
            if (action(ref.substring("workspace:".length()))) {
                selectingText = true;
                hexField.press(x - localX, node.bounds().height(), x);
            }
            return;
        }
        if (ref.startsWith("workspace:numeric:") || ref.startsWith("workspace:text:")) {
            if (!action(ref.substring("workspace:".length()))) return;
            if (ref.startsWith("workspace:numeric:")) lastNumberAction = ref;
            if (editing == null || hexFocused) return;
            Setting setting = app.catalog.setting(editing).orElse(null);
            if (setting == null) return;
            float baseHeight = setting instanceof NumberSetting ? 11f : 13f;
            float scale = node.bounds().height() / baseHeight;
            if (!(scale > 0.01f) || !Float.isFinite(scale)) scale = 1f;
            layoutEditor(setting);
            editorFieldX = node.bounds().x() + FIELD_PADDING * scale;
            editorTextX = editorAlign(setting);
            editorScale = scale;
            selectingText = true;
            editor.beginDrag(localX / scale - FIELD_PADDING - editorTextX, false);
            return;
        }
        if (!ref.startsWith("workspace:track:")) return;
        String action = ref.substring("workspace:track:".length());
        int separator = action.indexOf(':');
        if (separator <= 0) return;
        var bounds = node.bounds();
        drag = new Drag(node, action.substring(0, separator), SettingKey.parse(action.substring(separator + 1)),
                new UiBounds(x - localX, y - localY, bounds.width(), bounds.height()));
        moveTo(x, y);
    }

    void mouseMoved(float x, float y) {
        if (!editing()) return;
        if (hexFocused) {
            hexField.mouseMoved(x);
        } else {
            Setting setting = app.catalog.setting(editing).orElse(null);
            float align = setting == null ? 0f : editorAlign(setting);
            float baseX = (x - editorFieldX) / Math.max(0.01f, editorScale) - align;
            SingleLineTextInput.mouseMoved(baseX);
        }
    }

    void release() {
        dragPending = false;
        drag = null;
        selectingText = false;
    }

    void moveTo(float x, float y) {
        dragX = x;
        dragY = y;
        dragPending = true;
    }

    boolean flushDrag(UiNode pressed) {
        if (!dragPending || drag == null) return false;
        if (pressed != drag.node) {
            release();
            return false;
        }
        dragPending = false;
        float u = (float) UiControlCoordinates.fraction(drag.bounds, UiControlCoordinates.Axis.HORIZONTAL, false, dragX, dragY);
        float v = (float) UiControlCoordinates.fraction(drag.bounds, UiControlCoordinates.Axis.VERTICAL, false, dragX, dragY);
        if (!Float.isFinite(u) || !Float.isFinite(v)) return false;
        move(u, v);
        return true;
    }

    private void move(float u, float v) {
        SettingKey key = drag.key;
        var setting = app.catalog.setting(key).orElse(null);
        if (setting instanceof NumberSetting number) {
            double value = number.range().min() + u * (number.range().max() - number.range().min());
            double next = number.integer() ? Math.rint(value) : roundHundredths(value);
            next = number.range().clamp(next);
            if (number.value() != next && controller.change(new NumberSetting.Set(key, next))) {
                GuiSound.SLIDER_MOVE.feedback();
            }
        } else if (setting instanceof ColorSetting color && !color.rainbow()) {
            String id = key.canonical();
            float[] hsv = hsv(id, color.argb());
            int a = color.argb() >>> 24;
            String channel = drag.channel;
            switch (channel) {
                case "red", "green", "blue" -> {
                    int shift = channel.equals("red") ? 16 : channel.equals("green") ? 8 : 0;
                    int bits = (color.argb() & ~(255 << shift)) | (Math.round(255 * u) << shift);
                    controller.change(new ColorSetting.SetArgb(key, bits));
                    return;
                }
                case "sv" -> { hsv[1] = u; hsv[2] = 1 - v; }
                case "hue" -> { hsv[0] = v; hues.put(id, v); }
                case "alpha" -> a = Math.round((1 - v) * 255);
                case "opacity" -> a = Math.round(u * 255);
                default -> { return; }
            }
            int next = a << 24 | Color.HSBtoRGB(hsv[0], hsv[1], hsv[2]) & 0xffffff;
            controller.change(new ColorSetting.SetArgb(key, next));
        }
    }

    static String numberText(NumberSetting number) {
        return formatNumber(number.value(), number.integer());
    }

    static String formatNumber(double value, boolean integer) {
        if (integer) return Long.toString(Math.round(value));
        double rounded = roundHundredths(value);
        if (Math.abs(value - rounded) < 0.0000001) {
            if (rounded == 0.0) rounded = 0.0;
            return String.format(Locale.ROOT, "%.2f", rounded);
        }
        return BigDecimal.valueOf(value).setScale(4, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }

    private static double roundHundredths(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    private static double roundFourDecimals(double value) {
        return Math.round(value * 10_000.0) / 10_000.0;
    }

    private static TextRenderer editorFont(Setting setting) {
        return setting instanceof NumberSetting
                ? BuiltinFontCatalog.ONEST_REGULAR.renderer()
                : BuiltinFontCatalog.ONEST_MEDIUM.renderer();
    }

    private static float editorSize(Setting setting) {
        return setting instanceof NumberSetting ? NUMBER_FONT_SIZE : TEXT_FONT_SIZE;
    }

    private static float editorWidth(Setting setting) {
        if (setting instanceof NumberSetting number) {
            float valueWidth = LayoutRender2D.textWidth(BuiltinFontCatalog.ONEST_REGULAR.renderer(),
                    numberText(number), NUMBER_FONT_SIZE);
            float outer = Math.min(0.48f * DETAIL_LIST_BASE, Math.max(20f, valueWidth + 8f));
            return Math.max(4f, outer - 8f);
        }
        return 78f;
    }

    private void layoutEditor(Setting setting) {
        editor.layout(0f, editorWidth(setting), editorFont(setting), editorSize(setting));
    }

    private float editorAlign(Setting setting) {
        if (!(setting instanceof NumberSetting)) return 0f;
        float width = LayoutRender2D.textWidth(editorFont(setting), editor.text(), editorSize(setting));
        return Math.max(0f, editorWidth(setting) - width);
    }
}
