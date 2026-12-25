/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.relations;

import combatant.client.config.ConfigSingleton;
import combatant.client.config.ConfigNameProvider;
import combatant.client.config.ConfigObject;
import combatant.client.config.ConfigSerializer;
import combatant.client.config.SettingOwner;
import combatant.client.config.values.ConfigValue;
import combatant.client.config.values.ItemIdSetValue;
import combatant.client.util.logging.DebugLog;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Stores marked entity types; consumers decide whether to include or exclude them.
 * 
 */
@ConfigSingleton
public final class EntityFilters implements ConfigObject, ConfigNameProvider, SettingOwner {

    public static final EntityFilters INSTANCE = new EntityFilters();

    // Persisted key is retained for existing profiles.
    private final ItemIdSetValue markedEntities = new ItemIdSetValue("ignored_entities");

    private EntityFilters() {
        markedEntities.attachOwner(this);
        ConfigSerializer.load(this);
        ensureSaved();
        markedEntities.subscribe(ignored -> ConfigSerializer.requestSave(this));
    }

    public static EntityFilters get() {
        return INSTANCE;
    }

    @Override
    public String getConfigName() {
        return "entityfilters";
    }

    public boolean isMarkedEntity(String id) {
        return markedEntities.containsId(id);
    }

    public Set<String> getMarkedEntities() {
        return markedEntities.get();
    }

    public void addMarkedEntity(String id) {
        if (!markedEntities.addId(id)) return;
        DebugLog.info("[EntityFilters] add %s -> %s", id, markedEntities.get());
        save();
    }

    public void removeMarkedEntity(String id) {
        if (!markedEntities.removeId(id)) return;
        DebugLog.info("[EntityFilters] remove %s -> %s", id, markedEntities.get());
        save();
    }

    public ItemIdSetValue getMarkedEntitiesValue() {
        return markedEntities;
    }

    @Override
    public String name() {
        return getConfigName();
    }

    @Override
    public void saveConfig() {
        ConfigSerializer.requestSave(this);
    }

    public void save() {
        saveConfig();
    }

    private void ensureSaved() {
        try {
            ConfigSerializer.save(this);
        } catch (Exception ignored) {
        }
    }

    @Override
    public List<ConfigValue<?>> getConfigValues() {
        List<ConfigValue<?>> list = new ArrayList<>();
        list.add(markedEntities);
        return list;
    }
}
