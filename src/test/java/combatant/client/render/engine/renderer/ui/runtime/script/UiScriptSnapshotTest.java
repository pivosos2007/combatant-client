/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class UiScriptSnapshotTest {
    @Test
    void detachesMutableNestedPropsBeforeWorkerReadsThem() {
        ArrayList<Integer> rows = new ArrayList<>(List.of(1, 2));
        Map<String, Object> nested = new LinkedHashMap<>();
        nested.put("rows", rows);
        Map<String, Object> originals = new LinkedHashMap<>();
        originals.put("content", nested);
        originals.put("color", "#FFFFFFFF");

        Map<String, Object> snapshot = UiScriptSnapshot.capture(originals);
        rows.set(0, 999);
        nested.put("late", 100);
        originals.clear();

        @SuppressWarnings("unchecked")
        Map<String, Object> copied = (Map<String, Object>) snapshot.get("content");
        assertEquals(List.of(1, 2), copied.get("rows"));
        assertFalse(copied.containsKey("late"));
        assertThrows(UnsupportedOperationException.class, () -> snapshot.put("bad", true));
        assertThrows(UnsupportedOperationException.class, () -> copied.put("bad", true));
    }

    @Test
    void rejectsLiveMutableJavaObjectsAndCycles() {
        assertThrows(IllegalArgumentException.class,
                () -> UiScriptSnapshot.capture(Map.of("live", new StringBuilder("mutable"))));
        Map<String, Object> cyclic = new LinkedHashMap<>();
        cyclic.put("self", cyclic);
        assertThrows(IllegalArgumentException.class, () -> UiScriptSnapshot.capture(cyclic));
    }

    @Test
    void preservesExactLongsUntilPacketEncodingAndAvoidsSecondCopy() {
        Map<String, Object> snapshot = UiScriptSnapshot.capture(Map.of(
                "small", 17L, "large", 9007199254740000L,
                "rows", List.of(Map.of("tick", 42L))));
        assertEquals(17L, snapshot.get("small"));
        assertEquals(9007199254740000L, snapshot.get("large"));
        var counter = new java.util.concurrent.atomic.AtomicLong(9007199254740993L);
        var detached = UiScriptSnapshot.capture(Map.of("counter", counter));
        counter.incrementAndGet();
        assertEquals(9007199254740993L, detached.get("counter"));
        @SuppressWarnings("unchecked")
        Map<String, Object> first = (Map<String, Object>) ((List<?>) snapshot.get("rows")).get(0);
        assertEquals(42L, first.get("tick"));
        var props = combatant.client.render.engine.renderer.ui.runtime.core.UiProps.fromDetachedSnapshot(snapshot);
        assertSame(snapshot, props.values());
        assertTrue(props.isDetachedSnapshot());
    }

    @Test
    void representsEmptyMinecraftItemAsDetachedData() {
        // Even a shared ItemStack.EMPTY must not be exposed to the V8 worker.
        Map<String, Object> snapshot = UiScriptSnapshot.capture(
                Map.of("stack", net.minecraft.world.item.ItemStack.EMPTY));
        assertEquals(Map.of("empty", true), snapshot.get("stack"));
        assertFalse(snapshot.get("stack") instanceof net.minecraft.world.item.ItemStack);
    }

    @Test
    void detachesPrimitiveArrays() {
        int[] positions = {1, 2, 3};
        Map<String, Object> copy = UiScriptSnapshot.capture(Map.of("positions", positions));
        positions[1] = 500;
        assertEquals(List.of(1, 2, 3), copy.get("positions"));
    }

    @Test
    void writesVersionedContextToNativeStorageWithoutRoundingIdentity() {
        var props = new LinkedHashMap<String, Object>();
        props.put("id", 9007199254740993L);
        props.put("nullable", null);
        props.put("undefined", UiScriptPacket.Undefined.VALUE);
        var context = new UiScriptRenderContext(7, 1.25, 0.5, 120, 45,
                combatant.client.render.engine.renderer.ui.runtime.core.UiProps.fromDetachedSnapshot(UiScriptSnapshot.capture(props)));
        var packet = new UiScriptPacket();
        packet.prepare(context, 9007199254740993L, 3, 5);
        try (var arena = java.lang.foreign.Arena.ofConfined()) {
            var bytes = arena.allocate(packet.size()).asByteBuffer().order(java.nio.ByteOrder.LITTLE_ENDIAN);
            packet.write(bytes);
            assertEquals(UiScriptPacket.MAGIC, bytes.getInt(0));
            assertEquals(UiScriptPacket.VERSION, bytes.getShort(4));
            assertEquals(packet.size(), bytes.getInt(8));
            assertEquals(9007199254740993L, bytes.getLong(16));
            assertEquals(3L, bytes.getLong(24));
            assertEquals(0L, bytes.getLong(32));
            assertEquals(5L, bytes.getLong(40));
            assertEquals(UiScriptPacket.HEADER_BYTES, bytes.getInt(48));
            assertEquals(packet.size() - UiScriptPacket.HEADER_BYTES, bytes.getInt(52));
            assertEquals(7L, bytes.getLong(64));
            assertEquals(12, bytes.get(96)); // record
            assertEquals(3, bytes.getInt(97));
            assertEquals(7, bytes.get(109)); // i64 value after the UTF-16 key "id"
            assertEquals(9007199254740993L, bytes.getLong(110));
            assertThrows(IllegalArgumentException.class,
                    () -> packet.write(arena.allocate(packet.size() - 1).asByteBuffer()));
        } finally {
            packet.clear();
        }
        assertThrows(IllegalStateException.class, packet::size);
    }

    @Test
    void comparesLargeIntegerDependenciesWithoutDoubleRounding() {
        var before = new UiScriptDependencies.Inputs(0, 0, 0, 0, 0, Map.of("id", 9007199254740992L));
        var after = new UiScriptDependencies.Inputs(0, 0, 0, 0, 0, Map.of("id", 9007199254740993L));
        var deps = List.of(new UiScriptDependencies.Dependency("value", List.of("props", "id")));
        assertFalse(UiScriptDependencies.equivalent(deps, before, after));
        var same = new UiScriptDependencies.Inputs(0, 0, 0, 0, 0,
                Map.of("id", new java.math.BigInteger("9007199254740992")));
        assertTrue(UiScriptDependencies.equivalent(deps, before, same));
        assertFalse(UiScriptDependencies.equivalent(deps, before,
                new UiScriptDependencies.Inputs(0, 0, 0, 0, 0, Map.of("id", 9007199254740992d))));
    }

    @Test
    void rejectsUnboundedSnapshotAndReusesPacketWriterAfterFailure() {
        Object nested = "leaf";
        for (int i = 0; i <= UiScriptPacket.MAX_DEPTH; i++) nested = List.of(nested);
        var deep = Map.of("nested", nested);
        assertThrows(IllegalArgumentException.class, () -> UiScriptSnapshot.capture(deep));
        var packet = new UiScriptPacket();
        var props = new combatant.client.render.engine.renderer.ui.runtime.core.UiProps(Map.of("decimal", new java.math.BigDecimal("0.1")));
        assertThrows(IllegalArgumentException.class,
                () -> packet.prepare(new UiScriptRenderContext(1, 0, 0, 100, 100, props), 1, 1, 1));
        packet.prepare(null, 1, 1, 2);
        assertTrue(packet.size() > UiScriptPacket.HEADER_BYTES);
        packet.clear();
    }

    @Test
    void nativeContextFeedsBothRenderModesAndDoesNotExposeReusableBackingBuffer() throws Exception {
        var id = UiScriptModuleId.of("combatant:test/native_context.js");
        var source = """
                const OriginalDataView = DataView;
                globalThis.DataView = function() { throw new Error('author-visible packet'); };
                OriginalDataView.prototype.getUint32 = function() { throw new Error('author-visible view'); };
                export function render(ctx) {
                  const p = ctx.props;
                  const ok = ctx.frame === 7 && ctx.time === 1.25 && ctx.width === 120
                    && typeof p.safe === 'number' && p.safe === 9007199254740991
                    && typeof p.id === 'bigint' && p.id === 9007199254740993n
                    && p.unsigned === 18446744073709551615n && p.nullable === null
                    && Object.hasOwn(p, 'undefined') && p.undefined === undefined
                    && !Object.hasOwn(p, 'missing') && p.missing === undefined
                    && Object.hasOwn(p, '__proto__') && p.__proto__ === 'literal'
                    && p.rows[0] === 'Кириллица' && p.rows[1] === false;
                  return {type: 'text', text: ok ? String(p.id) : 'invalid context'};
                }
                """;
        var module = UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(Map.of(id, source)), id);
        var props = new LinkedHashMap<String, Object>();
        props.put("safe", 9007199254740991L);
        props.put("id", 9007199254740993L);
        props.put("unsigned", new java.math.BigInteger("18446744073709551615"));
        props.put("nullable", null);
        props.put("undefined", UiScriptPacket.Undefined.VALUE);
        props.put("__proto__", "literal");
        props.put("rows", List.of("Кириллица", false));
        var context = new UiScriptRenderContext(7, 1.25, 0.5, 120, 45,
                combatant.client.render.engine.renderer.ui.runtime.core.UiProps.fromDetachedSnapshot(UiScriptSnapshot.capture(props)));
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            var first = instance.render(module, context);
            assertTrue(first.success(), () -> String.valueOf(first.error()));
            assertEquals("9007199254740993", first.root().props().string("text", ""));
            int references = engine.referenceCount();
            var second = instance.renderTracked(module, context);
            assertTrue(second.success(), () -> String.valueOf(second.error()));
            assertEquals("9007199254740993", second.root().props().string("text", ""));
            assertEquals(references, engine.referenceCount());
        }
    }

}
