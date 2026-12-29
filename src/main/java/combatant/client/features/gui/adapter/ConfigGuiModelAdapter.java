/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.adapter;

import combatant.client.config.SettingDef;
import combatant.client.config.model.MutationResult;
import combatant.client.config.model.Reason;
import combatant.client.config.values.ConfigValue;
import combatant.client.features.gui.adapter.config.ConfigBinding;
import combatant.client.features.gui.adapter.config.ConfigSettingSource;
import combatant.client.features.gui.adapter.config.ConfigSettingType;
import combatant.client.features.gui.adapter.config.ConfigSettingTypes;
import combatant.client.features.gui.application.port.MainSettingsQueryPort;
import combatant.client.features.gui.application.port.SettingEditPort;
import combatant.client.features.gui.application.port.SettingQueryPort;
import combatant.client.features.gui.domain.EditReceipt;
import combatant.client.features.gui.domain.GuiOwner;
import combatant.client.features.gui.domain.GuiProblem;
import combatant.client.features.gui.domain.MainSectionDescriptor;
import combatant.client.features.gui.domain.ModuleDescriptor;
import combatant.client.features.gui.domain.ModuleSnapshot;
import combatant.client.features.gui.domain.SettingKey;
import combatant.client.features.gui.domain.setting.Setting;
import combatant.client.features.gui.domain.setting.SettingEdit;
import combatant.client.features.gui.settings.MainSettingsContributor;
import combatant.client.features.gui.settings.MainSettingsRegistry;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleActivationSource;
import combatant.client.features.module.ModuleManager;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

/**
 * Thin infrastructure gateway from config-backed owners to the GUI ports.
 * Owner resolution is delegated to {@link ConfigSettingSource} implementations and
 * setting conversion to per-type {@link ConfigSettingType} adapters.
 */
public final class ConfigGuiModelAdapter implements SettingQueryPort, SettingEditPort, MainSettingsQueryPort {

    private record BoundSetting(ConfigBinding binding, ConfigSettingType type, Setting setting) {
    }

    private final IdentityHashMap<Module, ModuleDescriptor> descriptors = new IdentityHashMap<>();
    private long catalogRevision = Long.MIN_VALUE;
    private final List<ConfigSettingType> types;
    private final List<ConfigSettingSource> sources;

    public ConfigGuiModelAdapter() {
        this(ConfigSettingTypes.defaults(), ConfigSettingTypes.defaultSources());
    }

    public ConfigGuiModelAdapter(List<ConfigSettingType> types, List<ConfigSettingSource> sources) {
        this.types = List.copyOf(Objects.requireNonNull(types, "types"));
        this.sources = List.copyOf(Objects.requireNonNull(sources, "sources"));
    }

    @Override
    public long revision() {
        long revision = ModuleManager.registrationRevision();
        for (ConfigSettingSource source : sources) {
            revision = revision * 31L + source.revision();
        }
        return revision;
    }

    @Override
    public List<MainSectionDescriptor> mainSections() {
        List<MainSectionDescriptor> out = new ArrayList<>();
        for (MainSettingsContributor contributor : MainSettingsRegistry.get().snapshot()) {
            GuiOwner owner = new GuiOwner(GuiOwner.Kind.MAIN, contributor.id());
            out.add(new MainSectionDescriptor(contributor.id(), owner, contributor.titleKey(),
                    contributor.icon(), contributor.order()));
        }
        return List.copyOf(out);
    }

    @Override
    public List<ModuleSnapshot> modules() {
        List<ModuleSnapshot> out = new ArrayList<>();
        for (Module module : ModuleManager.getModules()) {
            if (module != null) out.add(snapshotOf(module));
        }
        return List.copyOf(out);
    }

    @Override
    public Optional<ModuleSnapshot> module(String moduleId) {
        Module module = lookupModule(moduleId);
        return module == null ? Optional.empty() : Optional.of(snapshotOf(module));
    }

    private static Module lookupModule(String id) {
        if (id == null || id.isBlank()) return null;
        return ModuleManager.get(id.trim());
    }

    private ModuleSnapshot snapshotOf(Module module) {
        long revision = ModuleManager.registrationRevision();
        if (catalogRevision != revision) {
            descriptors.clear();
            catalogRevision = revision;
        }
        var group = combatant.client.features.module.ModuleSubcategoryRegistry.resolve(module);
        String groupKey = group == null ? module.getEffectiveSubcategory().id() : group.key();
        ModuleDescriptor descriptor = descriptors.get(module);
        if (descriptor == null || !descriptor.subcategoryKey().equals(groupKey)
                || descriptor.listed() != module.isListedInModulesTab()) {
            descriptor = new ModuleDescriptor(module.name(), module.getCategory().name().toLowerCase(Locale.ROOT),
                    module.getEffectiveSubcategory().name().toLowerCase(Locale.ROOT), groupKey,
                    module.getAliases(), module.isListedInModulesTab(), descriptionKeyOf(module), module.rawDisplayName());
            descriptors.put(module, descriptor);
        }
        Reason unavailable = module.availabilityReason();
        return new ModuleSnapshot(descriptor, module.isEnabled(), unavailable == null,
                unavailable == null ? null : problem(unavailable), module.isShownInModuleList());
    }

