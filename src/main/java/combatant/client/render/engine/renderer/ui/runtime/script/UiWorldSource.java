/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.events.EventHandler;
import combatant.client.events.Events;
import combatant.client.events.impl.GameTickEvent;
import combatant.client.events.impl.WorldChangeEvent;
import combatant.client.runtime.OwnerScope;
import combatant.client.runtime.discovery.ClientService;
import combatant.client.runtime.discovery.ClientServiceProvider;
import combatant.client.util.world.observation.ClientWorldView;

import combatant.client.render.engine.renderer.ui.runtime.script.UiScriptDataStore.Kind;

/** Client-world identity source. The old epoch is invalidated before level replacement;
 * the next active client tick confirms the authoritative new world. No live level is retained.
 */
@ClientService(requires = UiScriptSources.class)
public final class UiWorldSource implements ClientServiceProvider {
    public enum Status { ABSENT, LOADING, READY, ERROR }
    public static final int STATUS = 0, WORLD_EPOCH = 1, DIMENSION = 2;
    public static final UiScriptDataStore.Schema SCHEMA = new UiScriptDataStore.Schema(
            new UiScriptDataStore.Field("status", Kind.VALUE),
            new UiScriptDataStore.Field("worldEpoch", Kind.LONG),
            new UiScriptDataStore.Field("dimension", Kind.VALUE));

    private UiScriptSources.Registration source;

    @Override public void start(OwnerScope owner) {
        source = UiScriptSources.register(owner, SCHEMA);
        // Register cleanup before installing the listener so partial startup is reversible.
        owner.own(() -> Events.BUS.unregister(this));
        Events.BUS.registerIsolated(this);
        // Services start inside Minecraft's constructor, before its client-thread owner is initialized.
        publish(source, Status.LOADING, 0, null);
    }

    @EventHandler
    private void worldChange(WorldChangeEvent event) {
        publish(source, event.newLevel() == null ? Status.ABSENT : Status.LOADING, 0, null);
    }

    @EventHandler
    private void tick(GameTickEvent event) {
        refresh();
    }

    private void refresh() {
        UiScriptDataStore.Snapshot previous = source.view().snapshot();
        if (previous == null) return;
        try {
            ClientWorldView world = ClientWorldView.current();
            if (world == null) {
                publish(source, Status.ABSENT, 0, null);
                return;
            }
            long epoch = world.worldEpoch();
            if (previous.get("status") == Status.READY && previous.getLong(WORLD_EPOCH) == epoch) return;
            var stamp = world.observation();
            publish(source, Status.READY, stamp.worldEpoch(), stamp.dimension());
        } catch (RuntimeException failure) {
            publish(source, Status.ERROR, 0, null);
            throw failure;
        }
    }

    static void publish(UiScriptSources.Registration source, Status status, long epoch, String dimension) {
        UiScriptDataStore.Snapshot previous = source.view().snapshot();
        if (previous == null) return;
        if (status == Status.READY && (epoch <= 0 || dimension == null)) throw new IllegalArgumentException("Invalid ready world identity");
        if (previous.get("status") == status && (status != Status.READY ||
                previous.getLong(WORLD_EPOCH) == epoch && dimension.equals(previous.get("dimension")))) return;
        try (UiScriptDataStore.Update update = source.begin(previous.revision())) {
            update.setValue(STATUS, status);
            if (status == Status.READY) {
                update.setLong(WORLD_EPOCH, epoch);
                update.setValue(DIMENSION, dimension);
            } else {
                update.setNull(WORLD_EPOCH);
                update.setNull(DIMENSION);
            }
            update.commit();
        }
    }
}
