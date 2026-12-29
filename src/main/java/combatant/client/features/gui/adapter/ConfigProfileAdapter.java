/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.adapter;

import combatant.client.config.profile.ConfigProfileApplier;
import combatant.client.config.profile.ConfigProfileDiff;
import combatant.client.config.profile.ConfigProfileMeta;
import combatant.client.config.profile.ConfigProfileService;
import combatant.client.config.profile.ConfigProfileSnapshot;
import combatant.client.config.profile.ConfigProfileType;
import combatant.client.features.gui.application.port.ProfileCommandPort;
import combatant.client.features.gui.application.port.ProfileQueryPort;
import combatant.client.features.gui.domain.DataValue;
import combatant.client.features.gui.domain.GuiProblem;
import combatant.client.features.gui.domain.profile.ProfileApplyResult;
import combatant.client.features.gui.domain.profile.ProfileCategory;
import combatant.client.features.gui.domain.profile.ProfileChange;
import combatant.client.features.gui.domain.profile.ProfileChangeKind;
import combatant.client.features.gui.domain.profile.ProfileDescriptor;
import combatant.client.features.gui.domain.profile.ProfileDiff;
import combatant.client.features.gui.domain.profile.ProfileDiffEntry;
import combatant.client.features.gui.domain.profile.ProfileDiffResult;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Infrastructure adapter over the existing profile service, preserving its storage/format contracts. */
public final class ConfigProfileAdapter implements ProfileQueryPort, ProfileCommandPort {

    private final ConfigProfileService service;

    public ConfigProfileAdapter() {
        this(ConfigProfileService.INSTANCE);
    }

    public ConfigProfileAdapter(ConfigProfileService service) {
        this.service = java.util.Objects.requireNonNull(service, "service");
    }

    private static ConfigProfileType type(ProfileCategory category) {
        return switch (category == null ? ProfileCategory.MODULES : category) {
            case MODULES -> ConfigProfileType.MODULES;
            case HUD -> ConfigProfileType.HUD;
            case THEMES -> ConfigProfileType.THEMES;
        };
    }

    private static ProfileCategory category(ConfigProfileType type) {
        return switch (type == null ? ConfigProfileType.MODULES : type) {
            case MODULES -> ProfileCategory.MODULES;
            case HUD -> ProfileCategory.HUD;
            case THEMES -> ProfileCategory.THEMES;
        };
    }

    private static ProfileDescriptor map(ConfigProfileMeta meta) {
        return new ProfileDescriptor(meta.getId(), meta.name(), category(meta.type()), meta.author(),
                meta.createdAt(), meta.updatedAt(), meta.version(), meta.combatantVersion());
    }

    @Override
    public List<ProfileDescriptor> profiles(ProfileCategory category) {
        List<ProfileDescriptor> out = new ArrayList<>();
        for (ConfigProfileMeta meta : service.list(type(category))) out.add(map(meta));
        return List.copyOf(out);
    }

    @Override
    public Optional<ProfileDescriptor> profile(ProfileCategory category, String id) {
        for (ConfigProfileMeta meta : service.list(type(category))) {
            if (meta.getId().equals(id)) return Optional.of(map(meta));
        }
        return Optional.empty();
    }

    @Override
    public ProfileDiffResult diff(ProfileCategory category, String id) {
        try {
            ConfigProfileDiff source = service.diffWithCurrent(type(category), id);
            List<ProfileDiffEntry> entries = new ArrayList<>();
            for (ConfigProfileDiff.Entry entry : source.entries()) {
                List<ProfileChange> changes = new ArrayList<>();
                for (ConfigProfileDiff.Value value : entry.values()) {
                    changes.add(new ProfileChange(value.key(),
                            data(value.currentValue()), data(value.selectedValue()),
                            kind(value.kind())));
                }
                entries.add(new ProfileDiffEntry(entry.ownerId(), entry.displayName(), changes));
            }
            return ProfileDiffResult.ok(new ProfileDiff(category, entries));
        } catch (Exception failure) {
            return ProfileDiffResult.failed(category, GuiProblem.of("gui.profile.diff_failed", id));
        }
    }

    private static DataValue data(Object value) {
        try {
            return DataValue.fromJava(value);
        } catch (RuntimeException failure) {
            return new DataValue.Text(String.valueOf(value));
        }
    }

    private static ProfileChangeKind kind(ConfigProfileDiff.Kind kind) {
        if (kind == null) return ProfileChangeKind.CHANGED;
        return switch (kind) {
            case ADDED -> ProfileChangeKind.ADDED;
            case REMOVED -> ProfileChangeKind.REMOVED;
            case CHANGED -> ProfileChangeKind.CHANGED;
        };
    }

    @Override
    public ProfileDescriptor saveCurrent(ProfileCategory category, String name) throws Exception {
        return map(service.saveCurrent(type(category), name).meta());
    }

    @Override
    public ProfileDescriptor overwrite(ProfileCategory category, String id) throws Exception {
        ConfigProfileType type = type(category);
        ConfigProfileSnapshot snapshot = service.read(type, id);
        return map(service.overwriteCurrent(snapshot.meta()).meta());
    }

    @Override
    public ProfileApplyResult apply(ProfileCategory category, String id) throws Exception {
        ConfigProfileApplier.ApplyResult result = service.apply(type(category), id);
        return new ProfileApplyResult(result.appliedOwners(), result.missingOwners(),
                result.missingValues(), result.rejectedValues(), result.preservedIntentValues());
    }

    @Override
    public ProfileDescriptor rename(ProfileCategory category, String id, String newName) throws Exception {
        return map(service.rename(type(category), id, newName).meta());
    }

    @Override
    public boolean delete(ProfileCategory category, String id) throws Exception {
        return service.delete(type(category), id);
    }

    @Override
    public ProfileDescriptor importFile(String sourcePath, boolean moveSource) throws Exception {
        var result = service.importProfileFile(sourcePath, moveSource);
        return map(result.meta());
    }
}