    private static String descriptionKeyOf(Module module) {
        String description = module.descriptionKey();
        return description == null || description.isBlank() ? null : description;
    }

    @Override
    public List<Setting> settings(GuiOwner owner) {
        List<BoundSetting> bound = bindings(owner);
        if (bound.isEmpty()) return List.of();
        List<Setting> out = new ArrayList<>(bound.size());
        for (BoundSetting entry : bound) out.add(entry.setting());
        return List.copyOf(out);
    }

    @Override
    public Optional<Setting> setting(SettingKey key) {
        if (key == null) return Optional.empty();
        BoundSetting bound = findBinding(key);
        return bound == null ? Optional.empty() : Optional.of(bound.setting());
    }

    private ConfigSettingSource sourceFor(GuiOwner owner) {
        if (owner == null) return null;
        for (ConfigSettingSource source : sources) {
            if (source.supports(owner)) return source;
        }
        return null;
    }

    private List<BoundSetting> bindings(GuiOwner owner) {
        ConfigSettingSource source = sourceFor(owner);
        if (source == null) return List.of();
        List<BoundSetting> out = new ArrayList<>();
        for (ConfigBinding binding : source.bindings(owner)) {
            SettingDef def = binding.def();
            ConfigValue<?> value = binding.value();
            for (ConfigSettingType type : types) {
                if (!type.supports(def, value)) continue;
                for (Setting setting : type.read(binding)) {
                    out.add(new BoundSetting(binding, type, setting));
                }
                break;
            }
        }
        return List.copyOf(out);
    }

    private BoundSetting findBinding(SettingKey key) {
        for (BoundSetting bound : bindings(key.owner())) {
            if (bound.setting().key().equals(key)) return bound;
        }
        return null;
    }

    @Override
    public EditReceipt apply(SettingEdit edit) {
        if (edit == null || edit.key() == null) {
            return EditReceipt.invalid(GuiProblem.of("gui.edit.invalid_request"));
        }
        BoundSetting bound = findBinding(edit.key());
        if (bound == null) {
            return EditReceipt.invalid(GuiProblem.of("gui.setting.unknown", edit.key().canonical()));
        }
        try {
            return bound.type().apply(bound.binding(), bound.setting(), edit);
        } catch (RuntimeException failure) {
            return EditReceipt.failed(GuiProblem.of("gui.edit.exception", edit.key().canonical()), null);
        }
    }

    @Override
    public EditReceipt setModuleEnabled(String moduleId, boolean enabled) {
        Module module = lookupModule(moduleId);
        if (module == null) {
            return EditReceipt.invalid(GuiProblem.of("gui.module.missing", String.valueOf(moduleId)));
        }
        try {
            return receiptOf(module.setEnabled(enabled, ModuleActivationSource.MANUAL));
        } catch (RuntimeException failure) {
            return EditReceipt.failed(GuiProblem.of("gui.module.edit_exception", moduleId), null);
        }
    }

    @Override
    public EditReceipt setModuleListed(String moduleId, boolean shown) {
        Module module = lookupModule(moduleId);
        if (module == null) return EditReceipt.invalid(GuiProblem.of("gui.module.missing", moduleId));
        if (module.isShownInModuleList() == shown) return EditReceipt.unchanged();
        module.setShownInModuleList(shown);
        return module.isShownInModuleList() == shown ? EditReceipt.applied()
                : EditReceipt.prohibited(GuiProblem.of("gui.edit.unsupported", moduleId));
    }

    @Override
    public void persistSetting(SettingKey key) {
        Objects.requireNonNull(key, "key");
        ConfigSettingSource source = sourceFor(key.owner());
        if (source != null) source.persist(key.owner());
    }

    @Override
    public void persistModule(String moduleId) {
        Module module = lookupModule(moduleId);
        if (module != null) module.saveConfig();
    }

    private static EditReceipt receiptOf(MutationResult result) {
        if (result == null) return EditReceipt.failed(GuiProblem.of("gui.edit.null_result"), null);
        GuiProblem problem = result.reason() == null ? null : problem(result.reason());
        return switch (result.outcome()) {
            case APPLIED -> EditReceipt.applied();
            case UNCHANGED -> EditReceipt.unchanged();
            case PROHIBITED -> EditReceipt.prohibited(problem == null ? GuiProblem.of("gui.edit.prohibited") : problem);
            case INVALID -> EditReceipt.invalid(problem == null ? GuiProblem.of("gui.edit.invalid") : problem);
            case FAILED -> result.stateChanged()
                    ? EditReceipt.failedAfterChange(problem == null ? GuiProblem.of("gui.edit.failed") : problem,
                    result.incidentId())
                    : EditReceipt.failed(problem == null ? GuiProblem.of("gui.edit.failed") : problem,
                    result.incidentId());
        };
    }

    private static GuiProblem problem(Reason reason) {
        return reason == null ? null : GuiProblem.of(reason.code(), reason.args().toArray());
    }
}
