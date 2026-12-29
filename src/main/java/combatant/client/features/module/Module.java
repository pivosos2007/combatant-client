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
import combatant.client.config.SettingTextMetadata;
import combatant.client.config.model.Reason;
import combatant.client.config.values.*;
import combatant.client.input.CombatantInput;
import combatant.client.runtime.error.ErrorHandler;
import combatant.client.runtime.error.FailureIsolation;
import java.util.*;

public abstract class Module {

    private static final String SETTING_SHOW_IN_MODULE_LIST = "show_in_module_list";
    private static final String LEGACY_SETTING_SHOW_IN_ACTIVE_MODULES = "show_in_active_modules";
    final String name;
    final String displayName;
    final List<String> aliases;
    final String description;
    final ModuleCategory category;
    final ModuleSubcategory subcategory;
    final String subcategoryId;
    final boolean listed;
    private final ModuleSettingOwner settingOwner = new ModuleSettingOwner(this);
    final BooleanValue enabledValue;
    final EnumValue<ModuleActivationSource> activationSourceValue =
            new EnumValue<>("activation_source", ModuleActivationSource.NONE, ModuleActivationSource.class);
    final BooleanValue moduleListVisibleValue = new BooleanValue(SETTING_SHOW_IN_MODULE_LIST, true);
    final ModuleDeclarations declarations = new ModuleDeclarations(this);
    protected final ActionBind toggleBind;
    final List<ActionBind> actionBinds = new ArrayList<>();
    final List<ActionBind> ownedActionBinds = new ArrayList<>();
    private final ModuleLifecycle lifecycle;

    protected Module() {
        ModuleMetadata info = ModuleAnnotations.metadata(getClass());
        this.name = info.id();
        this.displayName = info.displayName();
        this.aliases = info.aliases();
        this.description = info.description();
        this.category = info.category();
        this.subcategory = info.subcategory();
        this.subcategoryId = info.subcategoryId();
        this.listed = info.listed();
        this.lifecycle = new ModuleLifecycle(this);
        this.enabledValue = new BooleanValue("enabled", info.enabledByDefault());
        this.enabledValue.attachOwner(settingOwner);
        this.activationSourceValue.attachOwner(settingOwner);
        this.moduleListVisibleValue.attachOwner(settingOwner);
        this.toggleBind = new ActionBind(new KeyBindValue("bind", "NONE"), BindMode.PRESS)
                .withExecutionPolicy(this instanceof RuntimeControlModule
                        ? ActionBind.ExecutionPolicy.RUNTIME_CONTROL
                        : ActionBind.ExecutionPolicy.NORMAL);
        this.toggleBind.value().attachOwner(settingOwner);
        this.ownedActionBinds.add(this.toggleBind);
        this.toggleBind.attach(CombatantInput.bindings(), this.name);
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

    /**
     * Must be called after subclass construction completes so that its fields are initialized
     * before settings are added. ModuleAutoLoader calls this automatically.
     */
    public final void postInit() {
        ensureDeclarationsScanned();
        ModuleManager.register(this);
    }

    void ensureDeclarationsScanned() {
        if (!declarations.scanned()) ModuleAnnotations.scan(this);
    }

    protected final SettingDef setting(SettingDef def) {
        if (def != null && def.value() != null) {
            declarations.declare(def.value(), def);
        }
        return def;
    }

    protected final <V extends ConfigValue<?>> V settingTextMetadata(V value, SettingTextMetadata metadata) {
        declarations.setTextMetadata(value, metadata);
        return value;
    }

    public final boolean addExtensionSetting(Object owner, SettingDef def) {
        return declarations.addExtension(owner, def);
    }

    /** Removes and disposes extension declarations owned by one registration transaction or owner. */
    public final int removeExtensionSettings(Object owner) {
        return declarations.removeExtension(owner);
    }

    public List<SettingDef> getSettingDefs() {
        return declarations.definitions();
    }

    /** Increments whenever a declaration row can change. Presentation caches use it to invalidate. */
    public long declarationRevision() {
        return declarations.revision();
    }

    protected final String settingIdFromConfigName(String configName) {
        if (configName == null || configName.isBlank()) return configName;

        String tail = stripOwnerPrefix(configName, name());
        tail = stripOwnerPrefix(tail, getClass().getSimpleName());
        return tail;
    }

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
        ensureDeclarationsScanned();
        return Collections.unmodifiableList(actionBinds);
    }

    public ActionBind toggleBind() {
        return toggleBind;
    }

    void discardPendingActions() {
        for (ActionBind bind : ownedActionBinds) {
            bind.discardPending();
        }
    }

    /** Permanent owner removal: release owned registrations, subscriptions and failure records. */
    final void releaseOwnerResources() {
        RuntimeException failure = null;
        try { ModuleExtensionManager.unregisterModule(this); }
        catch (RuntimeException error) { failure = error; }
        RuntimeException ownedFailure = releaseOwnedRegistrations();
        if (ownedFailure != null) {
            if (failure == null) failure = ownedFailure;
            else if (ownedFailure != failure) failure.addSuppressed(ownedFailure);
        }
        if (failure != null) throw failure;
    }

