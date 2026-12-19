/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module;

import combatant.client.addon.ModuleExtensionManager;
import combatant.client.config.*;
import combatant.client.config.model.MutationResult;
import combatant.client.config.model.Reason;
import combatant.client.util.combat.protocol.CombatProtocolHeuristicSource;
import combatant.client.config.values.*;
import combatant.client.input.CombatantInput;
import combatant.client.runtime.RuntimeGate;
import combatant.client.runtime.error.ErrorHandler;
import combatant.client.runtime.error.FailureIsolation;
import combatant.client.util.logging.DebugLog;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.*;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.locale.Language;

public abstract class Module implements ConfigObject, ConfigNameProvider, SettingOwner, ConfigValueAliasProvider, SettingDefProvider {

    private static final String SETTING_SHOW_IN_MODULE_LIST = "show_in_module_list";
    private static final String LEGACY_SETTING_SHOW_IN_ACTIVE_MODULES = "show_in_active_modules";
    private final String name;
    private final String displayName;
    private final List<String> aliases;
    private final String description;
    private final ModuleCategory category;
    private final ModuleSubcategory subcategory;
    private final String subcategoryId;
    private final BooleanValue enabledValue;
    private final EnumValue<ModuleActivationSource> activationSourceValue =
            new EnumValue<>("activation_source", ModuleActivationSource.NONE, ModuleActivationSource.class);
    private final BooleanValue moduleListVisibleValue = new BooleanValue(SETTING_SHOW_IN_MODULE_LIST, true);
    private final List<SettingDef> declaredSettingDefs = new ArrayList<>();
    private final Map<ConfigValue<?>, SettingDef> declaredSettingDefsByValue = new IdentityHashMap<>();
    private List<SettingDef> settingDefsCache;
    private List<ConfigValue<?>> configValuesCache;
    private final Map<Object, List<SettingDef>> extensionSettingsByOwner = new IdentityHashMap<>();
    private long declarationRevision;
    protected final ActionBind toggleBind;
    private final Map<String, ActionBind> actions = new LinkedHashMap<>();
    private final List<ModuleAction> actionRows = new ArrayList<>();
    private final List<ActionBind> ownedActionBinds = new ArrayList<>();
    private volatile boolean enabled;
    private boolean failureCleanupAttempted;
    private boolean failureCleanupInProgress;
    private boolean transitionInProgress;
    private ModuleActivationSource activationSource = ModuleActivationSource.NONE;

    protected Module() {
        ModuleInfo info = getClass().getAnnotation(ModuleInfo.class);
        if (info == null) {
            throw new IllegalStateException(getClass().getName() + " must be annotated with @ModuleInfo");
        }

        this.name = info.id().toLowerCase(Locale.ROOT);
        this.displayName = info.displayName();
        this.aliases = normalizeAliases(info.aliases());
        this.description = info.description();
        this.category = info.category();
        this.subcategory = info.subcategory();
        this.subcategoryId = info.subcategoryId() == null ? "" : info.subcategoryId().trim();
        this.enabledValue = new BooleanValue("enabled", info.enabledByDefault());
        this.enabledValue.attachOwner(this);
        this.activationSourceValue.attachOwner(this);
        this.moduleListVisibleValue.attachOwner(this);
        this.toggleBind = new ActionBind(new KeyBindValue("bind", "NONE"), BindMode.PRESS)
                .withExecutionPolicy(this instanceof RuntimeControlModule
                        ? ActionBind.ExecutionPolicy.RUNTIME_CONTROL
                        : ActionBind.ExecutionPolicy.NORMAL);
        this.toggleBind.value().attachOwner(this);
        this.ownedActionBinds.add(this.toggleBind);
        this.toggleBind.attach(CombatantInput.bindings(), this.name);
    }

    private static List<String> normalizeAliases(String[] aliases) {
        if (aliases == null || aliases.length == 0) return List.of();

        List<String> out = new ArrayList<>(aliases.length);
        for (String alias : aliases) {
            if (alias == null || alias.isBlank()) continue;
            out.add(alias.trim());
        }
        return List.copyOf(out);
    }

    private static String stripOwnerPrefix(String value, String owner) {
        if (value == null || value.isBlank() || owner == null || owner.isBlank()) return value;

        String normalizedOwner = normalizePrefix(owner);
        String lowerValue = value.toLowerCase(java.util.Locale.ROOT);
        if (!lowerValue.startsWith(normalizedOwner)) return value;

        String tail = value.substring(normalizedOwner.length());
        if (tail.isEmpty()) return value;

        char first = tail.charAt(0);
        if (first == '_' || first == '-' || first == '.') {
            tail = tail.substring(1);
        } else if (!Character.isUpperCase(first)) {
            return value;
        }

        return camelToSnake(tail);
    }

