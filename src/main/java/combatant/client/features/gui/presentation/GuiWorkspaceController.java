/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.presentation;

import combatant.client.features.gui.application.GuiApplication;
import combatant.client.features.gui.domain.EditOutcome;
import combatant.client.features.gui.domain.EditReceipt;
import combatant.client.features.gui.domain.GuiOwner;
import combatant.client.features.gui.domain.GuiProblem;
import combatant.client.features.gui.application.SearchModulesUseCase;
import combatant.client.features.gui.domain.ModuleDescriptor;
import combatant.client.features.gui.domain.ModuleSnapshot;
import combatant.client.features.gui.domain.SettingKey;
import combatant.client.features.gui.domain.setting.BindSetting;
import combatant.client.features.gui.domain.setting.BooleanSetting;
import combatant.client.features.gui.domain.setting.ChoiceSetting;
import combatant.client.features.gui.domain.setting.ColorListSetting;
import combatant.client.features.gui.domain.setting.ColorSetting;
import combatant.client.features.gui.domain.setting.CooldownRulesSetting;
import combatant.client.features.gui.domain.setting.FilePathSetting;
import combatant.client.features.gui.domain.setting.ItemListSetting;
import combatant.client.features.gui.domain.setting.NumberSetting;
import combatant.client.features.gui.domain.setting.OptionGroupSetting;
import combatant.client.features.gui.domain.setting.ProtocolHeuristicsSetting;
import combatant.client.features.gui.domain.setting.Setting;
import combatant.client.features.gui.domain.setting.SettingAvailability;
import combatant.client.features.gui.domain.setting.SettingOption;
import combatant.client.features.gui.domain.setting.SettingOptionState;
import combatant.client.features.gui.domain.setting.TextListSetting;
import combatant.client.features.gui.domain.setting.TextSetting;

import combatant.client.features.gui.domain.setting.SettingEdit;

import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/** Presentation-state controller for the scripted GUI workspace; no Minecraft or script types. */
public final class GuiWorkspaceController {
    public static final String SECTION_MODULES = "combatant:modules";

    public static final String STATUS_MODULE_CHANGED = "gui.workspace.status.module_changed";
    public static final String STATUS_SETTING_CHANGED = "gui.workspace.status.setting_changed";
    public static final String STATUS_REJECTED = "gui.workspace.status.rejected";

    private static final String ACTION_SEARCH_FOCUS = "workspace:search:focus";
    private static final String ACTION_SEARCH_CLEAR = "workspace:search:clear";
    private static final String ACTION_MODULE_SELECT = "workspace:module:select:";
    private static final String ACTION_MODULE_TOGGLE = "workspace:module:toggle:";
    private static final String ACTION_SETTING_TOGGLE = "workspace:setting:toggle:";
    private static final String ACTION_SETTING_CHOICE = "workspace:setting:choice:";
    private static final String ACTION_SETTING_STEP = "workspace:setting:step:";

    public record ModuleView(String id, String displayName, String labelKey, String descriptionKey,
                             String categoryId, String subcategoryId, boolean enabled, boolean available,
                             String problemCode, boolean selected, boolean shownInModuleList, String alias) { }

    public record ChoiceOptionView(String id, String label, String labelKey, boolean selected,
                                   boolean editable, String action, String problemCode) { }

    public record SettingView(String key, String localId, String label, String kind, String value,
                              boolean editable, boolean selected, String action, String problemCode,
                              double numericValue, double min, double max, double step, boolean integer,
                              boolean alphaAllowed, boolean rainbow,
                              String decrementAction, String incrementAction, List<ChoiceOptionView> options) {
        public SettingView {
            options = options == null ? List.of() : List.copyOf(options);
        }
    }

    public record ModuleDetail(String id, String displayName, String labelKey, String descriptionKey,
                               boolean enabled, boolean available, String problemCode,
                               List<SettingView> settings) { }

