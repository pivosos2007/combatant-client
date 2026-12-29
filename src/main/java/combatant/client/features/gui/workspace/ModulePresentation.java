/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.workspace;

import combatant.client.config.MainConfig;
import combatant.client.features.gui.adapter.ModulePanelAdapter;
import combatant.client.features.gui.domain.SettingKey;
import combatant.client.features.gui.presentation.GuiWorkspaceController;
import combatant.client.features.gui.preview.VisualPreviewRegistry;
import combatant.client.features.theme.Theme;
import combatant.client.features.theme.Themes;
import combatant.client.render.engine.renderer.ui.draw.LayoutRender2D;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.text.BuiltinFontCatalog;
import combatant.client.render.engine.text.Fonts;
import combatant.client.render.engine.text.TextRenderer;
import combatant.client.util.text.SingleLineTextInput;
import net.minecraft.locale.Language;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class ModulePresentation {
    private static final float SEARCH_WIDTH = 336;
    private static final float SEARCH_INSET = 54;
    private static final HexFormat HEX = HexFormat.of().withUpperCase();

    private final GuiWorkspaceController controller;
    private final ModuleControls controls;
    private final ModuleTransitions transitions;
    private final SingleLineTextInput search;
    private final Map<String, String> descriptions = new HashMap<>();
    private final Map<String, String> translations = new HashMap<>();
    private final java.util.Set<String> missingTranslations = new java.util.HashSet<>();
    private final Map<String, SettingMeta> settingMeta = new HashMap<>();
    private final Map<String, List<Map<String, Object>>> groupViews = new HashMap<>();
    private final Map<String, List<Map<String, Object>>> moduleViewsByCategory = new HashMap<>();
    private final Map<String, String> cachedFilters = new HashMap<>();
    private final Map<String, Boolean> booleanLast = new HashMap<>();
    private final Map<String, Integer> booleanPulse = new HashMap<>();
    private final Map<String, Long> booleanPulseUntil = new HashMap<>();
    private final Map<String, String> optionSelected = new HashMap<>();
    private final Map<String, List<Map<String, Object>>> renderedSettings = new HashMap<>();
    private final Map<String, String> renderedSettingModule = new HashMap<>();
    private final Map<String, RowMotion> rowMotions = new HashMap<>();
    private record RowMotion(String settingKey, float anim, boolean visible, long updated,
                             boolean synced, boolean refreshRequested) { }
    private List<GuiWorkspaceController.ModuleView> cachedModules;
    private String cachedSearch;
    private boolean cachedSearchFocused;
    private boolean cachedListEdit;
    private String cachedBindingSignature;
    private Themes.Theme cachedTheme;
    private Themes.ThemeEntry cachedEntry;
    private Map<String, Object> cachedPalette;
    private record SettingMeta(String prefix, String label) { }
    private TextRenderer mediumMeasureRenderer;
    private TextRenderer regularMeasureRenderer;
    private long measureFontGeneration = -1;
    private final Map<String, Map<Character, Float>> mediumWidths = new HashMap<>();
    private final Map<String, Map<Character, Float>> regularWidths = new HashMap<>();

    ModulePresentation(GuiWorkspaceController controller, ModuleControls controls,
                       ModuleTransitions transitions, SingleLineTextInput search) {
        this.controller = controller;
        this.controls = controls;
        this.transitions = transitions;
        this.search = search;
    }

    String description(String key) {
        if (controls.capturing()) {
            return tr("clickgui.hints.bind.capture", "Press keys to bind - release to save - Backspace clear - Esc cancel");
        }
        return descriptions.getOrDefault(key, "");
    }

    private RowMotion advance(RowMotion motion, boolean visible, long now) {
        long elapsed = Math.max(0L, now - motion.updated());
        float dt = Math.min(elapsed / 1_000_000_000f, 0.05f);
        float anim = motion.anim();
        if (dt > 0f) {
            float target = visible ? 1f : 0f;
            float step = Math.min(0.35f, dt * 10f);
            anim += (target - anim) * step;
            if (anim < 0.001f) anim = 0f;
            if (anim > 0.999f) anim = 1f;
        }
        boolean sameTarget = motion.visible() == visible;
        boolean keep = sameTarget && (visible ? anim >= 0.999f : anim <= 0.001f);
        boolean synced = keep && visible && motion.synced();
        boolean refreshRequested = keep && motion.refreshRequested();
        return new RowMotion(motion.settingKey(), anim, visible, now, synced, refreshRequested);
    }

    boolean patchRows(UiNode root, Map<String, Map<String, ?>> patches, long now) {
        if (rowMotions.isEmpty() || root == null) return false;
        boolean refresh = false;
        var iterator = rowMotions.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            RowMotion motion = entry.getValue();
            if (motion.visible() && motion.anim() >= 0.999f && motion.synced()) continue;
            RowMotion next = advance(motion, motion.visible(), now);
            entry.setValue(next);
            String settingKey = next.settingKey();
            UiNode slot = findNode(root, settingKey + ":slot");
            UiNode clip = findNode(root, settingKey + ":clip");
            if (slot == null || clip == null) {
                if (!next.visible()) {
                    if (slot == null && clip == null) iterator.remove();
                } else if (next.anim() >= 0.999f && findNode(root, settingKey) != null) {
                    entry.setValue(new RowMotion(settingKey, 1f, true, next.updated(), true, false));
                }
                continue;
            }
            float fullHeight = clip.style().height();
            if (!(fullHeight > 0f) || !Float.isFinite(fullHeight)) fullHeight = 0f;
            float anim = next.anim();
            float gap = 1f - anim;
            float offset = gap <= 0f ? 0f : -fullHeight * gap * 0.5f;
            patches.put(settingKey + ":slot", Map.of("intrinsicHeight", fullHeight * anim));
            patches.put(settingKey + ":clip", Map.of("paintTranslateY", offset));
            if (next.visible() && anim >= 0.999f) {
                float baseAnim = slot.props().number("rowAnim", 1f);
                if (baseAnim >= 0.999f) {
                    entry.setValue(new RowMotion(settingKey, 1f, true, next.updated(), true, false));
                } else if (!next.refreshRequested()) {
                    entry.setValue(new RowMotion(settingKey, anim, true, next.updated(), false, true));
                    refresh = true;
                }
            } else if (!next.visible() && anim <= 0.001f && !next.refreshRequested()) {
                entry.setValue(new RowMotion(settingKey, 0f, false, next.updated(), false, true));
                refresh = true;
            }
        }
        return refresh;
    }

    private static UiNode findNode(UiNode node, String key) {
        if (node == null) return null;
        if (key.equals(node.key())) return node;
        for (UiNode child : node.children()) {
            UiNode found = findNode(child, key);
            if (found != null) return found;
        }
        return null;
    }

    private boolean moduleCacheValid(GuiWorkspaceController.Snapshot snapshot, boolean listEdit) {
        if (cachedModules == null || cachedListEdit != listEdit
                || cachedSearchFocused != snapshot.searchFocused()
                || !cachedSearch.equals(snapshot.search())
                || !cachedModules.equals(snapshot.modules())) return false;
        if (!controls.bindingSignature().equals(cachedBindingSignature)) return false;
        for (var category : ModulePanelAdapter.CATEGORIES) {
            String id = category.id();
            String filter = controller.filter(id);
            if (!filter.equals(cachedFilters.get(id))) return false;
        }
        return true;
    }

    private void rebuildModuleCache(GuiWorkspaceController.Snapshot snapshot, boolean listEdit) {
        moduleViewsByCategory.clear();
        descriptions.clear();
        cachedFilters.clear();
        for (var category : ModulePanelAdapter.CATEGORIES) {
            String id = category.id();
            String filter = controller.filter(id);
            cachedFilters.put(id, filter);
            List<Map<String, Object>> modules = new ArrayList<>();
            for (var module : snapshot.modules()) {
                if (!id.equals(module.categoryId()) || !filter.isEmpty() && !filter.equals(module.subcategoryId())) continue;
                String key = "module:" + module.id();
                descriptions.put(key, tr(module.descriptionKey(), ""));
                String binding = controls.bindingModule(module.id()) ? controls.bindingLabel() : "";
                modules.add(Map.of("id", module.id(),
                        "label", tr(module.labelKey(), tr(module.labelKey() + ".name", module.displayName())),
                        "enabled", module.enabled(), "available", module.available(),
                        "listEdit", listEdit, "listed", module.shownInModuleList(),
                        "binding", binding, "alias", module.alias()));
            }
            modules.sort((a, b) -> String.CASE_INSENSITIVE_ORDER.compare((String) a.get("label"), (String) b.get("label")));
            moduleViewsByCategory.put(id, modules);
        }
        cachedModules = snapshot.modules();
        cachedSearch = snapshot.search();
        cachedSearchFocused = snapshot.searchFocused();
        cachedListEdit = listEdit;
        cachedBindingSignature = controls.bindingSignature();
    }

    private List<Map<String, Object>> panels(GuiWorkspaceController.Snapshot snapshot, boolean listEdit) {
        if (!moduleCacheValid(snapshot, listEdit)) rebuildModuleCache(snapshot, listEdit);
        List<Map<String, Object>> panels = new ArrayList<>();
        for (var category : ModulePanelAdapter.CATEGORIES) {
            String id = category.id();
            List<Map<String, Object>> groups = groupViews.get(id);
            if (groups == null) {
                groups = ModulePanelAdapter.groups(category).stream().map(group -> Map.<String, Object>of(
                        "id", group.get("id"), "label", group.get("label"),
                        "labelWidth", mediumWidth(group.get("label"), 5.2f))).toList();
                groupViews.put(id, groups);
            }
            String preferred = controller.filter(id);
            String filter = snapshot.searchFocused() || !snapshot.search().isBlank() || groups.isEmpty()
                    ? "" : groups.stream().anyMatch(group -> group.get("id").equals(preferred))
                    ? preferred : (String) groups.getFirst().get("id");
            Map<String, Object> panel = new LinkedHashMap<>();
            panel.put("id", id);
            panel.put("icon", category.icon());
            panel.put("label", category.label());
            panel.put("filter", filter);
            panel.put("groups", groups);
            var detail = controller.openedDetail(id);
            if (detail != null) {
                panel.put("moduleId", detail.id());
                panel.put("title", tr(detail.labelKey(), tr(detail.labelKey() + ".name", detail.displayName())));
                panel.put("settings", settingProps(id, detail.id(), detail.settings()));
                panel.put("previews", VisualPreviewRegistry.actionsFor(detail.id()).stream()
                        .map(item -> Map.of("label", item.label(),
                                "action", "workspace:preview:" + detail.id() + ":" + item.id())).toList());
                panel.put("modules", List.of());
            } else {
                clearSettingMotion(id);
                panel.put("modules", moduleViewsByCategory.getOrDefault(id, List.of()));
            }
            transitions.present(id, panel);
            panels.add(panel);
        }
        return panels;
    }

    private void ensureMeasureRenderers() {
        long generation = Fonts.generation();
        if (generation == measureFontGeneration && mediumMeasureRenderer != null
                && regularMeasureRenderer != null) return;
        TextRenderer medium = BuiltinFontCatalog.ONEST_MEDIUM.renderer();
        TextRenderer regular = BuiltinFontCatalog.ONEST_REGULAR.renderer();
        if (medium != mediumMeasureRenderer) {
            mediumMeasureRenderer = medium;
            mediumWidths.clear();
            groupViews.clear();
        }
        if (regular != regularMeasureRenderer) {
            regularMeasureRenderer = regular;
            regularWidths.clear();
        }
        measureFontGeneration = generation;
    }

    private float mediumWidth(String label, float size) {
        if (label == null) return 0.0f;
        ensureMeasureRenderers();
        return measure(mediumWidths, mediumMeasureRenderer, label, size);
    }

    private float regularWidth(String label, float size) {
        if (label == null) return 0.0f;
        ensureMeasureRenderers();
        return measure(regularWidths, regularMeasureRenderer, label, size);
    }

    private static float measure(Map<String, Map<Character, Float>> cache, TextRenderer renderer, String text, float size) {
        Character tag = (char) Math.round(size * 100.0f);
        Map<Character, Float> bySize = cache.get(text);
        if (bySize != null) {
            Float cached = bySize.get(tag);
            if (cached != null) return cached;
        }
        float width = LayoutRender2D.textWidth(renderer, text, size);
        if (cache.size() > 4096) cache.clear();
        if (bySize == null) {
            bySize = new HashMap<>(4);
            cache.put(text, bySize);
        }
        bySize.put(tag, width);
        return width;
    }

    Map<String, Object> build(float width, float height, boolean listEdit, boolean fading) {
        var snapshot = controller.snapshot(false);
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("width", width);
        props.put("height", height);
        props.put("closing", fading);
        props.put("search", snapshot.search());
        props.put("searchFocused", snapshot.searchFocused());
        props.put("searchActivity", controls.activity("search"));
        props.put("panels", panels(snapshot, listEdit));
        props.put("glass", ModuleGlass.glass());
        if (MainConfig.get().isClickGuiModulesHintsEnabled()) {
            props.put("hints", List.of(tr("clickgui.hints.modules.toggle", "LMB - toggle module"),
                    tr("clickgui.hints.modules.settings", "RMB - settings"),
                    tr("clickgui.hints.modules.module_list", "E - edit ModuleList"),
                    tr("clickgui.hints.modules.search", "Ctrl+F - search"),
                    tr("clickgui.hints.modules.close", "Esc - close ClickGUI"),
                    tr("clickgui.hints.modules.hide", "Alt+H - hide hints")));
        }
        if (controller.searchFocused() || !search.text().isBlank()) {
            float searchWidth = Math.min(SEARCH_WIDTH, width - 32);
            float contentWidth = searchWidth - SEARCH_INSET - (search.text().isEmpty() ? 16 : 50);
            search.layout((width - searchWidth) / 2 + SEARCH_INSET, contentWidth,
                    BuiltinFontCatalog.ONEST_REGULAR.renderer(), 22);
            props.put("searchWidth", searchWidth);
            props.put("searchInset", SEARCH_INSET);
            props.put("searchContentWidth", contentWidth);
            props.put("caretOffset", search.caretOffset());
            props.put("selectionStart", search.characterOffset(search.selectionStart()));
            props.put("selectionEnd", search.characterOffset(search.selectionEnd()));
            props.put("scrollOffset", search.viewportOffset());
        }
        props.put("labels", Map.of("searchPlaceholder", tr("gui.workspace.search_placeholder", "Search")));
        boolean rejected = GuiWorkspaceController.STATUS_REJECTED.equals(snapshot.statusKey());
        boolean empty = !snapshot.search().isBlank() && snapshot.modules().isEmpty();
        props.put("statusText", rejected ? tr(snapshot.statusKey(), "Action could not be completed")
                : empty ? tr("gui.workspace.modules.empty", "No matches") : "");
        props.put("statusError", rejected);
        controls.finishLayout();
        props.put("palette", palette());
        return props;
    }

    private List<Map<String, Object>> settingProps(String panelId, String moduleId,
                                                   List<GuiWorkspaceController.SettingView> settings) {
        List<Map<String, Object>> rows = new ArrayList<>(settings.size());
        Set<String> freshKeys = new HashSet<>();
        long now = System.nanoTime();
        for (GuiWorkspaceController.SettingView setting : settings) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("key", setting.key());
            freshKeys.add(setting.key());
            SettingMeta meta = settingMeta.get(setting.key());
            if (meta == null) {
                SettingKey key = SettingKey.parse(setting.key());
                String owner = key.owner().id();
                String localId = key.localId();
                String prefix = "setting." + owner + "." + localId;
                String label = setting.label();
                for (String common : ModulePanelAdapter.commonKeys(owner, localId)) {
                    label = tr("setting.common." + common, label);
                }
                label = tr(prefix, localId.equals("bind") ? tr("setting.module.bind", label) : label);
                meta = new SettingMeta(prefix, label);
                settingMeta.put(setting.key(), meta);
            }
            String prefix = meta.prefix();
            row.put("label", meta.label());
            row.put("kind", setting.kind());
            String displayValue = setting.kind().equals("number")
                    ? ModuleControls.formatNumber(setting.numericValue(), setting.integer())
                    : setting.value();
            row.put("value", displayValue);
            row.put("editable", setting.editable());
            if ("boolean".equals(setting.kind())) {
                row.put("labelLines", mediumWidth(meta.label(), 6.8f) > 62f ? 2 : 1);
            }
            switch (setting.kind()) {
                case "boolean" -> {
                    boolean selected = setting.selected();
                    Boolean previous = booleanLast.put(setting.key(), selected);
                    int pulse = booleanPulse.getOrDefault(setting.key(), 0);
                    if (previous != null && previous != selected) {
                        pulse++;
                        booleanPulse.put(setting.key(), pulse);
                        booleanPulseUntil.put(setting.key(), now + 700_000_000L);
                    }
                    row.put("selected", selected);
                    row.put("pulseId", pulse);
                    if (pulse > 0) row.put("pulseFresh", now < booleanPulseUntil.getOrDefault(setting.key(), 0L));
                    if (setting.action() != null) row.put("action", setting.action());
                }
                case "number" -> {
                    row.put("numericValue", setting.numericValue());
                    row.put("min", setting.min());
                    row.put("max", setting.max());
                }
                case "choice", "option_group" -> {
                    String selectedId = setting.options().stream().filter(option -> option.selected())
                            .map(option -> option.id()).findFirst().orElse("");
                    if ("choice".equals(setting.kind())) {
                        String previous = optionSelected.put(setting.key(), selectedId);
                        if (previous != null && !previous.equals(selectedId)
                                && !previous.isEmpty() && !selectedId.isEmpty()) {
                            transitions.selectOption(setting.key(), previous, selectedId);
                        }
                    }
                    row.put("options", setting.options().stream().map(option -> {
                        String name = tr(prefix + ".option." + option.id(), tr(option.labelKey(), option.label()));
                        return Map.of("id", option.id(), "label", name, "labelWidth", mediumWidth(name, 6.5f),
                                "selected", option.selected(), "action", option.action() == null ? "" : option.action(),
                                "problemCode", option.problemCode() == null ? "" : option.problemCode());
                    }).toList());
                }
            }
            if ("number".equals(setting.kind()) || "bind".equals(setting.kind())) {
                row.put("valueWidth", regularWidth(displayValue, 6.8f));
            }
            controls.describe(setting, row, now);
            if ("bind".equals(setting.kind())) {
                row.put("valueWidth", regularWidth((String) row.get("value"), 6.8f));
            }
            rows.add(row);
        }
        boolean moduleChanged = !moduleId.equals(renderedSettingModule.get(panelId));
        if (moduleChanged) clearSettingMotion(panelId);
        renderedSettingModule.put(panelId, moduleId);
        List<Map<String, Object>> merged = new ArrayList<>(rows);
        if (!moduleChanged) {
            List<Map<String, Object>> previousRows = renderedSettings.getOrDefault(panelId, List.of());
            for (int i = 0; i < previousRows.size(); i++) {
                Map<String, Object> previous = previousRows.get(i);
                String key = (String) previous.get("key");
                if (key == null || freshKeys.contains(key)) continue;
                String motionId = panelId + "|" + key;
                RowMotion motion = rowMotions.get(motionId);
                if (motion == null) continue;
                RowMotion next = advance(motion, false, now);
                rowMotions.put(motionId, next);
                if (next.anim() <= 0.001f) continue;
                Map<String, Object> ghost = new LinkedHashMap<>(previous);
                ghost.put("leaving", true);
                ghost.put("editing", false);
                ghost.put("binding", false);
                ghost.put("dragging", false);
                ghost.put("rowAnim", next.anim());
                ghost.remove("rejectId");
                ghost.remove("rejectChar");
                merged.add(Math.min(i, merged.size()), ghost);
            }
        }
        for (Map<String, Object> row : merged) {
            if (Boolean.TRUE.equals(row.get("leaving"))) continue;
            String key = (String) row.get("key");
            String motionId = panelId + "|" + key;
            RowMotion motion = rowMotions.get(motionId);
            if (motion == null) {
                motion = new RowMotion(key, moduleChanged ? 1f : 0f, true, now, false, false);
            } else {
                motion = advance(motion, true, now);
            }
            rowMotions.put(motionId, motion);
            row.put("rowAnim", motion.anim());
        }
        renderedSettings.put(panelId, List.copyOf(merged));
        return merged;
    }

    private void clearSettingMotion(String panelId) {
        String prefix = panelId + "|";
        renderedSettings.remove(panelId);
        renderedSettingModule.remove(panelId);
        rowMotions.keySet().removeIf(key -> key.startsWith(prefix));
    }

    private Map<String, Object> palette() {
        var theme = Theme.theme();
        var entry = Theme.currentEntry();
        if (cachedPalette != null && theme == cachedTheme && entry == cachedEntry) return cachedPalette;
        cachedTheme = theme;
        cachedEntry = entry;
        Map<String, Object> palette = new LinkedHashMap<>();
        palette.put("legacyWeight", Theme.legacyWeight());
        palette.put("background", hex(theme.windowBg()));
        palette.put("surface", hex(theme.surface()));
        palette.put("surfaceHover", hex(theme.surfaceHover()));
        var selection = Themes.hudSelectionGradient();
        if (entry != null && entry.cardGradient() != null && entry.cardGradient().enabled()) {
            var card = entry.cardGradient();
            palette.put("cardStart", hex(card.start() | 0xFF000000));
            palette.put("cardEnd", hex(card.end() | 0xFF000000));
            palette.put("cardAngle", card.angleDeg());
        }
        if (entry != null && entry.surfaceGradient() != null && entry.surfaceGradient().enabled()) {
            var surface = entry.surfaceGradient();
            palette.put("surfaceStart", hex(surface.start()));
            palette.put("surfaceEnd", hex(surface.end()));
            palette.put("surfaceAngle", surface.angleDeg());
        }
        palette.put("selectionStart", hex(selection.start()));
        palette.put("selectionEnd", hex(selection.end()));
        palette.put("selectionAngle", selection.angleDeg());
        palette.put("raised", hex(theme.surface()));
        palette.put("border", hex(theme.strokeSoft()));
        palette.put("text", hex(theme.textPrimary()));
        palette.put("muted", hex(theme.textMuted()));
        palette.put("accent", hex(theme.accent()));
        palette.put("accentSoft", hex(theme.accentSoft()));
        palette.put("selected", hex(theme.accentSoft()));
        palette.put("danger", "#FFF8796E");
        cachedPalette = palette;
        return palette;
    }

    private static String hex(int color) {
        return "#" + HEX.toHexDigits(color);
    }

    private String tr(String key, String fallback) {
        if (key == null || key.isBlank()) return fallback == null ? "" : fallback;
        String defaulted = fallback == null ? key : fallback;
        String cached = translations.get(key);
        if (cached != null) return cached;
        if (missingTranslations.contains(key)) return defaulted;
        String resolved = Language.getInstance().getOrDefault(key, defaulted);
        if (resolved.equals(defaulted)) missingTranslations.add(key);
        else translations.put(key, resolved);
        return resolved;
    }
}
