/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.settings;

import combatant.client.features.module.Module;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Objects;

/**
 * Presentation projection of a module's semantic declarations. The module owns
 * values and declaration metadata; rows are cached here for the module instance
 * and rebuilt only when its declarations change.
 */
public final class ModuleSettings {
    private record Cache(long revision, List<Setting> settings, KeyBindSetting toggleBind) { }

    private static final IdentityHashMap<Module, Cache> CACHE = new IdentityHashMap<>();

    private ModuleSettings() { }

    public static synchronized List<Setting> get(Module module) {
        return cache(module).settings();
    }

    public static synchronized KeyBindSetting toggleBind(Module module) {
        return cache(module).toggleBind();
    }

    public static synchronized void clearSession() {
        CACHE.clear();
    }

    private static Cache cache(Module module) {
        Objects.requireNonNull(module, "module");
        long revision = module.declarationRevision();
        Cache existing = CACHE.get(module);
        if (existing != null && existing.revision() == revision) return existing;

        KeyBindSetting toggle = new KeyBindSetting("bind", module.toggleBind(), null, true);
        List<Setting> rows = new ArrayList<>();
        rows.add(toggle);
        List<combatant.client.config.SettingDef> actionDefs = new ArrayList<>();
        List<combatant.client.config.SettingDef> settingDefs = new ArrayList<>();
        for (combatant.client.config.SettingDef def : module.getSettingDefs()) {
            if (def.actionBind() != null) actionDefs.add(def);
            else settingDefs.add(def);
        }
        rows.addAll(SettingFactory.fromDefs(module, actionDefs));
        rows.addAll(SettingFactory.fromDefs(module, settingDefs));
        for (Setting setting : rows) {
            setting.setParent(module);
            setting.preflightI18n();
        }
        Cache built = new Cache(revision, List.copyOf(rows), toggle);
        CACHE.put(module, built);
        return built;
    }
}