    /** Releases this instance's bindings and values after registration was refused. */
    final void discardRejectedRegistration() {
        RuntimeException failure = releaseOwnedRegistrations();
        if (failure != null) throw failure;
    }

    private RuntimeException releaseOwnedRegistrations() {
        RuntimeException failure = null;
        for (ActionBind bind : ownedActionBinds) {
            try { bind.detach(); }
            catch (RuntimeException error) {
                if (failure == null) failure = error;
                else if (error != failure) failure.addSuppressed(error);
            }
        }
        for (ConfigValue<?> value : getConfigValues()) {
            try { value.dispose(); }
            catch (RuntimeException error) {
                if (failure == null) failure = error;
                else if (error != failure) failure.addSuppressed(error);
            }
        }
        declarations.clearExtensions();
        return failure;
    }

    public boolean isShownInModuleList() {
        return moduleListVisibleValue.get();
    }

    public void setShownInModuleList(boolean value) {
        if (moduleListVisibleValue.get() == value) return;
        if (!moduleListVisibleValue.set(value).isApplied()) return;
        saveConfig();
    }

    public void toggleShownInModuleList() {
        setShownInModuleList(!moduleListVisibleValue.get());
    }

    public boolean isEnabled() {
        return lifecycle.isEnabled() && ErrorHandler.canRun(this);
    }

    boolean configuredEnabled() {
        return enabledValue.get();
    }

    ModuleActivationSource configuredActivationSource() {
        return activationSourceValue.get();
    }

    void persistEnabledState(boolean enabled, ModuleActivationSource source) {
        enabledValue.set(enabled);
        activationSourceValue.set(source);
    }

    void applyLoadedActivation(boolean configuredEnabled, ModuleActivationSource configuredSource) {
        lifecycle.applyLoadedActivation(configuredEnabled, configuredSource);
    }

    MutationResult applyConfiguredEnabledState(boolean configuredEnabled, ModuleActivationSource configuredSource) {
        return lifecycle.applyConfiguredState(configuredEnabled, configuredSource, true);
    }

    /** Typed unavailability reason, or null while the feature may activate. */
    protected Reason getUnavailabilityReason() {
        return null;
    }

    public final boolean isAvailable() {
        return availabilityReason() == null;
    }

    /** Current typed availability refusal, or null when available. */
    public final Reason availabilityReason() {
        if (!ErrorHandler.canRun(this)) return Reason.of("combatant.error.module.blocked");
        try {
            return getUnavailabilityReason();
        } catch (RuntimeException e) {
            FailureIsolation.reportModule(this, "availability", e);
            return Reason.of("combatant.error.module.availability_failed");
        }
    }

    public final MutationResult setEnabled(boolean state) {
        return setEnabled(state, ModuleActivationSource.MANUAL);
    }

    public ModuleActivationSource getActivationSource() {
        return lifecycle.activationSource();
    }

    public boolean isEnabledFromKeybind() {
        return isEnabled() && lifecycle.activationSource() == ModuleActivationSource.KEYBIND;
    }

    public final ModuleSettingOwner settingOwner() {
        return settingOwner;
    }

    public String name() {
        return name;
    }

    /** Raw translation key or fallback declared in @ModuleInfo, before presentation lookup. */
    public String descriptionKey() {
        return description;
    }

    /** Raw display fallback declared in @ModuleInfo, before presentation lookup. */
    public String rawDisplayName() {
        return displayName;
    }

    public String getConfigName() {
        return name();
    }

    public List<String> getAliases() {
        return aliases;
    }

    public ModuleCategory getCategory() {
        return category;
    }

    /** Whether the ClickGUI Modules tab lists this module; see {@link ModuleInfo#listed()}. */
    public boolean isListedInModulesTab() {
        return listed;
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

    public final MutationResult toggle() {
        return lifecycle.toggle(ModuleActivationSource.MANUAL);
    }

    public final MutationResult toggle(ModuleActivationSource source) {
        return lifecycle.toggle(source);
    }

    public final MutationResult setEnabled(boolean state, ModuleActivationSource source) {
        return lifecycle.setEnabled(state, source);
    }

    /** Internal lifecycle state, not the public error-gated enabled state. */
    public final boolean isLifecycleEnabled() { return lifecycle.isEnabled(); }

    /** Fault cleanup bypasses extension vetoes and never persists an involuntary disable. */
    public final void quarantineAfterFailure() {
        lifecycle.quarantineAfterFailure();
    }

    /** Called only by ErrorHandler during an explicit, client-thread recovery transaction. */
    public final boolean recoverAfterFailure() {
        return lifecycle.recoverAfterFailure();
    }

    final MutationResult setRuntimeEnabledTransient(boolean state) {
        return lifecycle.setRuntimeEnabledTransient(state);
    }

    public void onTick() {
    }

    public void onFrame(float tickDelta) {
    }


    public void onEnable() {
    }

    public void onDisable() {
    }

    public List<ConfigValue<?>> getConfigValues() {
        return declarations.configValues();
    }

    public void saveConfig() {
        ModulePersistence.save(this);
    }
}
