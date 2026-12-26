/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.features.maplink.runtime;

import combatant.client.runtime.OwnerScope;
import combatant.client.runtime.discovery.ClientService;
import combatant.client.runtime.discovery.ClientServiceProvider;

/** Owns the MapLink worker lifetime while existing readers retain the stable runtime facade. */
@ClientService
public final class MapLinkRuntimeService implements ClientServiceProvider {
    public MapLinkRuntimeService() { }

    @Override
    public void start(OwnerScope owner) {
        MapLinkRuntime.get().start(owner);
    }
}