    private static String normalizePrefix(String value) {
        StringBuilder out = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = Character.toLowerCase(value.charAt(i));
            if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')) {
                out.append(c);
            }
        }
        return out.toString();
    }

    private static String camelToSnake(String value) {
        if (value == null || value.isEmpty()) return value;

        StringBuilder out = new StringBuilder(value.length() + 4);
        char previous = 0;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '-' || c == '.' || c == ' ') {
                c = '_';
            }
            if (c == '_') {
                if (!out.isEmpty() && out.charAt(out.length() - 1) != '_') {
                    out.append('_');
                }
                previous = '_';
                continue;
            }
            if (Character.isUpperCase(c) && i > 0 && previous != '_' && !Character.isUpperCase(previous)) {
                out.append('_');
            }
            out.append(Character.toLowerCase(c));
            previous = c;
        }
        return out.toString();
    }

    private static ModuleActivationSource normalizeActivationSource(boolean state, ModuleActivationSource source) {
        if (!state) return ModuleActivationSource.NONE;
        return source == null || source == ModuleActivationSource.NONE ? ModuleActivationSource.INTERNAL : source;
    }

    /**
     * Must be called after subclass construction completes so that its fields are initialized
     * before settings are added. ModuleAutoLoader calls this automatically.
     */
    public final void postInit() {
        scanAnnotatedSettings();
        SettingDef.applyI18nAnnotations(this, declaredSettingDefs);
        ModuleManager.register(this);
    }

    private record PendingAnnotatedSetting(
            ConfigValue<?> value,
            SettingDef def,
            ActionBind actionBind,
            String bindingId
    ) {
    }

    private void scanAnnotatedSettings() {
        List<Class<?>> hierarchy = new ArrayList<>();
        for (Class<?> c = getClass(); c != null && c != Module.class && c != Object.class; c = c.getSuperclass()) {
            hierarchy.add(c);
        }
        Collections.reverse(hierarchy);

        Set<String> seenSettingIds = new LinkedHashSet<>();
        for (SettingDef existing : declaredSettingDefs) {
            seenSettingIds.add(existing.id());
        }

        Set<String> seenPersistedKeys = new LinkedHashSet<>();
        seenPersistedKeys.add(enabledValue.getName());
        seenPersistedKeys.add(activationSourceValue.getName());
        seenPersistedKeys.add("show_in_module_list");
        seenPersistedKeys.add(toggleBind.value().getName());
        for (SettingDef existing : declaredSettingDefs) {
            if (existing.value() != null && existing.value().getName() != null) {
                seenPersistedKeys.add(existing.value().getName());
            }
        }

        Set<String> seenActionIds = new LinkedHashSet<>();
        seenActionIds.add(toggleBind.bindingId());
        for (ActionBind existing : actions.values()) {
            if (existing != null) seenActionIds.add(existing.bindingId());
        }

        // Phase 1: validate every annotated field without mutating module or registry state.
        List<PendingAnnotatedSetting> pending = new ArrayList<>();
        for (Class<?> c : hierarchy) {
            for (Field field : c.getDeclaredFields()) {
                if (field.isSynthetic() || Modifier.isStatic(field.getModifiers())) continue;
                SettingId settingId = field.getAnnotation(SettingId.class);
                BindSetting bind = field.getAnnotation(BindSetting.class);
                if (settingId == null && bind == null) continue;
                boolean supportedType = ConfigValue.class.isAssignableFrom(field.getType())
                        || ActionBind.class.isAssignableFrom(field.getType());
                if (!supportedType) {
                    throw new IllegalStateException("@" + (settingId != null ? "SettingId" : "BindSetting") + " field must be a ConfigValue or ActionBind: " + field);
                }
                field.setAccessible(true);
                Object raw;
                try {
                    raw = field.get(this);
                } catch (IllegalAccessException e) {
                    throw new IllegalStateException("Cannot read annotated setting field: " + field, e);
                }
                if (raw == null) {
                    throw new IllegalStateException("Annotated setting field is null: " + field);
                }
                ActionBind actionBind = null;
                String bindingId = null;
                ConfigValue<?> value;
                if (raw instanceof ActionBind ab) {
                    if (bind == null) {
                        throw new IllegalStateException("@BindSetting required for ActionBind field: " + field);
                    }
                    actionBind = ab;
                    value = ab.value();
                    bindingId = name() + ":" + value.getName();
                } else {
                    value = (ConfigValue<?>) raw;
                }
                if (declaredSettingDefsByValue.containsKey(value)) continue;
                String configName = value.getName();
                if (configName == null || configName.isBlank()) {
                    throw new IllegalStateException("Annotated setting has blank config name: " + field);
                }
                if (!seenPersistedKeys.add(configName)) {
                    throw new IllegalStateException("Duplicate persisted key '" + configName + "' from field: " + field);
                }
                String id = settingId != null && !settingId.value().isBlank()
                        ? settingId.value() : settingIdFromConfigName(configName);
                if (id == null || id.isBlank()) {
                    throw new IllegalStateException("Annotated setting has blank setting id: " + field);
                }
                if (!seenSettingIds.add(id)) {
                    throw new IllegalStateException("Duplicate setting id '" + id + "' from field: " + field);
                }
                if (actionBind != null && !seenActionIds.add(bindingId)) {
                    throw new IllegalStateException("Duplicate action identity '" + bindingId + "' from field: " + field);
                }
                SettingDef def;
                if (bind != null) {
                    if (!(value instanceof KeyBindValue keyBind)) {
                        throw new IllegalStateException("@BindSetting field must be a KeyBindValue: " + field);
                    }
                    BindMode mode = actionBind != null ? actionBind.mode() : bind.mode();
                    def = SettingDef.bind(id, keyBind, mode);
                } else {
                    def = SettingDef.infer(id, value);
                    if (def == null) {
                        throw new IllegalStateException("No SettingDef kind inferred for field: " + field + " (" + value.getClass().getName() + ")");
                    }
                }
                pending.add(new PendingAnnotatedSetting(value, def, actionBind, bindingId));
            }
        }

        // Phase 2: attach all ActionBinds with full rollback on collision/failure, then publish.
        List<ActionBind> attachedInBatch = new ArrayList<>();
        try {
            for (PendingAnnotatedSetting p : pending) {
                if (p.actionBind() == null) continue;
                if (!p.actionBind().hasExecutionGate()) {
                    p.actionBind().withExecutionGate(this::isEnabled);
                }
                MutationResult res = p.actionBind().attach(CombatantInput.bindings(), p.bindingId());
                if (res.isRejected()) {
                    throw new IllegalStateException("Failed to attach ActionBind '" + p.bindingId() + "': " + res.reason());
                }
                if (res.isApplied()) {
                    attachedInBatch.add(p.actionBind());
                }
            }
        } catch (RuntimeException ex) {
            for (ActionBind ab : attachedInBatch) {
                ab.detach();
            }
            throw ex;
        }

        for (PendingAnnotatedSetting p : pending) {
            declare(p.value(), p.def());
            if (p.actionBind() != null) {
                actions.putIfAbsent(p.actionBind().actionId(), p.actionBind());
                if (!ownedActionBinds.contains(p.actionBind())) ownedActionBinds.add(p.actionBind());
            }
        }
    }

    protected final BooleanValue bool(String configName, boolean def) {
        return bool(configName, settingIdFromConfigName(configName), def);
    }

    protected final BooleanValue bool(String configName, String settingId, boolean def) {
        BooleanValue value = new BooleanValue(configName, def);
        declare(value, SettingDef.bool(settingId, value));
        return value;
    }

    protected final NumberValue<Integer> num(String configName, int def, int min, int max) {
        return num(configName, settingIdFromConfigName(configName), def, min, max);
    }

    protected final NumberValue<Integer> num(String configName, String settingId, int def, int min, int max) {
        NumberValue<Integer> value = new NumberValue<>(configName, def, min, max);
        declare(value, SettingDef.number(settingId, value));
        return value;
    }

    protected final NumberValue<Long> num(String configName, long def, long min, long max) {
        return num(configName, settingIdFromConfigName(configName), def, min, max);
    }

    protected final NumberValue<Long> num(String configName, String settingId, long def, long min, long max) {
        NumberValue<Long> value = new NumberValue<>(configName, def, min, max);
        declare(value, SettingDef.number(settingId, value));
        return value;
    }

    protected final NumberValue<Float> num(String configName, float def, float min, float max) {
        return num(configName, settingIdFromConfigName(configName), def, min, max);
    }

    protected final NumberValue<Float> num(String configName, String settingId, float def, float min, float max) {
        NumberValue<Float> value = new NumberValue<>(configName, def, min, max);
        declare(value, SettingDef.number(settingId, value));
        return value;
    }

    protected final NumberValue<Double> num(String configName, double def, double min, double max) {
        return num(configName, settingIdFromConfigName(configName), def, min, max);
    }

    protected final NumberValue<Double> num(String configName, String settingId, double def, double min, double max) {
        NumberValue<Double> value = new NumberValue<>(configName, def, min, max);
        declare(value, SettingDef.number(settingId, value));
        return value;
    }

    protected final ModeValue mode(String configName, String def, String... options) {
        return modeSetting(configName, settingIdFromConfigName(configName), def, options);
    }

    protected final ModeValue modeSetting(String configName, String settingId, String def, String... options) {
        ModeValue value = new ModeValue(configName, def, options);
        declare(value, SettingDef.mode(settingId, value));
        return value;
    }

    protected final <E extends Enum<E>> EnumValue<E> enumMode(String configName, E def) {
        return enumSetting(configName, settingIdFromConfigName(configName), def);
    }

    protected final <E extends Enum<E>> EnumValue<E> enumSetting(String configName, String settingId, E def) {
        Class<E> enumClass = def.getDeclaringClass();
        EnumValue<E> value = new EnumValue<>(configName, def, enumClass);
        declare(value, SettingDef.mode(settingId, value));
        return value;
    }

    @SafeVarargs
    protected final <E extends Enum<E>> EnumValue<E> enumMode(String configName, E def, E... options) {
        return enumSetting(configName, settingIdFromConfigName(configName), def, options);
    }

    @SafeVarargs
    protected final <E extends Enum<E>> EnumValue<E> enumSetting(String configName, String settingId, E def, E... options) {
        EnumValue<E> value = new EnumValue<>(configName, def, options);
        declare(value, SettingDef.mode(settingId, value));
        return value;
    }

    protected final RGBAColorValue color(String configName, String defHex) {
        return color(configName, settingIdFromConfigName(configName), defHex);
    }

    protected final RGBAColorValue color(String configName, String settingId, String defHex) {
        RGBAColorValue value = new RGBAColorValue(configName, defHex);
        declare(value, SettingDef.color(settingId, value));
        return value;
    }

    protected final RGBColorValue colorNoAlpha(String configName, String defHex) {
        return colorNoAlpha(configName, settingIdFromConfigName(configName), defHex);
    }

    protected final RGBColorValue colorNoAlpha(String configName, String settingId, String defHex) {
        RGBColorValue value = new RGBColorValue(configName, defHex);
        declare(value, SettingDef.colorNoAlpha(settingId, value));
        return value;
    }

    protected final StringValue text(String configName, String def) {
        return text(configName, settingIdFromConfigName(configName), def);
    }

    protected final StringValue text(String configName, String settingId, String def) {
        StringValue value = new StringValue(configName, def);
        declare(value, SettingDef.text(settingId, value));
        return value;
    }

    protected final SetValue textList(String configName) {
        return textList(configName, settingIdFromConfigName(configName), PickerMode.ALL);
    }

    protected final SetValue textList(String configName, PickerMode pickerMode) {
        return textList(configName, settingIdFromConfigName(configName), pickerMode);
    }

    protected final SetValue textList(String configName, String settingId, PickerMode pickerMode) {
        SetValue value = new SetValue(configName);
        declare(value, SettingDef.textList(settingId, value, pickerMode));
        return value;
    }

    protected final SetValue textList(String configName, String settingId, PickerMode pickerMode, Set<String> defaults) {
        SetValue value = new SetValue(configName, defaults);
        declare(value, SettingDef.textList(settingId, value, pickerMode));
        return value;
    }

    protected final ItemIdSetValue itemList(String configName) {
        return itemList(configName, settingIdFromConfigName(configName), PickerMode.ITEMS);
    }
    protected final ItemIdSetValue itemList(String configName, java.util.Set<String> defaults) {
        return itemList(configName, settingIdFromConfigName(configName), PickerMode.ITEMS, defaults);
    }

    protected final ItemIdSetValue itemList(String configName, PickerMode pickerMode) {
        return itemList(configName, settingIdFromConfigName(configName), pickerMode);
    }

    protected final ItemIdSetValue itemList(String configName, String settingId, PickerMode pickerMode) {
        ItemIdSetValue value = new ItemIdSetValue(configName);
        declare(value, SettingDef.textList(settingId, value, pickerMode));
        return value;
    }
    protected final ItemIdSetValue itemList(String configName, String settingId, PickerMode pickerMode, java.util.Set<String> defaults) {
        ItemIdSetValue value = new ItemIdSetValue(configName, defaults);
        declare(value, SettingDef.textList(settingId, value, pickerMode));
        return value;
    }

    /**
     * Block/item id list where each entry has its own colour. Entries without an explicit colour use {@code defaultColor}
     * (the module's global colour setting); old plain id lists load with that default.
     */
    protected final ColorListValue colorList(String configName, String settingId, PickerMode pickerMode,
                                             java.util.Set<String> defaults, ColorValue defaultColor) {
        ColorListValue value = new ColorListValue(configName, defaults, defaultColor);
        declare(value, SettingDef.colorList(settingId, value, pickerMode));
        return value;
    }

    protected final BooleanGroupValue group(String configName, List<BooleanGroupValue.Member> members) {
        return group(configName, settingIdFromConfigName(configName), members);
    }

    protected final BooleanGroupValue group(String configName, String settingId, List<BooleanGroupValue.Member> members) {
        BooleanGroupValue value = new BooleanGroupValue(configName, members);
        declare(value, SettingDef.group(settingId, value));
        return value;
    }

    protected final <F extends FlagSetValue.Flag> FlagSetValue<F> flagGroup(String configName, List<F> members) {
        return flagGroup(configName, settingIdFromConfigName(configName), members);
    }

    protected final <F extends FlagSetValue.Flag> FlagSetValue<F> flagGroup(String configName, String settingId, List<F> members) {
        FlagSetValue<F> value = new FlagSetValue<F>(configName, members);
        declare(value, SettingDef.group(settingId, value));
        return value;
    }

    protected final TargetFilterValue targetFilters(String configName, String settingId, boolean fixedPlayersOnly) {
        return targetFilters(configName, settingId, TargetFilterValue.builder(fixedPlayersOnly));
    }

    protected final TargetFilterValue targetFilters(String configName, String settingId,
            TargetFilterValue.Builder defaults) {
        TargetFilterValue value = defaults.build(configName);
        declare(value, SettingDef.group(settingId, value).common("target"));
        return value;
    }

    protected final TargetFilterValue targetFilters(String configName, boolean fixedPlayersOnly) {
        return targetFilters(configName, settingIdFromConfigName(configName), fixedPlayersOnly);
    }

    protected final ActionBind bind(String configName, String def, BindMode mode) {
        return bind(configName, settingIdFromConfigName(configName), def, mode);
    }

    protected final ActionBind bind(String configName, String settingId, String def, BindMode mode) {
        KeyBindValue value = new KeyBindValue(configName, def);
        value.attachOwner(this);
        ActionBind bind = newModuleActionBind(value, mode);
        bind.attach(CombatantInput.bindings(), name() + ":" + configName);
        ownedActionBinds.add(bind);
        declare(value, SettingDef.bind(settingId, value, mode));
        return bind;
    }

    private ActionBind newModuleActionBind(KeyBindValue key, BindMode mode) {
        return new ActionBind(key, mode, this::isEnabled)
                .withExecutionPolicy(this instanceof RuntimeControlModule
                        ? ActionBind.ExecutionPolicy.RUNTIME_CONTROL
                        : ActionBind.ExecutionPolicy.NORMAL);
    }

    protected final FlagSetValue<CombatProtocolHeuristicSource> protocolHeuristics(String configName, String settingId) {
        FlagSetValue<CombatProtocolHeuristicSource> value =
                new FlagSetValue<CombatProtocolHeuristicSource>(configName, List.of(CombatProtocolHeuristicSource.values()));
        declare(value, SettingDef.protocolHeuristics(settingId, value));
        return value;
    }

    protected final FlagSetValue<CombatProtocolHeuristicSource> protocolHeuristics(String configName) {
        return protocolHeuristics(configName, settingIdFromConfigName(configName));
    }

    protected final <V extends ConfigValue<?>> V visibleWhen(V value, Supplier<Boolean> supplier) {
        SettingDef def = declaredSettingDefsByValue.get(value);
        if (def != null) {
            def.visibleWhen(supplier);
        }
        return value;
    }

    protected final <V extends ConfigValue<?>> V unavailableWhen(V value, Supplier<Boolean> supplier, String reason) {
        SettingDef def = declaredSettingDefsByValue.get(value);
        if (def != null) {
            def.unavailableWhen(supplier, reason);
        }
        return value;
    }

    protected final <V extends ConfigValue<?>> V unavailableWhen(V value, Supplier<Boolean> supplier, Supplier<String> reason) {
        SettingDef def = declaredSettingDefsByValue.get(value);
        if (def != null) {
            def.unavailableWhen(supplier, reason);
        }
        return value;
    }

    private void declare(ConfigValue<?> value, SettingDef def) {
        if (value != null && value.owner() == null) {
            value.attachOwner(this);
        }
        declaredSettingDefs.add(def);
        declaredSettingDefsByValue.put(value, def);
        configValuesCache = null;
        settingDefsCache = null;
        declarationRevision++;
    }

    protected final SettingDef setting(SettingDef def) {
        if (def != null && def.value() != null) {
            declare(def.value(), def);
        }
        return def;
    }

    public final boolean addExtensionSetting(Object owner, SettingDef def) {
        if (owner == null || def == null || def.value() == null) return false;
        if (declaredSettingDefsByValue.containsKey(def.value())) return false;
        declare(def.value(), def);
        extensionSettingsByOwner.computeIfAbsent(owner, ignored -> new ArrayList<>()).add(def);
        return true;
    }

    /** Removes and disposes extension declarations owned by one registration transaction or owner. */
    public final int removeExtensionSettings(Object owner) {
        if (owner == null) return 0;
        List<SettingDef> defs = extensionSettingsByOwner.remove(owner);
        if (defs == null || defs.isEmpty()) return 0;
        int removed = 0;
        for (SettingDef def : defs) {
            if (!declaredSettingDefs.remove(def)) continue;
            declaredSettingDefsByValue.remove(def.value(), def);
            ConfigValue<?> value = def.value();
            if (value != null && value.owner() == this) {
                value.dispose();
            }
            removed++;
        }
        if (removed > 0) {
            configValuesCache = null;
            settingDefsCache = null;
            declarationRevision++;
        }
        return removed;
    }

    @Override
    public List<SettingDef> getSettingDefs() {
        if (settingDefsCache == null) {
            settingDefsCache = List.copyOf(declaredSettingDefs);
        }
        return settingDefsCache;
    }

    /** Increments whenever a declaration row can change. Presentation caches use it to invalidate. */
    public long declarationRevision() {
        return declarationRevision;
    }

    public List<ModuleAction> getActionRows() {
        return List.copyOf(actionRows);
    }

    protected final String settingIdFromConfigName(String configName) {
        if (configName == null || configName.isBlank()) return configName;

        String tail = stripOwnerPrefix(configName, name());
        tail = stripOwnerPrefix(tail, getClass().getSimpleName());
        return tail;
    }

    @Override
    public List<String> getLegacyValueNames(String currentValueName) {
        if (SETTING_SHOW_IN_MODULE_LIST.equals(currentValueName)) {
            return List.of(LEGACY_SETTING_SHOW_IN_ACTIVE_MODULES);
        }
        return List.of();
    }

    public ConfigValue<?> getConfigValue(String configName) {
        if (configName == null || configName.isBlank()) return null;
        for (ConfigValue<?> value : getConfigValues()) {
            if (value != null && configName.equals(value.getName())) {
                return value;
            }
        }
        return null;
    }

    public Collection<ActionBind> getActionBinds() {
        return Collections.unmodifiableCollection(actions.values());
    }

    public ActionBind toggleBind() {
        return toggleBind;
    }

    private void discardPendingActions() {
        for (ActionBind bind : ownedActionBinds) {
            bind.discardPending();
        }
    }

    /** Permanent owner removal: release owned registrations, subscriptions and failure records. */
    final void releaseOwnerResources() {
        try { ModuleExtensionManager.unregisterModule(this); }
        catch (RuntimeException ignored) { }
        for (ActionBind bind : ownedActionBinds) {
            try { bind.detach(); }
            catch (RuntimeException ignored) { }
        }
        for (ConfigValue<?> value : getConfigValues()) {
            try { value.dispose(); }
            catch (RuntimeException ignored) { }
        }
        extensionSettingsByOwner.clear();
    }

    protected final ActionBind action(String name, String defaultKey, BindMode mode) {
        return action(name, new KeyBindValue(name, defaultKey), mode);
    }

    /** Reuses an existing config key; the returned bind owns registry sync. */
    protected final ActionBind action(String name, KeyBindValue key, BindMode mode) {
        if (key.owner() == null) key.attachOwner(this);
        ActionBind bind = newModuleActionBind(key, mode);
        bind.attach(CombatantInput.bindings(), name() + ":" + key.getName());
        actions.put(name, bind);
        actionRows.add(new ModuleAction(name, bind));
        ownedActionBinds.add(bind);
        declarationRevision++;
        return bind;
    }

    protected final ActionBind action(String name, String defaultKey) {
        return action(name, defaultKey, BindMode.PRESS);
    }

    public void setDefaultBind(String keyName) {
        try {
            toggleBind.set(combatant.client.input.InputKeyCatalog.parseValidChord(keyName));
        } catch (IllegalArgumentException ignored) {
        }
    }

    public boolean isShownInModuleList() {
        return moduleListVisibleValue.get();
    }

    public void setShownInModuleList(boolean value) {
        if (moduleListVisibleValue.get() == value) return;
        moduleListVisibleValue.set(value);
        try {
            ConfigSerializer.requestSave(this);
        } catch (Throwable ignored) {
        }
    }

    public void toggleShownInModuleList() {
        setShownInModuleList(!moduleListVisibleValue.get());
    }

    public boolean isEnabled() {
        return enabled && ErrorHandler.canRun(this);
    }

    protected String getUnavailableReason() {
        return "";
    }

    public final boolean isAvailable() {
        return getAvailabilityReason().isEmpty() && ErrorHandler.canRun(this);
    }

    public final String getAvailabilityReason() {
        if (ErrorHandler.blocked(this)) return I18n.get("combatant.error.module.blocked");
        try {
            String reason = getUnavailableReason();
            return reason == null ? "" : reason.trim();
        } catch (RuntimeException e) {
            FailureIsolation.reportModule(this, "availability", e);
            return "Module failed.";
        }
    }

    public final MutationResult setEnabled(boolean state) {
        return setEnabled(state, ModuleActivationSource.MANUAL);
    }

    public ModuleActivationSource getActivationSource() {
        return activationSource;
    }

    public boolean isEnabledFromKeybind() {
        return isEnabled() && activationSource == ModuleActivationSource.KEYBIND;
    }

    public String name() {
        return name;
    }

    @Override
    public String getConfigName() {
        return name();
    }

    private record DisplayNameCache(Language language, String name, String value) {
    }

    private volatile DisplayNameCache displayNameCache;

    public String getDisplayName() {
        Language language = Language.getInstance();
        String name = name();
        DisplayNameCache cache = displayNameCache;
        if (cache != null && cache.language == language && Objects.equals(cache.name, name)) {
            return cache.value;
        }
        String value = translateFirst(displayName, "module." + name, "module." + name + ".name");
        displayNameCache = new DisplayNameCache(language, name, value);
        return value;
    }

    public List<String> getAliases() {
        return aliases;
    }

    public String getDescription() {
        if (description == null || description.isBlank()) return "";
        String translated = I18n.get(description);
        return translated.equals(description) ? "" : translated;
    }

    public ModuleCategory getCategory() {
        return category;
    }

    /** Whether the ClickGUI Modules tab lists this module; see {@link ModuleInfo#listed()}. */
    public boolean isListedInModulesTab() {
        ModuleInfo info = getClass().getAnnotation(ModuleInfo.class);
        return info == null || info.listed();
    }

    public ModuleSubcategory getSubcategory() {
        return subcategory;
    }

    public ModuleSubcategory getEffectiveSubcategory() {
        return ModuleSubcategory.effective(category, subcategory);
    }

    /** Addon-local custom subcategory id declared through {@link ModuleInfo#subcategoryId()}. */
    public String getSubcategoryId() {
        return subcategoryId;
    }

    private static String translateFirst(String fallback, String... keys) {
        for (String key : keys) {
            if (key == null || key.isBlank()) continue;
            String translated = I18n.get(key);
            if (!translated.equals(key)) {
                return translated;
            }
        }
        return fallback == null ? "" : fallback;
    }

    public final MutationResult toggle() {
        return toggle(ModuleActivationSource.MANUAL);
    }

    public final MutationResult toggle(ModuleActivationSource source) {
        return setEnabled(!enabled, source);
    }

    public final MutationResult setEnabled(boolean state, ModuleActivationSource source) {
        return transition(state, source, true);
    }

    private MutationResult transition(boolean state, ModuleActivationSource source, boolean persist) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && !mc.isSameThread()) {
            return MutationResult.prohibited(Reason.of("module.transition_off_thread"));
        }
        if (state && !ErrorHandler.canRun(this)) {
            return MutationResult.prohibited(Reason.of("module.blocked"));
        }
        if (persist && state && !RuntimeGate.canRunModules() && !(this instanceof RuntimeControlModule)) {
            return MutationResult.prohibited(Reason.of("module.runtime_unavailable"));
        }
        ModuleActivationSource normalized = normalizeActivationSource(state, source);
        if (enabled == state) {
            if (!persist) return MutationResult.unchanged();
            if (!state) discardPendingActions();
            if (activationSource == normalized
                    && enabledValue.get() == enabled
                    && activationSourceValue.get() == activationSource) {
                return MutationResult.unchanged();
            }
            activationSource = normalized;
            enabledValue.set(enabled);
            activationSourceValue.set(activationSource);
            saveConfig();
            return MutationResult.applied();
        }
        if (transitionInProgress) {
            return MutationResult.prohibited(Reason.of("module.transition_reentrant"));
        }
        transitionInProgress = true;
        ModuleActivationSource previousSource = activationSource;
        try {
            if (state) {
                if (!ModuleExtensionManager.beforeEnable(this)) {
                    return MutationResult.prohibited(Reason.of("module.enable_vetoed"));
                }
            } else {
                if (!ModuleExtensionManager.beforeDisable(this)) {
                    return MutationResult.prohibited(Reason.of("module.disable_vetoed"));
                }
            }
            discardPendingActions();
            enabled = state;
            if (persist) activationSource = normalized;
            if (state) {
                failureCleanupAttempted = false;
                onEnable();
                if (!ErrorHandler.canRun(this)) {
                    enabled = false;
                    activationSource = previousSource;
                    return MutationResult.failed(Reason.of("module.enable_failed"), currentIncidentId());
                }
                ModuleExtensionManager.afterEnable(this);
            } else {
                failureCleanupAttempted = true;
                onDisable();
                ModuleExtensionManager.afterDisable(this);
            }
        } catch (RuntimeException e) {
            if (state) {
                enabled = false;
                activationSource = previousSource;
                FailureIsolation.reportModule(this, "enable", e, false);
                return MutationResult.failed(Reason.of("module.lifecycle_failed", "enable"), currentIncidentId());
            }
            enabled = false;
            FailureIsolation.reportModule(this, "disable", e, true);
            return MutationResult.failed(Reason.of("module.disable_cleanup_failed"), currentIncidentId());
        } finally {
            transitionInProgress = false;
        }
        if (!ErrorHandler.canRun(this)) {
            if (state) {
                enabled = false;
                activationSource = previousSource;
            }
            return MutationResult.failed(Reason.of("module.transition_failed"), currentIncidentId());
        }
        ModuleManager.notifyListeners(this, enabled);
        if (persist) {
            enabledValue.set(enabled);
            activationSourceValue.set(activationSource);
            saveConfig();
        }
        return MutationResult.applied();
    }

    private String currentIncidentId() {
        var failure = ErrorHandler.failure(this);
        return failure == null ? null : String.valueOf(failure.id());
    }

    /** Internal lifecycle state, not the public error-gated enabled state. */
    public final boolean isLifecycleEnabled() { return enabled; }

    /** Fault cleanup bypasses extension vetoes and never persists an involuntary disable. */
    public final void quarantineAfterFailure() {
        if (failureCleanupInProgress) return;
        boolean wasEnabled = enabled;
        discardPendingActions();
        enabled = false;
        activationSource = ModuleActivationSource.NONE;
        if (!wasEnabled || failureCleanupAttempted) {
            if (wasEnabled) ModuleManager.notifyListeners(this, false);
            return;
        }
        failureCleanupAttempted = true;
        failureCleanupInProgress = true;
        try {
            onDisable();
            ModuleExtensionManager.afterDisable(this);
        } finally {
            failureCleanupInProgress = false;
            ModuleManager.notifyListeners(this, false);
        }
    }

    /** Called only by ErrorHandler during an explicit, client-thread recovery transaction. */
    public final boolean recoverAfterFailure() {
        if (!ErrorHandler.isRecovering(this)) return false;
        if (enabled) return true;
        setRuntimeEnabledTransient(true);
        return enabled && ErrorHandler.canRun(this);
    }

    final MutationResult setRuntimeEnabledTransient(boolean state) {
        return transition(state, ModuleActivationSource.NONE, false);
    }

    public void onTick() {
    }

    public void onFrame(float tickDelta) {
    }


    public void onEnable() {
    }

    public void onDisable() {
    }

    @Override
    public List<ConfigValue<?>> getConfigValues() {
        if (configValuesCache != null) return configValuesCache;
        Map<String, ConfigValue<?>> map = new LinkedHashMap<>();

        map.put(enabledValue.getName(), enabledValue);
        map.put(activationSourceValue.getName(), activationSourceValue);
        map.put(moduleListVisibleValue.getName(), moduleListVisibleValue);

        ConfigValue<?> keyBind = toggleBind.value();
        if (keyBind != null) {
            map.put(keyBind.getName(), keyBind);
        }
        for (ActionBind action : actions.values()) {
            ConfigValue<?> v = action.value();
            if (ownedByModule(v)) {
                map.put(v.getName(), v);
            }
        }
        for (SettingDef def : declaredSettingDefs) {
            ConfigValue<?> v = def.value();
            if (ownedByModule(v)) {
                map.put(v.getName(), v);
            }
        }

        configValuesCache = Collections.unmodifiableList(new ArrayList<>(map.values()));
        return configValuesCache;
    }

    private boolean ownedByModule(ConfigValue<?> value) {
        return value != null && value.owner() == this;
    }

    /** Applies settings stored in the older map-based configuration representation. */
    public void applyLegacySettings(Object json) {
        if (json == null) return;

        if (json instanceof de.marhali.json5.Json5Object obj) {
            for (var e : obj.asMap().entrySet()) {
                applySetting(e.getKey(), e.getValue());
            }
        } else if (json instanceof Map<?, ?> map) {
            for (var e : map.entrySet()) {
                if (e.getKey() instanceof String k) {
                    applySetting(k, e.getValue());
                }
            }
        }
    }

    private void applySetting(String id, Object data) {
        if (id == null) return;
        if (SETTING_SHOW_IN_MODULE_LIST.equals(id) || LEGACY_SETTING_SHOW_IN_ACTIVE_MODULES.equals(id)) {
            moduleListVisibleValue.fromJson(data);
            return;
        }
        if (legacyRowId("bind").equals(id)) {
            toggleBind.value().fromJson(data);
            return;
        }
        for (ModuleAction row : actionRows) {
            if (legacyRowId(row.id()).equals(id)) {
                row.bind().value().fromJson(data);
                return;
            }
        }
        for (SettingDef def : declaredSettingDefs) {
            ConfigValue<?> value = def.value();
            if (value == null) continue;
            if (value instanceof OptionGroupValue group) {
                for (OptionGroupValue.OptionSection section : group.sections()) {
                    String rowId = section.key().isEmpty() ? def.id() : def.id() + "_" + section.key();
                    if (legacyRowId(rowId).equals(id)) {
                        value.fromJson(data);
                        return;
                    }
                }
                continue;
            }
            if (legacyRowId(def.id()).equals(id)) {
                value.fromJson(data);
                return;
            }
        }
    }

    private static String legacyRowId(String id) {
        return id == null ? "" : id.toLowerCase(Locale.ROOT).replace(" ", "_");
    }

    public void applyConfiguredEnabledState() {
        setEnabled(enabledValue.get(), activationSourceValue.get());
    }

    // Helpers for ModuleManager orchestration
    public void loadAndApplyConfig() {
        try {
            DebugLog.config("Module config load -> %s", name());
            ConfigSerializer.load(this);
        } catch (RuntimeException e) {
            FailureIsolation.reportModule(this, "config load", e);
            return;
        }
        if (!ErrorHandler.canRun(this)) return;
        boolean configuredEnabled = enabledValue.get();
        ModuleActivationSource configuredSource = activationSourceValue.get();
        enabled = false;
        activationSource = ModuleActivationSource.NONE;
        setRuntimeEnabledTransient(configuredEnabled);
        if (enabled) activationSource = normalizeActivationSource(true, configuredSource);
    }

    public void saveConfig() {
        try {
            ConfigSerializer.requestSave(this);
        } catch (Throwable ignored) {
        }
    }
}
