/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.adapter.config;

import combatant.client.config.SettingDef;
import combatant.client.config.values.ConfigValue;
import combatant.client.features.gui.domain.GuiOwner;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleManager;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class ModuleSettingSource implements ConfigSettingSource {
    private record CachedBindings(Module module, long declarationRevision, List<ConfigBinding> bindings) { }
    private final Map<String, CachedBindings> cache = new HashMap<>();

    @Override
    public boolean supports(GuiOwner owner) {
        return owner != null && owner.kind() == GuiOwner.Kind.MODULE;
    }

    @Override
    public List<ConfigBinding> bindings(GuiOwner owner) {
        if (!supports(owner)) return List.of();
        Module module = ModuleManager.get(owner.id());
        if (module == null) return List.of();
        String id = owner.id();
        long revision = module.declarationRevision();
        CachedBindings cached = cache.get(id);
        if (cached != null && cached.module() == module && cached.declarationRevision() == revision) {
            return cached.bindings();
        }
        List<ConfigBinding> out = new ArrayList<>();
        out.add(new ConfigBinding(owner, SettingDef.bind("bind", module.toggleBind()), module.toggleBind().value()));
        for (SettingDef def : module.getSettingDefs()) {
            if (def == null) continue;
            ConfigValue<?> value = def.value();
            if (value != null) out.add(new ConfigBinding(owner, def, value));
        }
        List<ConfigBinding> bindings = List.copyOf(out);
        if (cache.size() > 512) cache.clear();
        cache.put(id, new CachedBindings(module, revision, bindings));
        return bindings;
    }

    @Override
    public long revision() {
        long revision = ModuleManager.registrationRevision();
        for (Module module : ModuleManager.getModules()) {
            if (module == null) continue;
            revision = revision * 31L + module.declarationRevision();
            for (ConfigValue<?> value : module.getConfigValues()) {
                if (value != null) revision = revision * 31L + value.revision();
            }
        }
        return revision;
    }

    @Override
    public void persist(GuiOwner owner) {
        if (!supports(owner)) return;
        Module module = ModuleManager.get(owner.id());
        if (module != null) module.saveConfig();
    }
}
