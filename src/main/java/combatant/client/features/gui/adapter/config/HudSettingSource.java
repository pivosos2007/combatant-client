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
import combatant.client.features.gui.hud.BaseHudElement;
import combatant.client.features.gui.hud.draggable.DraggableHudElementRegistry;
import combatant.client.features.gui.hud.nondraggable.StaticHudElementRegistry;

import java.util.ArrayList;
import java.util.List;

final class HudSettingSource implements ConfigSettingSource {

    static BaseHudElement find(String id) {
        if (id == null || id.isBlank()) return null;
        BaseHudElement draggable = DraggableHudElementRegistry.getById(id);
        if (draggable != null) return draggable;
        return StaticHudElementRegistry.getById(id);
    }

    @Override
    public boolean supports(GuiOwner owner) {
        return owner != null && owner.kind() == GuiOwner.Kind.HUD;
    }

    @Override
    public List<ConfigBinding> bindings(GuiOwner owner) {
        if (!supports(owner)) return List.of();
        BaseHudElement element = find(owner.id());
        if (element == null) return List.of();
        List<ConfigBinding> out = new ArrayList<>();
        for (SettingDef def : element.getSettingDefs()) {
            if (def == null) continue;
            ConfigValue<?> value = def.value();
            if (value != null) out.add(new ConfigBinding(owner, def, value));
        }
        return List.copyOf(out);
    }

    @Override
    public long revision() {
        long revision = 23L;
        for (var element : DraggableHudElementRegistry.getWidgets()) {
            if (element != null) revision = revision * 31L + elementRevision(element);
        }
        for (var element : StaticHudElementRegistry.getAll()) {
            if (element != null) revision = revision * 31L + elementRevision(element);
        }
        return revision;
    }

    private static long elementRevision(BaseHudElement element) {
        long revision = element.getId().hashCode() * 31L + (element.isEnabled() ? 1 : 0);
        for (ConfigValue<?> value : element.getConfigValues()) {
            if (value != null) revision = revision * 31L + value.revision();
        }
        return revision;
    }

    @Override
    public void persist(GuiOwner owner) {
        if (!supports(owner)) return;
        BaseHudElement element = find(owner.id());
        if (element != null) element.saveConfig();
    }
}
