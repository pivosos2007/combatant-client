/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.scene.spatial;

import combatant.client.render.engine.scene.SceneDrawClass;
import net.minecraft.world.phys.AABB;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SceneSpatialRegistryTest {
    private static final SceneSpatialPayload PAYLOAD = new SceneSpatialPayload() {};

    /** Invalid replacement bounds must not detach a record from its existing section. */
    @Test
    void rejectedUpdatePreservesSectionMembershipAndAllowsRelocation() {
        SceneSpatialRegistry registry = new SceneSpatialRegistry(1);
        AABB original = new AABB(1, 1, 1, 2, 2, 2);
        long handle = registry.register(PAYLOAD, SceneDrawClass.CUSTOM, original);
        SceneSpatialRecord record = registry.record(handle);
        SceneBoundingSphere sphere = record.sphere();
        assertEquals(List.of(0), sectionXs(registry, record));

        assertRejectedUpdates(registry, handle);

        assertSame(record, registry.record(handle));
        assertSame(original, record.bounds());
        assertSame(sphere, record.sphere());
        assertEquals(1, registry.size());
        assertFalse(record.largeObject());
        assertEquals(1, record.sectionCount());
        assertEquals(List.of(0), sectionXs(registry, record));
        assertEquals(0, registry.largeObjectCount());

        AABB relocated = new AABB(33, 1, 1, 34, 2, 2);
        assertTrue(registry.updateBounds(handle, relocated));
        assertSame(record, registry.record(handle));
        assertSame(relocated, record.bounds());
        assertEquals(SceneBoundingSphere.from(relocated), record.sphere());
        assertEquals(List.of(2), sectionXs(registry, record));
        assertEquals(1, registry.occupiedSectionCount());
        assertTrue(registry.unregister(handle));
        assertEquals(0, registry.occupiedSectionCount());
    }

    /** The large-object route must survive rejection and support subsequent migration into cells. */
    @Test
    void rejectedUpdatePreservesLargeMembershipAndAllowsRelocation() {
        SceneSpatialRegistry registry = new SceneSpatialRegistry(1);
        AABB original = new AABB(1, 1, 1, 34, 2, 2);
        long handle = registry.register(PAYLOAD, SceneDrawClass.CUSTOM, original);
        SceneSpatialRecord record = registry.record(handle);
        SceneBoundingSphere sphere = record.sphere();
        assertTrue(record.largeObject());
        assertEquals(List.of(record), largeRecords(registry));

        assertRejectedUpdates(registry, handle);

        assertSame(record, registry.record(handle));
        assertSame(original, record.bounds());
        assertSame(sphere, record.sphere());
        assertTrue(record.largeObject());
        assertEquals(0, record.sectionCount());
        assertEquals(0, registry.occupiedSectionCount());
        assertEquals(List.of(record), largeRecords(registry));
        assertEquals(1, registry.size());

        AABB relocated = new AABB(33, 1, 1, 34, 2, 2);
        assertTrue(registry.updateBounds(handle, relocated));
        assertSame(record, registry.record(handle));
        assertSame(relocated, record.bounds());
        assertEquals(SceneBoundingSphere.from(relocated), record.sphere());
        assertFalse(record.largeObject());
        assertEquals(0, registry.largeObjectCount());
        assertEquals(List.of(2), sectionXs(registry, record));
        assertTrue(registry.unregister(handle));
        assertEquals(0, registry.size());
        assertEquals(0, registry.occupiedSectionCount());
    }

    @Test
    void missingHandleReturnsFalseWithoutValidatingBounds() {
        SceneSpatialRegistry registry = new SceneSpatialRegistry();
        assertFalse(registry.updateBounds(1L, null));
        assertEquals(0, registry.size());
    }

    private static void assertRejectedUpdates(SceneSpatialRegistry registry, long handle) {
        assertThrows(IllegalArgumentException.class, () -> registry.updateBounds(handle, null));
        assertThrows(IllegalArgumentException.class, () -> registry.updateBounds(handle,
                new AABB(Double.NaN, 1, 1, 2, 2, 2)));
        // All coordinates are finite, but deriving the sphere center overflows.
        assertThrows(IllegalArgumentException.class, () -> registry.updateBounds(handle,
                new AABB(Double.MAX_VALUE, 1, 1, Double.MAX_VALUE, 2, 2)));
    }

    private static List<Integer> sectionXs(SceneSpatialRegistry registry, SceneSpatialRecord expected) {
        List<Integer> result = new ArrayList<>();
        assertTrue(registry.visitSections(section -> section.visitRecords(record -> {
            assertSame(expected, record);
            result.add(section.sectionX());
            return true;
        })));
        return result;
    }

    private static List<SceneSpatialRecord> largeRecords(SceneSpatialRegistry registry) {
        List<SceneSpatialRecord> result = new ArrayList<>();
        assertTrue(registry.visitLargeRecords(result::add));
        return result;
    }
}
