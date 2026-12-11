/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.runtime.OwnerScope;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class UiScriptSourcesTest {
    private static final UiScriptDataStore.Schema SCHEMA = new UiScriptDataStore.Schema(
            new UiScriptDataStore.Field("counter", UiScriptDataStore.Kind.LONG));

    private static OwnerScope root() {
        return new OwnerScope(UiScriptSources.class, OwnerScope.Lifetime.CLIENT, () -> true);
    }

    private static OwnerScope provider(Class<?> type) {
        return new OwnerScope(type, OwnerScope.Lifetime.FEATURE, () -> true);
    }

    @Test
    void sharedReadViewAndDuplicateRegistration() {
        try (var root = root(); var provider = provider(UiScriptSourcesTest.class)) {
            new UiScriptSources().start(root);
            var registration = UiScriptSources.register(provider, SCHEMA);
            var view = UiScriptSources.find(UiScriptSourcesTest.class);
            assertSame(registration.view(), view);
            try (var duplicate = provider(UiScriptSourcesTest.class)) {
                assertThrows(IllegalStateException.class, () -> UiScriptSources.register(duplicate, SCHEMA));
            }
            var initial = view.snapshot();
            try (var update = registration.begin(initial.revision())) {
                update.setLong(0, 9007199254740993L);
                update.commit();
            }
            assertSame(view.snapshot(), UiScriptSources.find(UiScriptSourcesTest.class).snapshot());
            assertEquals(9007199254740993L, view.snapshot().getLong(0));
            assertFalse(initial.isPresent(0));
            assertThrows(IllegalStateException.class, () -> registration.begin(0));
        }
        assertEquals(null, UiScriptSources.find(UiScriptSourcesTest.class));
    }

    @Test
    void ownerRetirementDiscardsPendingTransactionAndCannotReviveOldViews() {
        try (var root = root(); var first = provider(UiScriptSourcesTest.class)) {
            new UiScriptSources().start(root);
            var registration = UiScriptSources.register(first, SCHEMA);
            var view = registration.view();
            try (var update = registration.begin(0)) { update.setLong(0, 7); update.commit(); }
            var saved = view.snapshot();
            var pending = registration.begin(saved.revision());
            pending.setLong(0, 8);
            first.close();
            assertEquals(null, view.snapshot());
            assertThrows(IllegalStateException.class, pending::commit);
            pending.close();
            assertThrows(IllegalStateException.class, () -> registration.begin(saved.revision()));
            try (var second = provider(UiScriptSourcesTest.class)) {
                var replacement = UiScriptSources.register(second, SCHEMA);
                try (var update = replacement.begin(0)) { update.setLong(0, 7); update.commit(); }
                assertEquals(saved.revision(), replacement.view().snapshot().revision());
                assertFalse(saved.sameWireShape(replacement.view().snapshot()));
                assertEquals(null, view.snapshot());
                assertEquals(7, saved.getLong(0));
                registration.close();
                assertSame(replacement.view(), UiScriptSources.find(UiScriptSourcesTest.class));
            }
        }
    }

    @Test
    void inactiveScopesAreInvisibleAndRegistryRetirementClosesRemainingSources() {
        var enabled = new AtomicBoolean(true);
        try (var root = root(); var provider = new OwnerScope(UiScriptSourcesTest.class,
                OwnerScope.Lifetime.FEATURE, enabled::get)) {
            new UiScriptSources().start(root);
            var registration = UiScriptSources.register(provider, SCHEMA);
            var view = registration.view();
            var initial = view.snapshot();
            var interrupted = registration.begin(0);
            interrupted.setLong(0, 99);
            enabled.set(false);
            assertThrows(IllegalStateException.class, interrupted::commit);
            assertEquals(null, view.snapshot());
            assertThrows(IllegalStateException.class, () -> registration.begin(0));
            enabled.set(true);
            assertSame(initial, view.snapshot());
            var pending = registration.begin(0);
            root.close();
            assertEquals(null, view.snapshot());
            assertThrows(IllegalStateException.class, pending::commit);
            assertThrows(IllegalStateException.class, () -> UiScriptSources.register(provider, SCHEMA));
        }
        try (var restarted = root(); var owner = provider(UiScriptSourcesTest.class)) {
            new UiScriptSources().start(restarted);
            assertEquals(0, UiScriptSources.register(owner, SCHEMA).view().snapshot().revision());
        }
    }

    @Test
    void onlyDetachedSnapshotsCrossThreads() throws InterruptedException {
        try (var root = root(); var provider = provider(UiScriptSourcesTest.class)) {
            new UiScriptSources().start(root);
            var registration = UiScriptSources.register(provider, SCHEMA);
            try (var update = registration.begin(0)) { update.setLong(0, 42); update.commit(); }
            var snapshot = registration.view().snapshot();
            var error = new AtomicReference<Throwable>();
            Thread worker = new Thread(() -> {
                try {
                    assertEquals(42, snapshot.getLong(0));
                    assertThrows(IllegalStateException.class, () -> registration.view().snapshot());
                    assertThrows(IllegalStateException.class, () -> UiScriptSources.find(UiScriptSourcesTest.class));
                    assertThrows(IllegalStateException.class, () -> registration.begin(snapshot.revision()));
                    assertThrows(IllegalStateException.class, registration::close);
                } catch (Throwable failure) { error.set(failure); }
            });
            worker.start(); worker.join();
            assertEquals(null, error.get());
        }
    }

    @Test
    void worldSourceStartsBeforeMinecraftIsReadyAndCanRestart() {
        try (var root = root()) {
            new UiScriptSources().start(root);
            for (int attempt = 0; attempt < 2; attempt++) {
                try (var owner = provider(UiWorldSource.class)) {
                    assertDoesNotThrow(() -> new UiWorldSource().start(owner));
                    var snapshot = UiScriptSources.find(UiWorldSource.class).snapshot();
                    assertEquals(UiWorldSource.Status.LOADING, snapshot.get("status"));
                    assertTrue(snapshot.isNull(UiWorldSource.WORLD_EPOCH));
                    assertTrue(snapshot.isNull(UiWorldSource.DIMENSION));
                }
                assertNull(UiScriptSources.find(UiWorldSource.class));
            }
        }
    }

    @Test
    void worldTransitionsKeepShapeAndUseExistingTypedTransport() {
        try (var root = root(); var provider = provider(UiWorldSource.class)) {
            new UiScriptSources().start(root);
            var source = UiScriptSources.register(provider, UiWorldSource.SCHEMA);
            UiWorldSource.publish(source, UiWorldSource.Status.ABSENT, 0, null);
            var absent = source.view().snapshot();
            assertEquals(3, absent.size());
            assertTrue(absent.isNull(UiWorldSource.WORLD_EPOCH));
            UiWorldSource.publish(source, UiWorldSource.Status.LOADING, 0, null);
            var loading = source.view().snapshot();
            assertEquals(1, loading.changedCount());
            assertEquals(UiWorldSource.STATUS, loading.changedFieldAt(0));
            var base = new UiScriptPacket.InputBase();
            encode(loading, base, 0, 1);
            UiWorldSource.publish(source, UiWorldSource.Status.READY, 9007199254740993L, "minecraft:overworld");
            var ready = source.view().snapshot();
            assertSame(ready, UiScriptSnapshot.capture(ready));
            assertEquals(9007199254740993L, ready.getLong(UiWorldSource.WORLD_EPOCH));
            var delta = encode(ready, base, 1, 2);
            assertEquals(UiScriptPacket.TYPED_CONTEXT_SCHEMA, delta.getShort(6));
            assertEquals(1, delta.getLong(56));
            assertEquals(3, delta.getInt(96));
            for (int i = 0; i < 1000; i++) UiWorldSource.publish(source, UiWorldSource.Status.READY,
                    9007199254740993L, "minecraft:overworld");
            assertSame(ready, source.view().snapshot());
            UiWorldSource.publish(source, UiWorldSource.Status.LOADING, 0, null);
            assertTrue(source.view().snapshot().isNull(UiWorldSource.WORLD_EPOCH));
            UiWorldSource.publish(source, UiWorldSource.Status.ERROR, 0, null);
            assertEquals(UiWorldSource.Status.ERROR, source.view().snapshot().get("status"));
            UiWorldSource.publish(source, UiWorldSource.Status.ABSENT, 0, null);
            assertTrue(source.view().snapshot().isNull(UiWorldSource.DIMENSION));
            assertEquals("minecraft:overworld", ready.get("dimension"));
        }
    }

    private static ByteBuffer encode(UiScriptDataStore.Snapshot snapshot, UiScriptPacket.InputBase base,
                                     long ack, long revision) {
        var packet = new UiScriptPacket();
        var ctx = new UiScriptRenderContext(revision, 0, 0, 320, 240, UiProps.fromDetachedSnapshot(snapshot));
        packet.prepareForLane(ctx, 1, 1, ack, revision, base);
        base.clear();
        try {
            var bytes = ByteBuffer.allocateDirect(packet.size()).order(ByteOrder.LITTLE_ENDIAN);
            packet.write(bytes);
            packet.confirmInput(base);
            return bytes;
        } finally { packet.clear(); }
    }
}