    public record Snapshot(String search, boolean searchFocused, String selectedModuleId,
                           List<ModuleView> modules, ModuleDetail detail, int listedModules,
                           String statusKey, String statusDetail) { }

    private final GuiApplication app;
    private String search = "";
    private boolean searchFocused;
    private final Map<String, String> opened = new HashMap<>();
    private final Map<String, String> filters = new HashMap<>();
    private String selectedModuleId;
    private String statusKey;
    private String statusDetail;
    private static final HexFormat HEX8 = HexFormat.of().withUpperCase();
    private record NumberText(long bits, int decimals, String text) { }
    private final Map<String, String> humanized = new HashMap<>();
    private final Map<String, NumberText> numberTexts = new HashMap<>();

    public GuiWorkspaceController(GuiApplication app) {
        this.app = Objects.requireNonNull(app, "app");
    }

    public String searchQuery() { return search; }
    public boolean searchFocused() { return searchFocused; }
    public String selectedModuleId() { return selectedModuleId; }

    public void focusSearch(boolean focused) {
        searchFocused = focused;
    }

    public void setSearch(String value) {
        if (!Objects.equals(value, search)) opened.clear();
        search = value == null ? "" : value;
        if (search.length() > 80) search = search.substring(0, 80);
    }

    public void appendSearch(String text) {
        if (text == null || text.isEmpty()) return;
        String filtered = text.codePoints()
                .filter(cp -> !Character.isISOControl(cp))
                .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append)
                .toString();
        if (!filtered.isEmpty()) setSearch(search + filtered);
    }

    public void backspaceSearch() {
        if (search.isEmpty()) return;
        int end = search.offsetByCodePoints(search.length(), -1);
        setSearch(search.substring(0, end));
    }

    public boolean moveSelection(int delta) {
        if (delta == 0) return false;
        List<ModuleSnapshot> visible = visibleModules();
        if (visible.isEmpty()) return false;
        String current = effectiveSelection(visible);
        int index = 0;
        for (int i = 0; i < visible.size(); i++) {
            if (visible.get(i).id().equals(current)) {
                index = i;
                break;
            }
        }
        int next = Math.max(0, Math.min(visible.size() - 1, index + delta));
        selectedModuleId = visible.get(next).id();
        searchFocused = false;
        return next != index;
    }

    public boolean toggleSelectedModule() {
        List<ModuleSnapshot> visible = visibleModules();
        if (visible.isEmpty()) return false;
        String selected = effectiveSelection(visible);
        if (selected == null) return false;
        return toggleModule(selected);
    }

    public String filter(String category) {
        return !searchFocused && search.isBlank() ? filters.getOrDefault(category, "") : "";
    }

    public ModuleDetail openedDetail(String category) {
        String id = opened.get(category);
        if (id == null) return null;
        return app.catalog.module(id).filter(module -> module.descriptor().listed())
                .map(this::moduleDetail).orElse(null);
    }

    public boolean backFromSettings(String preferred) {
        if (opened.isEmpty()) return false;
        if (preferred != null && back(preferred)) return true;
        for (var entry : opened.entrySet()) {
            if (entry.getValue().equals(selectedModuleId)) return back(entry.getKey());
        }
        return back(opened.keySet().iterator().next());
    }

    public boolean back(String category) {
        return opened.remove(category) != null;
    }

    public boolean change(SettingEdit edit) {
        Setting setting = settingFor(edit.key());
        if (setting == null || !isInteractive(setting) || !isSelectableOwner(edit.key().owner())) return false;
        EditReceipt result = app.settings.change(edit);
        applyReceipt(result, STATUS_SETTING_CHANGED, edit.key().localId());
        return result.outcome() == EditOutcome.APPLIED || result.outcome() == EditOutcome.UNCHANGED;
    }

    public boolean handleAction(String action) {
        if (action == null || action.isBlank()) return false;
        if (action.startsWith("workspace:back:")) return back(action.substring("workspace:back:".length()));
        if (action.startsWith("workspace:filter:")) {
            String[] parts = action.substring("workspace:filter:".length()).split(":", 2);
            if (parts.length != 2 || parts[0].isBlank()) return false;
            filters.put(parts[0], parts[1]);
            back(parts[0]);
            focusSearch(false);
            return true;
        }
        if (action.startsWith("workspace:group:")) {
            String[] parts = action.substring("workspace:group:".length()).split(":", 2);
            if (parts.length != 2) return false;
            SettingKey key = parseSettingKey(parts[1]);
            if (key == null || !(settingFor(key) instanceof OptionGroupSetting group)) return false;
            for (SettingOptionState option : group.options()) {
                if (option.visible() && option.editable() && option.id().equals(parts[0])) {
                    return change(new OptionGroupSetting.SetOption(key, option.id(), !option.selected()));
                }
            }
            return false;
        }
        if (ACTION_SEARCH_FOCUS.equals(action)) {
            focusSearch(true);
            return true;
        }
        if (ACTION_SEARCH_CLEAR.equals(action)) {
            setSearch("");
            focusSearch(true);
            return true;
        }
        if (action.startsWith(ACTION_MODULE_SELECT)) {
            String id = action.substring(ACTION_MODULE_SELECT.length()).trim();
            if (id.isEmpty()) return false;
            var module = app.catalog.module(id);
            if (module.isEmpty() || !module.get().descriptor().listed()) {
                setRejected("gui.module.missing");
                return false;
            }
            opened.put(module.get().descriptor().categoryId(), id);
            selectedModuleId = id;
            searchFocused = false;
            clearStatus();
            return true;
        }
        if (action.startsWith("workspace:list:")) {
            String id = action.substring("workspace:list:".length());
            if (id.isBlank()) return false;
            applyReceipt(app.modules.toggleListVisibility(id), STATUS_SETTING_CHANGED, id);
            return true;
        }
        if (action.startsWith(ACTION_MODULE_TOGGLE)) {
            String id = action.substring(ACTION_MODULE_TOGGLE.length()).trim();
            if (id.isEmpty()) return false;
            return toggleModule(id);
        }
        if (action.startsWith(ACTION_SETTING_TOGGLE)) {
            SettingKey key = parseSettingKey(action.substring(ACTION_SETTING_TOGGLE.length()));
            if (key == null || !isSelectableOwner(key.owner())) return false;
            var found = settingFor(key);
            if (found == null || !(found instanceof BooleanSetting setting)) return false;
            if (!isInteractive(setting)) return false;
            EditReceipt receipt = app.settings.change(new BooleanSetting.Toggle(key, !setting.value()));
            applyReceipt(receipt, STATUS_SETTING_CHANGED, key.localId());
            selectSettingOwner(key);
            return true;
        }
        if (action.startsWith(ACTION_SETTING_CHOICE)) {
            String payload = action.substring(ACTION_SETTING_CHOICE.length());
            int split = payload.indexOf(':');
            if (split <= 0 || split == payload.length() - 1) return false;
            final int index;
            try {
                index = Integer.parseInt(payload.substring(0, split));
            } catch (NumberFormatException failure) {
                return false;
            }
            SettingKey key = parseSettingKey(payload.substring(split + 1));
            if (key == null || !isSelectableOwner(key.owner())) return false;
            var found = settingFor(key);
            if (!(found instanceof ChoiceSetting choice) || !isInteractive(choice)) return false;
            if (index < 0 || index >= choice.options().size()) return false;
            SettingOption option = choice.options().get(index);
            if (option == null || !option.visible() || !option.editable()) return false;
            EditReceipt receipt = app.settings.change(new ChoiceSetting.Select(key, option.id()));
            applyReceipt(receipt, STATUS_SETTING_CHANGED, key.localId());
            selectSettingOwner(key);
            return true;
        }
        if (action.startsWith(ACTION_SETTING_STEP)) {
            String payload = action.substring(ACTION_SETTING_STEP.length());
            int split = payload.lastIndexOf(':');
            if (split <= 0 || split == payload.length() - 1) return false;
            char direction = payload.charAt(split + 1);
            if (direction != '+' && direction != '-') return false;
            SettingKey key = parseSettingKey(payload.substring(0, split));
            if (key == null || !isSelectableOwner(key.owner())) return false;
            var found = settingFor(key);
            if (!(found instanceof NumberSetting number) || !isInteractive(number)) return false;
            double next = number.value() + (direction == '+' ? numberStep(number) : -numberStep(number));
            next = number.range().clamp(next);
            if (number.integer()) next = Math.rint(next);
            EditReceipt receipt = app.settings.change(new NumberSetting.Set(key, next));
            applyReceipt(receipt, STATUS_SETTING_CHANGED, key.localId());
            selectSettingOwner(key);
            return true;
        }
        return false;
    }

    public Snapshot snapshot() {
        return snapshot(true);
    }

    public Snapshot snapshot(boolean includeDetail) {
        List<ModuleSnapshot> listedModules = app.catalog.modules().stream()
                .filter(module -> module.descriptor().listed()).toList();
        List<ModuleSnapshot> visible = app.moduleSearch.search(search, listedModules);
        String selected = effectiveSelection(visible);
        if (selected != null) selectedModuleId = selected;

        List<ModuleView> moduleViews = new ArrayList<>(visible.size());
        ModuleDetail detail = null;
        ModuleSnapshot selectedSnapshot = null;
        for (ModuleSnapshot module : visible) {
            boolean isSelected = module.id().equals(selected);
            if (isSelected) selectedSnapshot = module;
            moduleViews.add(moduleView(module, isSelected));
        }
        if (selectedSnapshot != null && includeDetail) detail = moduleDetail(selectedSnapshot);

        return new Snapshot(search, searchFocused, selected, List.copyOf(moduleViews), detail,
                listedModules.size(), statusKey, statusDetail);
    }

    private boolean toggleModule(String id) {
        var current = app.catalog.module(id);
        if (current.isEmpty()) {
            setRejected("gui.module.missing");
            return false;
        }
        ModuleSnapshot module = current.get();
        EditReceipt receipt = app.modules.setEnabled(id, !module.enabled());
        applyReceipt(receipt, STATUS_MODULE_CHANGED, id);
        selectedModuleId = id;
        searchFocused = false;
        return true;
    }

    private List<ModuleSnapshot> visibleModules() {
        List<ModuleSnapshot> listed = new ArrayList<>();
        for (ModuleSnapshot module : app.catalog.modules()) {
            if (module != null && module.descriptor().listed()) listed.add(module);
        }
        return app.moduleSearch.search(search, listed);
    }

    private String effectiveSelection(List<ModuleSnapshot> visible) {
        if (visible.isEmpty()) return null;
        if (selectedModuleId != null) {
            for (ModuleSnapshot module : visible) {
                if (module.id().equals(selectedModuleId)) return selectedModuleId;
            }
        }
        return visible.getFirst().id();
    }

    private Setting settingFor(SettingKey key) {
        try {
            return app.catalog.setting(key).orElse(null);
        } catch (RuntimeException failure) {
            return null;
        }
    }

    private static SettingKey parseSettingKey(String canonical) {
        if (canonical == null || canonical.isBlank()) return null;
        try {
            return SettingKey.parse(canonical);
        } catch (IllegalArgumentException failure) {
            return null;
        }
    }

    private static boolean isSelectableOwner(GuiOwner owner) {
        return owner != null && owner.kind() == GuiOwner.Kind.MODULE;
    }

    private static boolean isInteractive(Setting setting) {
        SettingAvailability availability = setting.availability();
        return availability.visible() && availability.blockingProblem() == null;
    }

    private void selectSettingOwner(SettingKey key) {
        searchFocused = false;
        selectedModuleId = key.owner().id();
    }

    private ModuleView moduleView(ModuleSnapshot module, boolean selected) {
        ModuleDescriptor descriptor = module.descriptor();
        GuiProblem unavailable = module.unavailableReason();
        return new ModuleView(module.id(), descriptor.displayName(), "module." + module.id(),
                descriptor.descriptionKey(), descriptor.categoryId(), descriptor.subcategoryKey(),
                module.enabled(), module.available(), unavailable == null ? null : unavailable.code(), selected,
                module.shownInModuleList(), SearchModulesUseCase.matchingAlias(descriptor, search));
    }

    private ModuleDetail moduleDetail(ModuleSnapshot module) {
        ModuleDescriptor descriptor = module.descriptor();
        List<SettingView> settings = new ArrayList<>();
        for (Setting setting : app.catalog.moduleSettings(module.id())) {
            SettingView view = settingView(setting);
            if (view != null) settings.add(view);
        }
        GuiProblem unavailable = module.unavailableReason();
        return new ModuleDetail(module.id(), descriptor.displayName(), "module." + module.id(),
                descriptor.descriptionKey(), module.enabled(), module.available(),
                unavailable == null ? null : unavailable.code(), List.copyOf(settings));
    }

    private SettingView settingView(Setting setting) {
        SettingAvailability availability = setting.availability();
        if (!availability.visible()) return null;
        GuiProblem blocking = availability.blockingProblem();
        boolean editable = blocking == null;
        String key = setting.key().canonical();
        String localId = setting.key().localId();
        String kind;
        String value = "";
        boolean selected = false;
        String action = null;
        double numericValue = 0.0;
        double min = 0.0;
        double max = 0.0;
        double step = 0.0;
        boolean integer = false;
        String decrementAction = null;
        String incrementAction = null;
        List<ChoiceOptionView> options = List.of();

        if (setting instanceof BooleanSetting bool) {
            kind = "boolean";
            selected = bool.value();
            value = bool.value() ? "on" : "off";
            if (editable) action = ACTION_SETTING_TOGGLE + key;
        } else if (setting instanceof NumberSetting number) {
            kind = "number";
            numericValue = number.value();
            integer = number.integer();
            min = number.range().min();
            max = number.range().max();
            step = numberStep(number);
            value = number.integer() ? Long.toString(Math.round(number.value()))
                    : numberText(localId, number.value(), localId.contains("_glass_") ? 4 : 2);
            if (editable) {
                decrementAction = ACTION_SETTING_STEP + key + ":-";
                incrementAction = ACTION_SETTING_STEP + key + ":+";
            }
        } else if (setting instanceof ChoiceSetting choice) {
            kind = "choice";
            value = choice.selectedId() == null ? "" : choice.selectedId();
            List<ChoiceOptionView> optionViews = new ArrayList<>();
            for (int i = 0; i < choice.options().size(); i++) {
                SettingOption option = choice.options().get(i);
                if (option == null || !option.visible()) continue;
                boolean selectedOption = option.id().equals(choice.selectedId());
                boolean optionEditable = editable && option.editable() && !selectedOption;
                String problem = option.refusal() != null ? option.refusal().code()
                        : (editable ? null : blocking.code());
                String optionAction = optionEditable ? ACTION_SETTING_CHOICE + i + ":" + key : null;
                String optionLabel = option.labelKey() == null || option.labelKey().isBlank()
                        ? humanize(option.id()) : option.labelKey();
                optionViews.add(new ChoiceOptionView(option.id(), optionLabel, option.labelKey(),
                        selectedOption, optionEditable, optionAction, problem));
            }
            options = List.copyOf(optionViews);
        } else if (setting instanceof TextSetting text) {
            kind = "text";
            value = text.value();
        } else if (setting instanceof FilePathSetting path) {
            kind = "file_path";
            value = path.value();
        } else if (setting instanceof TextListSetting list) {
            kind = "text_list";
            value = Integer.toString(list.values().size());
        } else if (setting instanceof ItemListSetting items) {
            kind = "item_list";
            value = Integer.toString(items.entries().size());
        } else if (setting instanceof ColorSetting color) {
            kind = "color";
            value = "#" + HEX8.toHexDigits(color.argb());
        } else if (setting instanceof ColorListSetting colors) {
            kind = "color_list";
            value = "";
        } else if (setting instanceof BindSetting bind) {
            kind = "bind";
            value = bind.serializedChord();
        } else if (setting instanceof OptionGroupSetting group) {
            kind = "option_group";
            value = selectedCount(group.options());
            options = group.options().stream().filter(SettingOptionState::visible)
                    .map(option -> new ChoiceOptionView(option.id(), humanize(option.id()), null,
                            option.selected(), blocking == null && option.editable(),
                            blocking == null && option.editable() ? "workspace:group:" + option.id() + ":" + key : null,
                            option.refusal() == null ? null : option.refusal().code())).toList();
        } else if (setting instanceof ProtocolHeuristicsSetting flags) {
            kind = "protocol_heuristics";
            value = selectedCount(flags.flags());
        } else if (setting instanceof CooldownRulesSetting rules) {
            kind = "cooldown_rules";
            value = "";
        } else {
            kind = setting.getClass().getSimpleName().replace("Setting", "").toLowerCase(Locale.ROOT);
            value = "";
        }
        return new SettingView(key, localId, humanize(localId), kind, value, editable, selected, action,
                blocking == null ? null : blocking.code(), numericValue, min, max, step, integer,
                setting instanceof ColorSetting c && c.alphaAllowed(),
                setting instanceof ColorSetting c && c.rainbow(), decrementAction, incrementAction, options);
    }

    private static double numberStep(NumberSetting number) {
        if (number.integer()) return 1.0;
        double span = number.range().max() - number.range().min();
        if (span < 1.0) return span / 1000.0;
        if (span <= 2.0) return 0.05;
        if (span <= 10.0) return 0.1;
        return 0.25;
    }

    private static String selectedCount(List<SettingOptionState> options) {
        int selected = 0;
        for (SettingOptionState option : options) {
            if (option.selected()) selected++;
        }
        return selected + "/" + options.size();
    }

    private String numberText(String localId, double value, int decimals) {
        long bits = Double.doubleToLongBits(value);
        NumberText cached = numberTexts.get(localId);
        if (cached != null && cached.bits() == bits && cached.decimals() == decimals) return cached.text();
        String text = String.format(Locale.ROOT, decimals == 4 ? "%.4f" : "%.2f", value);
        if (numberTexts.size() > 512) numberTexts.clear();
        numberTexts.put(localId, new NumberText(bits, decimals, text));
        return text;
    }

    private String humanize(String value) {
        if (value == null) return "";
        String cached = humanized.get(value);
        if (cached != null) return cached;
        String text = value.replace('_', ' ').replace('-', ' ').trim();
        String result = text.isEmpty() ? "" : Character.toUpperCase(text.charAt(0)) + text.substring(1);
        if (humanized.size() > 1024) humanized.clear();
        humanized.put(value, result);
        return result;
    }

    private void applyReceipt(EditReceipt receipt, String appliedKey, String detail) {
        if (receipt == null) {
            setRejected("gui.edit.null_receipt");
            return;
        }
        if (receipt.outcome() == EditOutcome.APPLIED) {
            statusKey = appliedKey;
            statusDetail = detail == null ? "" : detail;
            return;
        }
        if (receipt.outcome() == EditOutcome.UNCHANGED) {
            statusKey = null;
            statusDetail = null;
            return;
        }
        statusKey = STATUS_REJECTED;
        statusDetail = receipt.problem() != null ? receipt.problem().code() : receipt.outcome().name().toLowerCase(Locale.ROOT);
    }

    private void setRejected(String problemCode) {
        statusKey = STATUS_REJECTED;
        statusDetail = problemCode == null ? "" : problemCode;
    }

    private void clearStatus() {
        statusKey = null;
        statusDetail = null;
    }
}
