/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.hud;

import combatant.client.features.gui.hud.presentation.HudElementText;

import combatant.client.addon.AddonManager;
import combatant.client.config.ConfigObject;
import combatant.client.config.profile.ConfigProfileCatalogs;
import combatant.client.config.profile.ConfigProfileSource;
import combatant.client.config.profile.ConfigProfileType;
import combatant.client.features.gui.hud.draggable.DraggableHudElement;
import combatant.client.features.gui.hud.draggable.DraggableHudElementRegistry;
import combatant.client.features.gui.hud.nondraggable.StaticHudElementRegistry;
import combatant.client.runtime.OwnerScope;
import combatant.client.runtime.discovery.ClientService;
import combatant.client.runtime.discovery.ClientServiceProvider;

import java.util.ArrayList;
import java.util.List;

/** Exposes registered HUD elements to configuration profiles without importing HUD classes there. */
@ClientService
public final class HudProfileSource implements ClientServiceProvider, ConfigProfileSource {
    public HudProfileSource() {
    }

    @Override
    public void start(OwnerScope owner) {
        ConfigProfileCatalogs.register(this);
        owner.own(() -> ConfigProfileCatalogs.unregister(this));
    }

    @Override
    public List<Owner> owners(ConfigProfileType type) {
        if (type != ConfigProfileType.HUD) return List.of();
        List<Owner> out = new ArrayList<>();
        for (DraggableHudElement widget : DraggableHudElementRegistry.getWidgets()) {
            String ownerId = AddonManager.draggableHudProfileOwnerId(widget.getId());
            out.add(new Owner(ownerId, AddonManager.profileDisplayName(ownerId, HudElementText.title(widget)),
                    HudElementConfigView.of(widget)));
        }
        for (AbstractHudElement element : StaticHudElementRegistry.getAll()) {
            String ownerId = AddonManager.staticHudProfileOwnerId(element.getId());
            out.add(new Owner(ownerId, AddonManager.profileDisplayName(ownerId, HudElementText.title(element)),
                    HudElementConfigView.of(element)));
        }
        return out;
    }

    @Override
    public ConfigObject resolveOwner(String ownerId) {
        if (ownerId == null) return null;
        if (ownerId.startsWith("hud.draggable:")) {
            return HudElementConfigView.of(
                    DraggableHudElementRegistry.getById(ownerId.substring("hud.draggable:".length())));
        }
        if (ownerId.startsWith("hud.static:")) {
            return HudElementConfigView.of(
                    StaticHudElementRegistry.getById(ownerId.substring("hud.static:".length())));
        }
        return null;
    }
}
